$ErrorActionPreference = 'Stop'
$d = Join-Path $PSScriptRoot 'trigout'
New-Item -ItemType Directory -Force -Path $d | Out-Null
$bb = (Resolve-Path "$PSScriptRoot\..\..").Path
$src = (Get-ChildItem "$bb\game\*.java").FullName
$core = "$bb\core\src\quakebb"
& javac -J-Xmx110m -source 1.3 -target 1.3 -Xlint:-options -bootclasspath 'D:\Blackberry testing\Curve9300-Tools\lib\net_rim_api.jar' -d $d $src "$core\QView.java" "$core\QPalette.java" "$core\QAxes.java" "$core\QMovement.java" "$core\QInput.java" "$bb\assets\src\quakebb\Pak.java" "$bb\integration\src\quakebb\QSave.java" "$bb\integration\src\quakebb\QCommands.java"
if ($LASTEXITCODE -ne 0) {throw 'SDK javac failed'}
Copy-Item -LiteralPath "$PSScriptRoot\QGameTest.src" -Destination "$d\QGameTest.java" -Force
Copy-Item -LiteralPath "$PSScriptRoot\QTriggers.src" -Destination "$d\QTriggers.java" -Force
try {
    & javac -J-Xmx100m -cp $d -d $d "$d\QGameTest.java" "$d\QTriggers.java"
    if ($LASTEXITCODE -ne 0) {throw 'test javac failed'}
} finally { Remove-Item -LiteralPath "$d\QGameTest.java"; Remove-Item -LiteralPath "$d\QTriggers.java" }
& java -Xmx64m -cp $d quakebb.QTriggers "$bb\..\id1\pak0.pak" "$bb\tests\movement.tsv"
if ($LASTEXITCODE -ne 0) {throw 'game tests failed'}

