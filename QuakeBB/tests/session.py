"""Desktop-only, no platform APIs. Run one bounded 32 MiB-heap Java integration sweep."""
from pathlib import Path
import subprocess
import hashlib
import json
import os
import platform
from java_parity import HERE, PROJECT, PAK

OUT = HERE / "_work" / "session"
SOURCES = []
for folder in ("assets/src/quakebb", "core/src/quakebb", "game", "integration/src/quakebb",
               "platform/src/quakebb", "render"):
    SOURCES += sorted((PROJECT/folder).glob("*.java"))
SOURCES.extend([PROJECT/"assets/tests/quakebb/DesktopPakSource.java", HERE/"SessionSweep.java"])

def main():
    OUT.mkdir(parents=True, exist_ok=True)
    subprocess.run(["javac", "-J-Xmx128m", "-encoding", "UTF-8", "-d", str(OUT), *map(str,SOURCES)],
                   check=True, cwd=HERE, timeout=50)
    opts = ["-Xmx32m", "-XX:+UseSerialGC", "-XX:ActiveProcessorCount=1"]
    p = subprocess.run(["java", *opts, "-cp", str(OUT), "quakebb.SessionSweep", str(PAK)],
                       stdout=subprocess.PIPE, text=True, cwd=HERE, timeout=60)
    print(p.stdout)
    p.check_returncode()
    (HERE/"session.tsv").write_text(p.stdout, encoding="ascii")
    sha = hashlib.sha256()
    for f in SOURCES:
        sha.update(f.relative_to(PROJECT).as_posix().encode("utf-8") + b"\0" +
                   f.read_bytes().replace(b"\r\n", b"\n") + b"\0")
    metadata = dict(platform=platform.system(), architecture=platform.machine(), vm_args=opts,
                    java=subprocess.check_output(["java", "-version"], stderr=subprocess.STDOUT, text=True).strip(),
                    source_count=len(SOURCES), input_sha256=sha.hexdigest(),
                    scope="desktop JVM, QSession.frame only; no display, native audio output or RMS")
    (HERE/"session-meta.json").write_text(json.dumps(metadata,indent=2)+"\n",encoding="utf-8")

if __name__ == "__main__":
    main()
