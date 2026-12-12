"""Analyze a transcription of the QuakeBB V hardware/simulator overlay; never impute frames."""
import argparse
import csv
import math
from pathlib import Path
import statistics

def summarize(path):
    batches = {}
    seen = set()
    with path.open(encoding="utf-8-sig", newline="") as f:
        for i,row in enumerate(csv.DictReader(f), start=2):
            key = tuple(row[k].strip() for k in ("target","os","build_sha256","level","run"))
            target,osver,cod,level,run = key
            if target not in ("sim9800","sim9300","device9300") or not all(key):
                raise ValueError("Missing run metadata or unsupported target, row %d" % i)
            if not osver.startswith("6.") or len(cod)!=64 or any(c not in "0123456789abcdef" for c in cod):
                raise ValueError("Use full OS 6 version and lowercase COD SHA-256, row %d" % i)
            t = int(row["window"])
            fps = float(row["fps"])
            mean, worst, free = (int(row[c]) for c in ("mean_ms","worst_ms","free_kib"))
            if not (math.isfinite(fps) and fps>=0 and 0<=mean<=worst and free>=0 and t>0):
                raise ValueError("Invalid overlay reading at row %d" % i)
            if (key,t) in seen:
                raise ValueError("Duplicate displayed window at row %d" % i)
            # The HUD truncates FPS to tenths and mean to integer milliseconds.
            if not (1000/(mean+1)<fps+.100001 and fps<=1000/max(1,mean)+.000001):
                raise ValueError("FPS/mean inconsistent at row %d; check transcription" % i)
            seen.add((key,t))
            batches.setdefault(key,[]).append((t,fps,mean,worst,free))
    if not batches:
        raise ValueError("No measurements supplied")
    for key,values in batches.items():
        values.sort()
        if [v[0] for v in values] != list(range(1,len(values)+1)):
            raise ValueError("Skipped or out-of-range window: " + repr(key))
        fps=[v[1] for v in values]
        print(" ".join(key), "%d windows; median %.1f fps, min %.1f, worst frame %d ms, minimum free %d KiB; %d/%d windows >=20 fps%s" % (
            len(values),statistics.median(fps),min(fps),max(v[3] for v in values),
            min(v[4] for v in values),sum(v>=20 for v in fps),len(values),
            " (short sample)" if len(values)<15 else ""))

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv",type=Path)
    summarize(parser.parse_args().csv)
