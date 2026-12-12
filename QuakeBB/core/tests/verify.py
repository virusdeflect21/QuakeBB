"""Compare device Java core operations with unmodified WinQuake C, on a desktop.
JDK 8, BBOS 6.0 JDE and MSVC x86 required. Outputs only below tests/out."""
from pathlib import Path
from subprocess import check_output, run
import os
import math
import shutil
import sys

HERE = Path(__file__).resolve().parent
CORE = HERE.parent
GAME = CORE.parent / 'game'
ROOT = CORE.parents[1]
SRC = ROOT / 'WinQuake'
OUT = HERE / 'out'
JDE = Path(os.environ.get('JDE6', r'D:\Blackberry testing\Curve9300-Tools'))
API = JDE / 'lib/net_rim_api.jar'
BUILD = OUT / 'differential'
if HERE not in BUILD.resolve().parents:
    raise ValueError("Unexpected output path")
BUILD.mkdir(parents=True, exist_ok=True)

def java_checks():
    shutil.copyfile(HERE/'QMotionTest.src', BUILD/'QMotionTest.java')
    names = ['QAxes','QHost','QHunk','QInput','QMovement','QView','QPalette']
    files = [CORE/'src/quakebb'/(name+'.java') for name in names] + [GAME/'QTrace.java',GAME/'QuakeVM.java',
            HERE/'quakebb/QCoreTest.java', BUILD/'QMotionTest.java']
    run(['javac','-J-Xmx96m','-source','1.3','-target','1.3','-bootclasspath',str(API),
         '-d',str(BUILD),*map(str,files)],check=True,cwd=BUILD,timeout=40)
    (BUILD/'QMotionTest.java').unlink()
    java=['java','-Xmx32m','-cp',str(BUILD)]
    run(java+['quakebb.QCoreTest'],cwd=BUILD,check=True,timeout=10)
    return check_output(java+['quakebb.QMotionTest'],cwd=BUILD,timeout=10).decode('ascii')

def c_checks():
    vswhere=Path(os.environ['ProgramFiles(x86)']) / 'Microsoft Visual Studio/Installer/vswhere.exe'
    vs=check_output([str(vswhere),'-latest','-products','*','-requires',
         'Microsoft.VisualStudio.Component.VC.Tools.x86.x64','-property','installationPath'],text=True).strip()
    vc=Path(vs)/'VC/Auxiliary/Build/vcvarsamd64_x86.bat'
    if not vc.is_file() or any(c in str(vc) for c in '%!"\r\n'):
        raise ValueError("MSVC x86 Build Tools required")
    (BUILD/'portable.h').write_text(
        '#include <math.h>\n#include <string.h>\n#include <stdarg.h>\n#include <stdio.h>\n'
        '#include <stdlib.h>\n#include <setjmp.h>\n#undef _WIN32\n#undef WIN32\n',encoding='ascii')
    flags=['/nologo','/TC','/D_CRT_SECURE_NO_WARNINGS','/D_CRT_NONSTDC_NO_DEPRECATE','/Gy','/Gw',
           '/FI"'+str(BUILD/'portable.h')+'"','/W1','/O1','/fp:precise','/Fe:core_ref.exe','/I"'+str(SRC)+'"']
    # Extract verbatim functions from bf4ac42 into disposable translation units.
    # The rest of these files requires the whole server, renderer and network.
    files=[SRC/'mathlib.c',HERE/'core_ref.c']
    for name,end in (('cl_input',323), ('sv_user',430), ('view',167)):
        rows=(SRC/(name+'.c')).read_text('latin-1').splitlines(keepends=True)
        rows=rows[:55]+rows[170:end] if name=='cl_input' else rows[:end]
        unit=BUILD/(name+'_unit.c')
        unit.write_text(''.join(rows),encoding='latin-1')
        files.append(unit)
    (BUILD/'args.rsp').write_text('\n'.join(flags+['"'+str(p)+'"' for p in files]+['/link /OPT:REF']),encoding='ascii')
    (BUILD/'build.cmd').write_text('@echo off\ncall "'+str(vc)+'" >nul || exit /b 2\ncl @args.rsp\n',encoding='ascii')
    run(['cmd.exe','/d','/c','build.cmd'],cwd=BUILD,check=True,
        env=dict(os.environ,TMP=str(BUILD),TEMP=str(BUILD)),timeout=60)
    return check_output([str(BUILD/'core_ref.exe')],cwd=BUILD,timeout=10).decode('ascii')

def compare(a,b):
    columns='case pitch yaw forward side up vx vy vz ax ay az px py pz ideal flags bob rays'.split()
    java=a.strip().splitlines()
    c=b.strip().splitlines()
    assert len(java)==len(c)==360
    n=0
    errors=[]
    worst=0
    for j,r in zip(java,c):
        jj,rr=list(map(float,j.split())),list(map(float,r.split()))
        assert len(jj)==len(rr)==len(columns)
        for name,u,v in zip(columns,jj,rr):
            n+=1
            err=abs(u-v)
            worst=max(worst,err)
            if not math.isfinite(err) or err>0.00015:
                errors.append((int(rr[0]),name,u,v,err))
    if errors:
        print('first differences (index, field, Java, C, abs):',*errors[:16],sep='\n')
        raise RuntimeError('%d unequal of %d values; max abs %g'%(len(errors),n,worst))
    print('PASS 360 isolated WinQuake C vs Java cases, %d compared values, max abs %.9g'%(n,worst))

if __name__=='__main__':
    a=java_checks()
    if '--java-only' not in sys.argv:
        b=c_checks()
        compare(a,b)
