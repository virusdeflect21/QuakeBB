"""Read-only inputs. Reproduce the Quake 1.06 inventory and validate packaged metadata."""
import argparse
import binascii
import collections
import hashlib
import json
from pathlib import Path
import re
import struct
import zipfile
from desktop_reference import HERE, LEVELS, PAK, REV, SHA

def require(value, note):
    if not value:
        raise ValueError(note)

def region(data, pos, size):
    require(0 <= pos <= len(data) and 0 <= size <= len(data)-pos, "Invalid region")
    return data[pos:pos+size]

def crc(b):
    return binascii.crc_hqx(b, 0xffff)

def inventory():
    data = PAK.read_bytes()
    require(hashlib.sha256(data).hexdigest() == SHA, "Unexpected sha256: need Quake 1.06 shareware")
    tag, off, size = struct.unpack_from("<4sii", data)
    raw = region(data, off, size)
    require(tag == b"PACK" and size == 339*64 and crc(raw) == 32981, "Not the original directory")
    files, ranges = {}, [(off, off + size, "<dir>")]
    for name, p, n in struct.iter_unpack("<56sii", raw):
        # Original C names are NUL-terminated; tail bytes are NOT all zero.
        key = name.split(b"\0", 1)[0].decode("ascii")
        require(key and key not in files and p >= 12, "Malformed entry: " + key)
        files[key] = region(data, p, n)
        ranges.append((p, p+n, key))
    ranges.sort()
    require(all(a[1] <= b[0] for a, b in zip(ranges, ranges[1:])), "Overlapping entries")
    q = files["progs.dat"]
    header = struct.unpack_from("<15i", q)
    require(header[:2] == (6, 5927) and crc(q) == 24778, "Wrong QuakeC layout or program")
    for i, width in enumerate([8, 8, 8, 36, 1, 4]):
        p, n = header[2*i+2:2*i+4]
        region(q, p, n * width)
    maps = {}
    for path, bsp in files.items():
        if not path.endswith(".bsp"):
            continue
        require(struct.unpack_from("<i", bsp)[0] == 29, "Not BSP29: " + path)
        lumps = [region(bsp,p,n) for p,n in struct.iter_unpack("<ii",bsp[4:124])]
        require(len(lumps)==15, path + " missing lump")
        strides = (1,20,1,12,1,24,40,20,1,8,28,2,4,4,64)
        require(all(len(b) % stride == 0 for b,stride in zip(lumps,strides)), path + " bad stride")
        counts = [len(b)//stride for b,stride in zip(lumps,strides)]
        vis = struct.unpack_from("<i",lumps[14],52)[0]
        require(0 < vis < counts[10], path + " bad visleaf count")
        for plane, a, b, first, num in struct.iter_unpack("<ihh12xHH",lumps[5]):
            require(0 <= plane < counts[1] and first+num <= counts[7] and
                    all(-counts[10] <= x < counts[5] for x in (a,b)), path + " invalid BSP node")
        for plane, side, edge, num, tex, light in struct.iter_unpack("<HHiHH4xi",lumps[7]):
            require(plane < counts[1] and edge >= 0 and edge+num <= counts[13] and
                    tex < counts[6] and -1 <= light < counts[8], path + " invalid BSP face")
        if path.startswith("maps/b_"):
            continue  # brush object files, not playable levels
        name = Path(path).stem
        entities = [dict(re.findall(r'"([^"]+)"\s*"([^"]*)"', s))
                    for s in re.findall(r"\{([^}]+)\}", lumps[0].decode("latin-1"))]
        types = collections.Counter(e["classname"] for e in entities)
        require(types["worldspawn"] == types["info_player_start"] == 1, path + " missing start")
        exits = sorted({e["map"] for e in entities if e.get("map")})
        maps[name] = dict(title=entities[0].get("message",""), size=len(bsp), sha256=hashlib.sha256(bsp).hexdigest(),
                          entities=len(entities), secret_triggers=types["trigger_secret"], targets=exits,
                          planes=counts[1], texture_slots=struct.unpack_from("<i",lumps[2])[0],
                          nodes=counts[5], faces=counts[7], clipnodes=counts[9], visleafs=vis, models=counts[14])
    require(set(maps) == set(LEVELS), "Unexpected shareware map set")
    require("e1m8" in maps["e1m4"]["targets"] and "e1m5" in maps["e1m8"]["targets"], "Missing secret route")
    return dict(source="id-Software/Quake", revision=REV, pack_bytes=len(data), pack_sha256=SHA,
                directory_crc16=crc(raw), entries=len(files),
                counts=dict(sorted(collections.Counter(k.rsplit(".",1)[1] for k in files).items())),
                progs=dict(bytes=len(q), version=header[0], layout_crc=header[1], file_crc16=crc(q),
                           statements=header[3], functions=header[9], entity_words=header[-1]),
                worlds=maps)

def check_jad(jad):
    jad = jad.resolve()
    lines = re.sub(r"\r?\n ", "", jad.read_text("utf-8")).splitlines()
    props = {k.strip():v.strip() for k, v in (s.split(":",1) for s in lines if ":" in s)}
    require(props["MicroEdition-Configuration"] == "CLDC-1.1", "Not CLDC 1.1")
    require(props["MicroEdition-Profile"] == "MIDP-2.0", "Not MIDP 2.0")
    def localfile(name):
        require(Path(name).name == name and "/" not in name and "\\" not in name and ":" not in name, "Not a local path")
        path = jad.parent / name
        require(path.resolve().parent == jad.parent, "Unexpected symlink")
        return path
    jar = localfile(props["MIDlet-Jar-URL"])
    require(jar.stat().st_size == int(props["MIDlet-Jar-Size"]), "JAR length mismatch")
    entry = props["MIDlet-1"].split(",")[-1].strip().replace(".", "/")+".class"
    with zipfile.ZipFile(jar) as archive:
        require(archive.testzip() is None and entry in archive.namelist(), "JAR integrity/entry point failure")
        require(not any(s.lower().endswith((".pak",".bsp",".lmp",".mdl",".wav",".dem",".pal8"))
                        for s in archive.namelist()), "Unexpected game asset in JAR")
    cods = []
    for key in props:
        if not re.fullmatch(r"RIM-COD-URL(?:-\d+)?", key):
            continue
        suffix = key[len("RIM-COD-URL"):]
        path = localfile(props[key])
        data = path.read_bytes()
        require(len(data) == int(props["RIM-COD-Size" + suffix]), path.name + " size mismatch")
        require(hashlib.sha1(data).digest() == bytes.fromhex(props["RIM-COD-SHA1" + suffix]), path.name + " JAD hash mismatch")
        cods.append((path.name, len(data), hashlib.sha256(data).hexdigest()))
    require(cods, "No COD references")
    if jad.parent.name == "ota":
        combined = jad.parent.parent/(props["MIDlet-Name"] + ".cod")
        if combined.exists():
            if zipfile.is_zipfile(combined):
                with zipfile.ZipFile(combined) as z:
                    require(sorted(z.namelist()) == sorted(s[0] for s in cods), "Compound siblings mismatch")
                    for name, size, digest in cods:
                        require(hashlib.sha256(z.read(name)).hexdigest() == digest, "Sibling content mismatch")
            else:
                require(len(cods)==1 and hashlib.sha256(combined.read_bytes()).hexdigest()==cods[0][2], "Compound mismatch")
            print("Compound", combined.name, "bytes", combined.stat().st_size,
                  "sha256", hashlib.sha256(combined.read_bytes()).hexdigest())
    print("PASS metadata only:", props["MIDlet-Name"], "entry", entry, "CODs (bytes, sha256):", cods)

if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--jad", type=Path, action="append", default=[])
    p.add_argument("--save", action="store_true")
    args = p.parse_args()
    report = inventory()
    print("PASS original PAK:", report["entries"], "files,", len(report["worlds"]), "worlds;", report["progs"])
    if args.save:
        (HERE/"inventory.json").write_text(json.dumps(report, indent=2)+"\n", encoding="utf-8")
    for jad in args.jad:
        check_jad(jad)
