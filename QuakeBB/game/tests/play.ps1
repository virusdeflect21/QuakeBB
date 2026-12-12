$ErrorActionPreference = 'Stop'
$d = Join-Path $PSScriptRoot 'playout'
New-Item -ItemType Directory -Force -Path $d | Out-Null
$bb = (Resolve-Path "$PSScriptRoot\..\..").Path
$src = (Get-ChildItem "$bb\game\*.java").FullName
$core = "$bb\core\src\quakebb"
& javac -J-Xmx110m -source 1.3 -target 1.3 -Xlint:-options -bootclasspath 'D:\Blackberry testing\Curve9300-Tools\lib\net_rim_api.jar' -d $d $src "$core\QView.java" "$core\QPalette.java" "$core\QAxes.java" "$core\QMovement.java" "$core\QInput.java" "$bb\assets\src\quakebb\Pak.java" "$bb\integration\src\quakebb\QSave.java" "$bb\integration\src\quakebb\QCommands.java"
if ($LASTEXITCODE -ne 0) {throw 'SDK javac failed'}
Copy-Item -LiteralPath "$PSScriptRoot\QGameTest.src" -Destination "$d\QGameTest.java" -Force
Copy-Item -LiteralPath "$PSScriptRoot\QPlayProbe.src" -Destination "$d\QPlayProbe.java" -Force
try {
    & javac -J-Xmx100m -cp $d -d $d "$d\QGameTest.java" "$d\QPlayProbe.java"
    if ($LASTEXITCODE -ne 0) {throw 'test javac failed'}
} finally { Remove-Item -LiteralPath "$d\QGameTest.java"; Remove-Item -LiteralPath "$d\QPlayProbe.java" }
# These waypoints are strictly a desktop integration test. They never enter the COD.
if ($args.Count -eq 0) {
    foreach ($route in Get-Content -LiteralPath "$PSScriptRoot\levels.txt") {
        if (!$route.Trim() -or $route.StartsWith('#')) { continue }
        $fixture = $route -split ' '
        & java -Xmx64m -cp $d quakebb.QPlayProbe "$bb\..\id1\pak0.pak" @fixture
        if ($LASTEXITCODE -ne 0) {throw "game test failed: $($fixture[0])"}
    }
} else {
    & java -Xmx64m -cp $d quakebb.QPlayProbe "$bb\..\id1\pak0.pak" @args
    if ($LASTEXITCODE -ne 0) { throw 'game probe failed' }
}
