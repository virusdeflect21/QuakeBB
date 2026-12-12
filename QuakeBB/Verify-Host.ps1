# QuakeBB deterministic desktop smoke checks. This is not a mobile benchmark.
[CmdletBinding()]
param([string]$Pak)
$ErrorActionPreference='Stop'
$repo=Split-Path -Parent $PSScriptRoot
if(!$Pak){$Pak=Join-Path $repo 'id1\pak0.pak'}
$Pak=(Get-Item -LiteralPath $Pak -ErrorAction Stop).FullName
$source=@()
foreach($dir in 'core/src','assets/src','integration/src','platform/src') {
    $source+= @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot $dir) -Recurse -File -Filter '*.java' | ForEach-Object FullName)
}
foreach($dir in 'game','render') {
    $source+= @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot $dir) -File -Filter '*.java' | ForEach-Object FullName)
}
$source+= @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'integration/test') -Recurse -File -Filter '*.java' | ForEach-Object FullName)
$source+= (Join-Path $PSScriptRoot 'assets/tests/quakebb/DesktopPakSource.java')
$out=Join-Path $PSScriptRoot ('out/host-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmssfff'))
New-Item -ItemType Directory -Path $out -Force | Out-Null
javac -source 1.3 -target 1.3 -Xlint:-options -d $out $source
if($LASTEXITCODE -ne 0){throw "Host compile failed: $LASTEXITCODE"}
foreach($name in 'QCommandsTest','QGfxPakTest','QSaveTest','QSessionSmoke') {
    java -Xmx32m -cp $out "quakebb.$name" $Pak
    if($LASTEXITCODE -ne 0){throw "Host fixture failed: $name"}
}
