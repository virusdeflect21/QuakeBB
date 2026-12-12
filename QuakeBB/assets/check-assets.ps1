param(
    [string]$SDK='D:\Blackberry testing\Curve9300-Tools',
    [string]$PakPath=(Join-Path $PSScriptRoot '..\..\id1\pak0.pak')
)
$ErrorActionPreference='Stop'
$jar=Join-Path $SDK 'lib\net_rim_api.jar'
$pre=Join-Path $SDK 'bin\preverify.exe'
$out=Join-Path $PSScriptRoot 'build'
$device=Join-Path $out 'device'
$verified=Join-Path $out 'verified'
$hostbin=Join-Path $out 'host'
foreach ($d in $device,$verified,$hostbin) { [void](New-Item -ItemType Directory -Force -Path $d) }
$src=(Get-ChildItem -Path "$PSScriptRoot\src\quakebb\*.java","$PSScriptRoot\bb\quakebb\*.java").FullName
$test=(Get-ChildItem -Path "$PSScriptRoot\tests\quakebb\*.java").FullName
javac -J-Xmx128m -encoding US-ASCII -source 1.3 -target 1.3 -Xlint:-options -bootclasspath $jar -d $device $src
if ($LASTEXITCODE) { throw "BlackBerry API compilation failed" }
& $pre -classpath $jar -d $verified $device
if ($LASTEXITCODE) { throw "JDE preverification failed" }
Write-Host 'JDE API compile and preverification passed'
javac -J-Xmx128m -encoding US-ASCII -cp $device -d $hostbin $test
if ($LASTEXITCODE) { throw "Desktop test compilation failed" }
java -Xmx20m -cp "$hostbin;$device" quakebb.AssetCheck $PakPath
if ($LASTEXITCODE) { throw "Asset checks failed" }
