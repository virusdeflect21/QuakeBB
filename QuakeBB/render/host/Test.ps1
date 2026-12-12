# Windows PowerShell 5 / 7. Run from any directory, using the JDK 8 on PATH.
param(
    [string]$Sdk='D:\Blackberry testing\Curve9300-Tools',
    [string]$Pak='',
    [switch]$SkipPreverify
)
$ErrorActionPreference='Stop'
$render=Split-Path -Parent $PSScriptRoot
$api=Join-Path $Sdk 'lib\net_rim_api.jar'
$pre=Join-Path $Sdk 'bin\preverify.exe'
if(!$Pak) { $Pak=Join-Path $render '..\..\id1\pak0.pak' }
$Pak=(Resolve-Path -LiteralPath $Pak).Path
Push-Location -LiteralPath $render
try {
    $work='host\out'
    $classes="$work\classes"
    $hostClasses="$work\checks"
    foreach($dir in $classes, $hostClasses) {
        New-Item -Path $dir -ItemType Directory -Force | Out-Null
    }
    $src=@(Get-ChildItem -LiteralPath $render -Filter '*.java' -File | Select-Object -ExpandProperty FullName)
    & javac -J-Xmx96m -J-XX:ActiveProcessorCount=1 -source 1.3 -target 1.3 -Xlint:-options -g:none -bootclasspath $api -d $classes @src
    if($LASTEXITCODE) { throw 'OS 6 API compile failed' }
    if(!$SkipPreverify) {
        & $pre -classpath $api -d "$work\verified" $classes
        if($LASTEXITCODE) { throw 'OS 6 preverify failed' }
    }
    $checks=@('BspCheck','RenderCheck')
    foreach($test in $checks) {
        Copy-Item -LiteralPath "host\$test.java.in" -Destination "$hostClasses\$test.java"
        & javac -J-Xmx96m -J-XX:ActiveProcessorCount=1 -classpath $classes -d $hostClasses "$hostClasses\$test.java"
        if($LASTEXITCODE) { throw "Host check compile failed: $test" }
        & java -Xmx64m -XX:ActiveProcessorCount=1 -cp "$classes;$hostClasses" "quakebb.$test" $Pak
        if($LASTEXITCODE) { throw "Host check failed: $test" }
    }
} finally {
    Pop-Location
}

