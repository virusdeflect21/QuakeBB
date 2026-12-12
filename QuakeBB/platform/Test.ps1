[CmdletBinding()]
param([string]$Jdk=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
if (!$Jdk) { $Jdk=Split-Path -Parent (Split-Path -Parent (Get-Command 'javac.exe').Source) }
$out=Join-Path $PSScriptRoot 'build\host-tests'
[IO.Directory]::CreateDirectory($out) | Out-Null
$files=@('KeyLayout','KeyPump','KeyTarget','SaveStore','SlotStore') | ForEach-Object { "$PSScriptRoot\src\quakebb\$_.java" }
& "$Jdk\bin\javac.exe" -J-Xmx96m -source 1.3 -target 1.3 -Xlint:-options -d $out @files "$PSScriptRoot\test\quakebb\PlatformTests.java"
if ($LASTEXITCODE) { throw 'Host-test compilation failed' }
& "$Jdk\bin\java.exe" -Xmx32m -cp $out quakebb.PlatformTests
if ($LASTEXITCODE) { throw 'Host-test failure' }
