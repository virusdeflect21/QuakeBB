# Create a code-and-COD-only QuakeBB experimental archive. No PAK.
[CmdletBinding()]
param([string]$Version='0.1.2')
$ErrorActionPreference='Stop'
if($Version -notmatch '^\d+\.\d+\.\d+$'){throw 'Expected x.y.z'}
$repo=Split-Path -Parent $PSScriptRoot
$bundle=Join-Path $PSScriptRoot 'out'
New-Item -ItemType Directory -Path $bundle -Force | Out-Null
$target=Join-Path $bundle ("QuakeBB-$Version-experimental.zip")
$dist=Join-Path $PSScriptRoot 'platform/dist/QuakeBB'
$jad=Join-Path $dist 'ota/QuakeBB.jad'
if(!(Test-Path -LiteralPath $jad -PathType Leaf)){throw 'Run platform/Build.ps1 first'}
$lines=Get-Content -LiteralPath $jad
if(!($lines -contains "MIDlet-Version: $Version")){throw 'Rebuild with matching version'}
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$stream=[IO.File]::Open($target,[IO.FileMode]::CreateNew)
$z=New-Object System.IO.Compression.ZipArchive($stream,[IO.Compression.ZipArchiveMode]::Create)
function Add-QFile([string]$Path,[string]$Member) {
    $file=Get-Item -LiteralPath $Path -ErrorAction Stop
    if($file.Attributes -band [IO.FileAttributes]::ReparsePoint){throw "Reparse point not allowed: $Path"}
    if($Member -notmatch '\.(cod|jad|java|ps1|md|txt|c|py|src|tsv|json)$'){throw "Unapproved archive entry: $Member"}
    [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($z,$file.FullName,$Member,[IO.Compression.CompressionLevel]::Optimal) | Out-Null
}
try {
    Add-QFile (Join-Path $dist 'QuakeBB.cod') 'install/QuakeBB.cod'
    Add-QFile $jad 'ota/QuakeBB.jad'
    $ota=Join-Path $dist 'ota'
    foreach($line in $lines){
        if($line -match '^RIM-COD-URL(?:-\d+)?: (QuakeBB(?:-\d+)?\.cod)\s*$') {
            Add-QFile (Join-Path $ota $Matches[1]) ("ota/"+$Matches[1])
        }
    }
    Add-QFile (Join-Path $repo 'PORT_STATUS.md') 'PORT_STATUS.md'
    Add-QFile (Join-Path $repo 'gnu.txt') 'gnu.txt'
    foreach($name in 'README.md','PERFORMANCE.md','Verify-Host.ps1','Package-Experimental.ps1') {
        Add-QFile (Join-Path $PSScriptRoot $name) ("QuakeBB/"+$name)
    }
    foreach($d in 'assets/src','assets/bb','assets/tests','core/src','platform/src','platform/bb','platform/probe','integration/src','integration/bb','integration/test'){
        $f=Join-Path $PSScriptRoot $d
        if(Test-Path -LiteralPath $f) {
            foreach($file in Get-ChildItem -LiteralPath $f -Recurse -File -Filter '*.java') {
                Add-QFile $file.FullName ("QuakeBB/"+$file.FullName.Substring($PSScriptRoot.Length+1).Replace('\','/'))
            }
        }
    }
    foreach($d in 'game','render','game/tests','render/host','core/tests','platform','platform/tests','assets','tests'){
        $f=Join-Path $PSScriptRoot $d
        if(Test-Path -LiteralPath $f) {
            foreach($file in Get-ChildItem -LiteralPath $f -File | Where-Object Extension -match '^\.(java|ps1|md|c|py|src|tsv|json)$') {
                Add-QFile $file.FullName ("QuakeBB/"+$d+"/"+$file.Name)
            }
        }
    }
} finally { $z.Dispose(); $stream.Dispose() }
$read=[IO.Compression.ZipFile]::OpenRead($target)
try {
    if(!($read.Entries.FullName -contains 'install/QuakeBB.cod') -or
       !($read.Entries.FullName -contains 'ota/QuakeBB.jad') -or
       ($read.Entries.FullName -match '(?i)\.(pak|exe|jar|png|wav)$')) {throw 'Archive verification failed'}
    Write-Output ("Verified archive: {0} entries; {1} bytes; no PAK." -f $read.Entries.Count,(Get-Item $target).Length)
} finally { $read.Dispose() }
Get-FileHash -LiteralPath $target -Algorithm SHA256 | Format-List

