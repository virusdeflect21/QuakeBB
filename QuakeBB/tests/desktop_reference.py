"""Build and run bounded, single-process Windows Quake C reference tests. Not a port."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
SRC = ROOT / "WinQuake"
BUILD = HERE / "_work" / "desktop"
PAK = ROOT / "id1" / "pak0.pak"
SHA = "35a9c55e5e5a284a159ad2a62e0e8def23d829561fe2f54eb402dbc0a9a946af"
REV = "bf4ac424ce754894ac8f1dae6a3981954bc9852d"
LEVELS = ["start"] + ["e1m%d" % i for i in range(1, 9)]

def check():
    if hashlib.sha256(PAK.read_bytes()).hexdigest() != SHA:
        raise RuntimeError("This test needs an unmodified Quake 1.06 shareware PAK.")
    subprocess.run(["git", "diff", "--quiet", REV, "--", "WinQuake"], cwd=ROOT, check=True)
    if any(ch in str(HERE) for ch in '%!"\r\n'):
        raise ValueError("Use an ordinary checkout path (no shell expansion characters).")
    BUILD.mkdir(exist_ok=True, parents=True)
    if HERE not in BUILD.resolve().parents:
        raise ValueError("Unexpected redirected build location.")

def build():
    vswhere = Path(os.environ["ProgramFiles(x86)"]) / "Microsoft Visual Studio/Installer/vswhere.exe"
    vs = subprocess.check_output([str(vswhere), "-latest", "-products", "*", "-requires",
                                  "Microsoft.VisualStudio.Component.VC.Tools.x86.x64",
                                  "-property", "installationPath"], text=True).strip()
    vcvars = Path(vs) / "VC/Auxiliary/Build/vcvarsamd64_x86.bat"
    if not vcvars.is_file():
        raise RuntimeError("Install MSVC C++ x86 build tools with Windows SDK.")
    # Use the portable C branch, not the assembler. Include the C runtime headers
    # before moving out of the Windows UI code path. Target x86: engine assumes
    # 32-bit pointer/integer equivalence.
    (BUILD / "portable.h").write_text(
        "#include <math.h>\n#include <string.h>\n#include <stdarg.h>\n#include <stdio.h>\n"
        "#include <stdlib.h>\n#include <setjmp.h>\n#include <errno.h>\n#undef _WIN32\n"
        "#undef WIN32\n", encoding="ascii")
    # Stock null drivers, but 320x240 display, finite test entry point, no write access.
    vid = (SRC / "vid_null.c").read_text("latin-1")
    vid = re.sub(r"(?m)^#define\s+BASEHEIGHT\s+200$", "#define BASEHEIGHT 240", vid)
    (BUILD / "vid_null.c").write_text(vid, encoding="latin-1")
    sysnull = (SRC / "sys_null.c").read_text("latin-1").split("void main (")[0]
    sysnull = sysnull.replace('f = fopen(path, "wb");', 'Sys_Error("Read-only fixture"); f = NULL;')
    (BUILD / "sys_null.c").write_text(sysnull, encoding="latin-1")
    # An observational callback immediately after the original progs.dat function.
    hostcmd = (SRC / "host_cmd.c").read_text("latin-1")
    put = 'PR_ExecuteProgram (pr_global_struct->PutClientInServer);'
    if hostcmd.count(put) != 1:
        raise RuntimeError("Unexpected QuakeC spawn site")
    (BUILD / "host_cmd.c").write_text("extern void QB_Record(int);\n" +
                                      hostcmd.replace(put, put + " QB_Record(0);"), encoding="latin-1")
    make = (SRC / "Makefile.linuxi386").read_text("latin-1").split("SQUAKE_OBJS =")[1].split("cd_linux.o")[0]
    files = [SRC / (name + ".c") for name in re.findall(r"/squake/(\w+)\.o", make)
             if name not in ("host_cmd", "net_dgrm", "net_udp", "net_bsd")]
    files.extend(SRC / (name + ".c") for name in ("in_null", "snd_null", "cd_null", "net_none"))
    files.extend([BUILD / "host_cmd.c", BUILD / "sys_null.c", BUILD / "vid_null.c", HERE / "reference.c"])
    if any(not f.is_file() for f in files):
        raise FileNotFoundError([str(f) for f in files if not f.is_file()])
    args = ['/nologo', '/TC', '/D_CRT_SECURE_NO_WARNINGS', '/D_CRT_NONSTDC_NO_DEPRECATE',
            '/I.', '/FIportable.h', '/W1', '/O1', '/fp:precise', '/Fe:reference.exe', '/I"' + str(SRC) + '"']
    (BUILD / "args.rsp").write_text("\n".join(args + ['"' + str(f) + '"' for f in files]), encoding="ascii")
    (BUILD / "build.cmd").write_text(
        '@echo off\ncall "' + str(vcvars) + '" >nul || exit /b 2\ncl @args.rsp\n', encoding="ascii")
    env = dict(os.environ, TMP=str(BUILD), TEMP=str(BUILD))
    p = subprocess.run(["cmd.exe", "/d", "/c", "build.cmd"], cwd=BUILD, env=env,
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=120)
    (BUILD / "compiler.log").write_bytes(p.stdout)
    if p.returncode:
        print(p.stdout.decode("latin-1", "replace")[-2500:])
        raise RuntimeError("C build failed. See _work/desktop/compiler.log.")
    print("MSVC x86 portable C: built %d translation units" % len(files))

def run(capture=False, entities=False):
    env = dict(os.environ)
    env.pop("QUAKEBB_RENDER_CAPTURE", None)
    env.pop("QUAKEBB_RENDER_ENTITIES", None)
    if entities:
        capture = True
        env["QUAKEBB_RENDER_ENTITIES"] = "1"
    suffix = "-entities" if entities else ""
    poses = ["map\tkind\tmodel\tx\ty\tz\tpitch\tyaw\troll\tframe\tskin\tsyncbase\teffects\tlightpoint"]
    if capture:
        env["QUAKEBB_RENDER_CAPTURE"] = "1"
    views = ["map\tx\ty\tz\tpitch\tyaw\troll\tseconds\tfov_x\tfov_y\txscale\tyscale\txcenter\tycenter\t" +
             "\t".join("light%d" % i for i in list(range(12)) + [32])]
    data = ["map\tvisleafs\tmodels\tx\ty\tz\tedicts\thealth\tpvs_fnv\tpoints_fnv\tframe_fnv\tpr_crc\tsignon"]
    motion = ["map\tstep\ttime\tskill\tspawned\tforward\tx\ty\tz\tvx\tvy\tvz\tpitch\tyaw\troll\tview_pitch\tview_yaw\tview_roll\thealth\tflags\twaterlevel\titems\tammo\tarmor\tview_z"]
    for level in LEVELS:
        p = subprocess.run(["reference.exe", "-basedir", str(ROOT), "+map", level],
                           executable=str(BUILD / "reference.exe"), cwd=BUILD, timeout=12, env=env,
                           stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (BUILD / (level + ".log")).write_bytes(p.stdout)
        lines = [line[6:] for line in p.stdout.decode("latin-1").splitlines() if line.startswith("QBREF\t")]
        if p.returncode or len(lines) != 1 or not lines[0].startswith(level + "\t"):
            print(p.stdout.decode("latin-1")[-1800:])
            raise RuntimeError("%s did not pass, exit %d" % (level, p.returncode))
        if capture:
            view = [line[7:] for line in p.stdout.decode("latin-1").splitlines() if line.startswith("QBVIEW\t")]
            if len(view) != 1 or len(view[0].split("\t")) != 27 or (BUILD / (level + suffix + ".pal8")).stat().st_size != 320 * 240:
                raise RuntimeError("Missing private parity frame")
            views.extend(view)
            if entities:
                data_rows = [line[6:] for line in p.stdout.decode("latin-1").splitlines() if line.startswith("QBENT\t")]
                if not data_rows or any(len(s.split("\t")) != 14 for s in data_rows):
                    raise RuntimeError("Missing scene pose records")
                poses.extend(data_rows)
        pos = [line[6:] for line in p.stdout.decode("latin-1").splitlines() if line.startswith("QBPOS\t")]
        if not pos or any(len(line.split("\t")) != 25 for line in pos):
            raise RuntimeError("Malformed movement output: %s" % pos[:1])
        if level in ("start", "e1m1"):
            if [int(s.split("\t")[1]) for s in pos if int(s.split("\t")[1]) > 0] != list(range(1, 101)):
                raise RuntimeError("Movement trace incomplete")
            motion.extend(pos)
        else:
            motion.append(pos[0])
        print(lines[0])
        data.append(lines[0])
    if capture:
        (BUILD / ("view" + suffix + ".tsv")).write_text("\n".join(views) + "\n", encoding="ascii")
    if entities:
        (BUILD / "entities.tsv").write_text("\n".join(poses) + "\n", encoding="ascii")
    (HERE / "movement.tsv").write_text("\n".join(motion) + "\n", encoding="ascii")
    path = HERE / "winquake.tsv"
    path.write_text("\n".join(data) + "\n", encoding="ascii")
    print("PASS WinQuake desktop reference only: %d maps, no BlackBerry claim." % len(LEVELS))

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reuse-build", action="store_true", help="Existing test binaries only; not for fresh measurements.")
    parser.add_argument("--capture", action="store_true", help="Save private temporary indexed frames for differential tests.")
    parser.add_argument("--entities", action="store_true", help="Separate local-only full 3D frames and PVS poses.")
    args = parser.parse_args()
    check()
    if not args.reuse_build:
        build()
    run(args.capture, args.entities)
