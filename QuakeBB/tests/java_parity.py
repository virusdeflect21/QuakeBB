"""Compile desktop-only integration and run against checked-in WinQuake TSV vectors."""
from pathlib import Path
from subprocess import run, PIPE

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parent
CLASSES = HERE / "_work" / "classes"
PAK = PROJECT.parent / "id1" / "pak0.pak"
SOURCES = [PROJECT / "assets/src/quakebb/Pak.java", PROJECT / "assets/tests/quakebb/DesktopPakSource.java",
           *sorted((PROJECT / "render").glob("*.java")), HERE / "DesktopParity.java"]

def main():
    CLASSES.mkdir(parents=True, exist_ok=True)
    run(["javac", "-J-Xmx128m", "-encoding", "UTF-8", "-d", str(CLASSES), *map(str, SOURCES)],
        check=True, cwd=HERE, timeout=40)
    p = run(["java", "-Xmx64m", "-cp", str(CLASSES), "quakebb.DesktopParity", str(PAK),
             str(HERE / "winquake.tsv")], stdout=PIPE, text=True, cwd=HERE, timeout=30)
    print(p.stdout)
    p.check_returncode()
    (HERE / "java-parity.tsv").write_text(p.stdout, encoding="ascii")

if __name__ == "__main__":
    main()
