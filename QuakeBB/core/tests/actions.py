"""Mixed-input C-vs-Java parity diagnostic. Run desktop_reference.py and live.py before this.
Only additional C and Java test entry points are built. No duplicate engine build.
"""
from pathlib import Path
import math,os,shutil,subprocess,sys
HERE=Path(__file__).resolve().parent
PROJECT=HERE.parents[1]
ROOT=PROJECT.parent
OBJ=PROJECT/'tests/_work/desktop'
OUT=HERE/'out/actions'
LIVE=HERE/'out/live'
if HERE not in OUT.resolve().parents: raise ValueError("unexpected output path")
OUT.mkdir(parents=True,exist_ok=True)
vswhere=Path(os.environ['ProgramFiles(x86)']) / 'Microsoft Visual Studio/Installer/vswhere.exe'
vs=subprocess.check_output([str(vswhere),'-latest','-products','*','-requires',
    'Microsoft.VisualStudio.Component.VC.Tools.x86.x64','-property','installationPath'],text=True).strip()
vc=Path(vs)/'VC/Auxiliary/Build/vcvarsamd64_x86.bat'
if not vc.is_file() or any(c in str(vc) for c in '%!"\r\n'): raise ValueError("MSVC x86 Build Tools required")
flags=['/nologo','/D_CRT_SECURE_NO_WARNINGS','/D_CRT_NONSTDC_NO_DEPRECATE',
       '/FI"'+str(OBJ/'portable.h')+'"','/W1','/O1','/fp:precise','/Fe:actions_ref.exe','/I"'+str(ROOT/'WinQuake')+'"']
files=[HERE/'actions_ref.c']+[OBJ/(Path(s.strip('"')).stem+'.obj') for s in (OBJ/'args.rsp').read_text().splitlines()
                            if s.endswith('.c"') and not s.endswith('reference.c"')]
if not all(p.is_file() for p in files) or len(files)<50: raise RuntimeError('run QuakeBB/tests/desktop_reference.py first')
(OUT/'args.rsp').write_text('\n'.join(flags+['"'+str(p)+'"' for p in files]),encoding='ascii')
(OUT/'build.cmd').write_text('@echo off\ncall "'+str(vc)+'" >nul || exit /b 2\ncl @args.rsp\n',encoding='ascii')
subprocess.run(['cmd.exe','/d','/c','build.cmd'],cwd=OUT,check=True,env=dict(os.environ,TMP=str(OUT),TEMP=str(OUT)),timeout=30)
test=OUT/'QActionLive.java'
shutil.copyfile(HERE/'QActionLive.src',test)
try:
    subprocess.run(['javac','-J-Xmx96m','-cp',str(LIVE),'-d',str(OUT),str(test)],check=True,cwd=OUT,timeout=30)
finally:
    test.unlink()
keys={128:'forward',129:'back',130:'left',131:'right',97:'moveleft',100:'moveright',
      134:'speed',133:'attack',32:'jump',149:'lookup',150:'lookdown',132:'strafe'}
events={1:[128],5:[32],7:[-32],8:[100],11:[-100],12:[131],16:[-131,-128],18:[97],21:[134],
        23:[-97,-134],24:[149],27:[-149],29:[150],32:[-150],34:[129],38:[-129],40:[130],43:[-130],
        45:[132,131],48:[-131,-132],49:[133],58:[-133],60:[128,134],65:[-134],68:[-128]}
ticks=72
def ckey(k): return ('+' if k>0 else '-')+keys[abs(k)]+' '+str(abs(k))
def commands(convert):
    return ('\n'.join(' '.join(map(convert,events.get(i,[]))) if convert is str else ';'.join(map(convert,events.get(i,[])))
                     for i in range(1,ticks+1))+'\n').encode('ascii')
fields='tick x y z vx vy vz pitch yaw water shells hp forward side up button0 button2 eyeZ eyePitch eyeYaw'.split()
total=correct=body=inputs=camera=0
for name in ['start']+['e1m%d'%i for i in range(1,9)]:
    cref=subprocess.check_output([str(OUT/'actions_ref.exe'),'-basedir',str(ROOT),'+map',name],cwd=OUT,
                                 timeout=12,input=commands(ckey)).decode('latin-1').splitlines()
    ready=next(line.split() for line in cref if line.startswith('READY '))
    neutral=ready[1]
    if name=='start': print('native frame clocks:',ready[1:])
    c=[line[5:] for line in cref if line.startswith('TEST ')]
    j=subprocess.check_output(['java','-Xmx40m','-cp',str(OUT)+os.pathsep+str(LIVE),'quakebb.QActionLive',
            str(ROOT/'id1/pak0.pak'),name,neutral],cwd=OUT,timeout=12,input=commands(str)).decode('ascii').splitlines()
    if len(c)!=len(j) or len(c)!=ticks: raise ValueError((name,len(c),len(j)))
    (OUT/(name+'_C.txt')).write_text('\n'.join(c),encoding='ascii')
    (OUT/(name+'_Java.txt')).write_text('\n'.join(j),encoding='ascii')
    first={}
    for ref,run in zip(c,j):
        a,b=[list(map(float,row.split())) for row in (ref,run)]
        if len(a)!=len(fields) or len(b)!=len(fields): raise ValueError((a,b))
        bad=[]
        for index,(field,u,v) in enumerate(zip(fields,a,b)):
            if not math.isfinite(u-v) or abs(u-v)>.001:
                bad.append(index)
                first.setdefault(field,(int(a[0]),round(u,5),round(v,5)))
        total+=1
        correct+=not bad
        body+=not any(1<=f<=11 for f in bad)
        inputs+=not any(12<=f<=16 for f in bad)
        camera+=not any(f>16 for f in bad)
    if '--rng' in sys.argv and name in ('e1m5','e1m6'):
        sz=['java','-Xmx40m','-cp',str(OUT)+os.pathsep+str(LIVE),'quakebb.QActionLive',str(ROOT/'id1/pak0.pak'),name,neutral,'rng']
        z=subprocess.run(sz,cwd=OUT,timeout=12,input=commands(str),capture_output=True,check=True)
        states=[int(v.split()[1])&0xffffffff for v in z.stderr.decode('ascii').splitlines() if v.startswith('RNG')]
        seed=1;idx={};pairs={};last=None
        for step in range(60000):
            idx[seed]=step
            seed=(seed*214013+2531011)&0xffffffff
            cur=(seed>>16)&32767
            if step>0: pairs[(last,cur)]=step-1
            last=cur
        for t in [0,1,2,3,5,10,15,19,22,33,49,62,72]:
            lines=subprocess.check_output([str(OUT/'actions_ref.exe'),'-basedir',str(ROOT),'+map',name],cwd=OUT,
                timeout=12,input=b''.join(commands(ckey).splitlines(keepends=True)[:t])).decode('latin-1').splitlines()
            key=next(tuple(map(int,row.split()[1:])) for row in lines if row.startswith('NEXT '))
            print(name,'tick',t,'C calls',pairs.get(key),'Java calls',idx.get(states[int(neutral)+t]))
    print(name,first or 'all within 0.001')
print('Mixed input: %d frames, %d matching movement+player, %d matching controls, %d matching camera, %d matching all'%(total,body,inputs,camera,correct))
if inputs!=total: raise RuntimeError('control mismatch')
