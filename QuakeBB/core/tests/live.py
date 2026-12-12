"""Compile the core with real QGame, Pak and renderer, then run host checks."""
from pathlib import Path
import os,shutil,subprocess
HERE=Path(__file__).resolve().parent
PROJECT=HERE.parents[1]
OUT=HERE/'out/live'
if HERE not in OUT.resolve().parents:
    raise RuntimeError("unexpected output location")
OUT.mkdir(parents=True,exist_ok=True)
API=Path(os.environ.get("JDE6",r"D:\Blackberry testing\Curve9300-Tools"))/'lib/net_rim_api.jar'
src=[]
for d in ['core/src/quakebb','game','assets/src/quakebb','render']:
    src+=sorted((PROJECT/d).glob('*.java'))
subprocess.run(['javac','-J-Xmx128m','-source','1.3','-target','1.3','-bootclasspath',str(API),
                '-d',str(OUT),*map(str,src)],cwd=OUT,check=True,timeout=40)
test=OUT/'QEffectsLive.java'
shutil.copyfile(HERE/'QEffectsLive.src',test)
try:
    subprocess.run(['javac','-J-Xmx96m','-cp',str(OUT),'-d',str(OUT),
                    str(PROJECT/'assets/tests/quakebb/DesktopPakSource.java'),str(test)],cwd=OUT,check=True,timeout=25)
finally:
    test.unlink()
subprocess.run(['java','-Xmx48m','-cp',str(OUT),'quakebb.QEffectsLive',str(PROJECT.parent/'id1/pak0.pak')],
               cwd=OUT,check=True,timeout=90)
