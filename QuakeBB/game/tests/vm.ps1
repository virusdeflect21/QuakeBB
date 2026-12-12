$ErrorActionPreference = "Stop"
$d = Join-Path $PSScriptRoot 'out'
New-Item -ItemType Directory -Force -Path $d | Out-Null
Copy-Item -LiteralPath "$PSScriptRoot\QVMTest.src" -Destination "$d\QVMTest.java" -Force
& javac -J-Xmx100m -source 1.3 -target 1.3 -bootclasspath 'D:\Blackberry testing\Curve9300-Tools\lib\net_rim_api.jar' -d $d "$PSScriptRoot\..\QuakeVM.java"
if ($LASTEXITCODE -ne 0) {throw 'SDK javac failed'}
& javac -J-Xmx100m -cp $d -d $d "$d\QVMTest.java"
if ($LASTEXITCODE -ne 0) {throw 'test javac failed'}
Remove-Item -LiteralPath "$d\QVMTest.java"
& java -Xmx64m -cp $d quakebb.QVMTest "$PSScriptRoot\..\..\..\id1\pak0.pak"
if ($LASTEXITCODE -ne 0) {throw 'VM tests failed'}

