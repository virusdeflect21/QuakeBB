# MIDP and BB OS 6 package. Windows PowerShell 5.1/7; JDK 8 + JDE 6.
[CmdletBinding()]
param(
    [switch]$Probe,
    [string]$Sdk = 'D:\Blackberry testing\Curve9300-Tools',
    [string]$Jdk = $env:JAVA_HOME,
    [string]$Version = '0.1.0',
    [string]$KeyMap = '',
    [string]$PakUrl = ''
)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
if (!$Jdk) { $Jdk=Split-Path -Parent (Split-Path -Parent (Get-Command 'javac.exe').Source) }
$java=Join-Path $Jdk 'bin\java.exe'
$javac=Join-Path $Jdk 'bin\javac.exe'
$jar=Join-Path $Jdk 'bin\jar.exe'
$pre=Join-Path $Sdk 'bin\preverify.exe'
$rapc=Join-Path $Sdk 'bin\rapc.jar'
$api=Join-Path $Sdk 'lib\net_rim_api.jar'
foreach ($tool in $java,$javac,$jar,$pre,$rapc,$api) {
    if (!(Test-Path -LiteralPath $tool -PathType Leaf)) { throw "Missing: $tool" }
}
if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw 'Use a numeric x.y.z version.' }
if ($KeyMap -and $KeyMap -notmatch '^\d+=\d+(;\d+=\d+)*;?$') { throw 'Expected decimal source=destination;... in -KeyMap' }
if ($PakUrl -and $PakUrl -notmatch '^file:///[A-Za-z0-9_./% -]+\.pak$') { throw 'Expected a file:/// URL to a .pak.' }
$module=if ($Probe) { 'QuakeBBProbe' } else { 'QuakeBB' }
$entry="quakebb.$module"
$source=@()
if ($Probe) {
    $source+= (Get-Item -LiteralPath "$root\assets\src\quakebb\Pak.java").FullName
    $source+= (Get-Item -LiteralPath "$root\assets\bb\quakebb\FilePakSource.java").FullName
    $folders=@('platform\src','platform\bb','platform\probe')
} else {
    $folders=@('platform\src','platform\bb','assets\src','assets\bb','core\src','game\src','render\src','integration\src','integration\bb')
    foreach ($dir in 'game','render') {
        $folder=Join-Path $root $dir
        if (Test-Path -LiteralPath $folder) {
            $source+= @(Get-ChildItem -LiteralPath $folder -File -Filter '*.java' | Select-Object -ExpandProperty FullName)
        }
    }
}
foreach ($dir in $folders) {
    $folder=Join-Path $root $dir
    if (Test-Path -LiteralPath $folder) {
        $source+= @(Get-ChildItem -LiteralPath $folder -Recurse -File -Filter '*.java' | Select-Object -ExpandProperty FullName)
    }
}
$source=@($source | Sort-Object -Unique)
if (!($source -match "\\$module\.java$")) {
    throw "Missing $entry entry point. Use -Probe only for the separate SDK diagnostic."
}

# A unique work directory prevents stale classes entering a release.
$name=$module+'-'+[DateTime]::UtcNow.ToString('yyyyMMdd-HHmmssfff')
$work=Join-Path $PSScriptRoot "build\$name"
$dist=Join-Path $PSScriptRoot "dist\$module"
$ota=Join-Path $dist 'ota'
[IO.Directory]::CreateDirectory("$work\classes") | Out-Null
Push-Location -LiteralPath $work
try {
    $manifest=@(
        'Manifest-Version: 1.0',
        "MIDlet-Name: $module",
        "MIDlet-1: $module,,$entry",
        "MIDlet-Version: $Version",
        'MIDlet-Vendor: QuakeBB',
        'MicroEdition-Configuration: CLDC-1.1',
        'MicroEdition-Profile: MIDP-2.0',
        'MIDlet-Permissions-Opt: javax.microedition.io.Connector.file.read'
    )
    if ($KeyMap) { $manifest+="QuakeBB-Keys: $KeyMap" }
    if ($PakUrl) { $manifest+="QuakeBB-Pak: $PakUrl" }
    $manifest+=''
    [IO.File]::WriteAllLines("$work\MANIFEST.MF",[string[]]$manifest,[Text.Encoding]::ASCII)
    Write-Host "Compiling $($source.Count) Java sources for $module"
    & $javac -J-Xmx192m -encoding UTF-8 -Xlint:-options -source 1.3 -target 1.3 -g:none -bootclasspath $api -d classes @source
    if ($LASTEXITCODE) { throw "javac failed ($LASTEXITCODE)" }
    & $pre -classpath $api -d verified classes
    if ($LASTEXITCODE) { throw "preverify failed ($LASTEXITCODE)" }
    & $jar cfm "$module.jar" MANIFEST.MF -C verified quakebb
    if ($LASTEXITCODE) { throw "jar failed ($LASTEXITCODE)" }
    $jarBytes=(Get-Item -LiteralPath "$module.jar").Length
    $jad=@($manifest | Where-Object { $_ }) + @("MIDlet-Jar-URL: $module.jar","MIDlet-Jar-Size: $jarBytes")
    [IO.File]::WriteAllLines("$work\$module.jad",[string[]]$jad,[Text.Encoding]::ASCII)
    & $java -Xmx256m -jar $rapc "import=$api" "codename=$module" -midlet "jad=$module.jad" "$module.jar" > rapc.log
    if ($LASTEXITCODE -or !(Test-Path -LiteralPath "$module.cod")) {
        Get-Content -LiteralPath rapc.log -Tail 18 | Write-Host
        throw "rapc failed; see $work\rapc.log"
    }
    if (Test-Path "$module.csl") {
        Write-Warning "Required-signature list: $work\$module.csl. Check signing before device use."
    }
    # rapc on an imported JAR leaves the JAD unmodified. Generate RIM fields
    # from the actual (possibly multi-module) output rather than UpdateJad.
    [IO.Directory]::CreateDirectory("$work\ota") | Out-Null
    $raw=[IO.File]::ReadAllBytes("$work\$module.cod")
    if ($raw.Length -lt 16) { throw 'COD truncated' }
    $parts=@()
    if ($raw[0] -eq 0x50 -and $raw[1] -eq 0x4b) {
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip=[IO.Compression.ZipFile]::OpenRead("$work\$module.cod")
        try {
            foreach ($part in $zip.Entries) {
                if ($part.FullName -notmatch ('^'+$module+'(?:-\d+)?\.cod$')) { throw "Unexpected member $($part.FullName)" }
                $path=Join-Path "$work\ota" $part.FullName
                [IO.Compression.ZipFileExtensions]::ExtractToFile($part,$path)
                $parts+=$part.FullName
            }
        } finally { $zip.Dispose() }
    } else {
        Copy-Item -LiteralPath "$module.cod" -Destination .\ota
        $parts+="$module.cod"
    }
    if ($parts.Count -eq 0) { throw 'No COD parts' }
    $jad+="RIM-COD-Module-Name: $module"
    $jad+='RIM-MIDlet-Flags-1: 0'
    $total=0L
    for ($i=0;$i -lt $parts.Count;$i++) {
        $suffix=if ($i -eq 0) { '' } else { "-$i" }
        $file="$module$suffix.cod"
        if (!($parts -contains $file)) { throw "Missing COD sibling $file" }
        $path=Join-Path "$work\ota" $file
        $bytes=[IO.File]::ReadAllBytes($path)
        if ($bytes.Length -lt 16 -or [BitConverter]::ToUInt32($bytes,0) -ne [uint32]4294951134) {
            throw "Invalid BlackBerry COD $file"
        }
        $sha1=(Get-FileHash -LiteralPath $path -Algorithm SHA1).Hash.ToLowerInvariant()
        $sha1=($sha1 -replace '(..)', '$1 ').Trim()
        $jad+="RIM-COD-URL$($suffix): $file"
        $jad+="RIM-COD-Size$($suffix): $($bytes.Length)"
        $jad+="RIM-COD-SHA1$($suffix): $sha1"
        $total+=$bytes.Length
    }
    [IO.File]::WriteAllText("$work\ota\$module.jad",($jad -join [Environment]::NewLine)+[Environment]::NewLine,[Text.Encoding]::ASCII)
    [IO.Directory]::CreateDirectory($ota) | Out-Null
    Copy-Item -LiteralPath "$work\$module.cod" -Destination $dist
    foreach ($f in $parts) { Copy-Item -LiteralPath "$work\ota\$f" -Destination $ota }
    Copy-Item -LiteralPath "$work\ota\$module.jad" -Destination $ota
    # Keep the optional linked JAR with the JAD; use the COD(s) on BlackBerry.
    Copy-Item -LiteralPath "$work\$module.jar" -Destination $ota
    Write-Host "$module : $total COD bytes, $($parts.Count) module(s), no PAK."
    Write-Host "Desktop loader: $dist\$module.cod"
    Write-Host "OTA: $ota\$module.jad and listed siblings"
    Write-Host "Compiler log: $work\rapc.log"
} finally { Pop-Location }
