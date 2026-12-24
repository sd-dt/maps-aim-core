param(
    [string]$Version = '',
    [switch]$SkipDeploy
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$W = 'D:\1sd_dt\mapsaimcore'
$SRC = Join-Path $W 'src263\java'
$RES = Join-Path $W 'src263\resources'
$CLS = Join-Path $W 'out\cls263'
$JAVA = 'D:\1sd_dt\toolchain\zulu\zulu25.36.205-ca-jdk25.0.4.1-win_x64\bin\javac.exe'
$JAR = 'D:\1sd_dt\toolchain\zulu\zulu25.36.205-ca-jdk25.0.4.1-win_x64\bin\jar.exe'

$MCJAR = 'D:\1sd_dt\packs\_tmp\azusa-port\mc26.3.jar'
if (-not (Test-Path -LiteralPath $MCJAR)) { throw "mc 26.3 jar missing: $MCJAR" }

$LIBS = 'D:\1sd_dt\mc\-shot 2.6.8\.minecraft\libraries'
$INST = 'D:\1sd_dt\mc\-shot 2.6.8\.minecraft\versions\Azusa-26.3-lite-test'
$MODS = Join-Path $INST 'mods'
$VJSON = Join-Path $INST 'Azusa-26.3-lite-test.json'

$cpParts = New-Object System.Collections.Generic.List[string]
$cpParts.Add($MCJAR)

# version json libraries (with inheritance chain)
$seen = @{}
function Add-VersionLibraries([string]$jsonPath) {
    $j = Get-Content -LiteralPath $jsonPath -Raw | ConvertFrom-Json
    if ($j.inheritsFrom) {
        $parent = Join-Path (Split-Path $jsonPath -Parent) ("..\" + $j.inheritsFrom + "\" + $j.inheritsFrom + ".json")
        if (Test-Path -LiteralPath $parent) { Add-VersionLibraries $parent }
    }
    foreach ($l in $j.libraries) {
        if ($l.downloads -and $l.downloads.artifact -and $l.downloads.artifact.path) {
            $p = Join-Path $LIBS ($l.downloads.artifact.path -replace '/', '\')
            if ((Test-Path -LiteralPath $p) -and -not $seen.ContainsKey($p)) { $seen[$p] = 1; $cpParts.Add($p) }
        }
    }
}
if (Test-Path -LiteralPath $VJSON) { Add-VersionLibraries $VJSON }

# mixin + asm
$extra = @(
    (Join-Path $LIBS 'net\fabricmc\sponge-mixin\0.17.5+mixin.0.8.7\sponge-mixin-0.17.5+mixin.0.8.7.jar'),
    (Join-Path $LIBS 'net\fabricmc\fabric-loader\0.20.1\fabric-loader-0.20.1.jar')
)
$extra += Get-ChildItem -LiteralPath (Join-Path $LIBS 'org\ow2\asm') -Recurse -Filter 'asm-9.10.1*.jar' | ForEach-Object { $_.FullName }
foreach ($p in $extra) { if ((Test-Path -LiteralPath $p) -and -not $seen.ContainsKey($p)) { $seen[$p] = 1; $cpParts.Add($p) } }
# fabric-api split jars
$fapiDir = 'D:\1sd_dt\packs\_tmp\imover\fapi-libs'
if (Test-Path -LiteralPath $fapiDir) {
    Get-ChildItem -LiteralPath $fapiDir -Filter '*.jar' | ForEach-Object {
        if (-not $seen.ContainsKey($_.FullName)) { $seen[$_.FullName] = 1; $cpParts.Add($_.FullName) }
    }
}

# modmenu from instance mods
Get-ChildItem -LiteralPath $MODS -Filter '*.jar' | Where-Object { $_.Name -match 'modmenu' } | ForEach-Object {
    if (-not $seen.ContainsKey($_.FullName)) { $seen[$_.FullName] = 1; $cpParts.Add($_.FullName) }
}

$cp = ($cpParts -join ';')

if (Test-Path -LiteralPath $CLS) { Remove-Item -LiteralPath $CLS -Recurse -Force }
New-Item -ItemType Directory -Force -Path $CLS | Out-Null

$srcs = Get-ChildItem -LiteralPath $SRC -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
$cpFile = Join-Path $W 'out\cp263.txt'
[System.IO.File]::WriteAllText($cpFile, $cp, (New-Object System.Text.UTF8Encoding($false)))
$argsFile = Join-Path $W 'out\args263.txt'
$cpQ = '"' + (($cp -replace '\\', '/')) + '"'
$srcsQ = $srcs | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }
$lines = @('-encoding', 'UTF-8', '-proc:none', '-nowarn', '--release', '25', '-cp', $cpQ, '-d', ('"' + ($CLS -replace '\\', '/') + '"')) + $srcsQ
[System.IO.File]::WriteAllLines($argsFile, $lines, (New-Object System.Text.UTF8Encoding($false)))

$logFile = Join-Path $W 'out\javac263.log'
$cmdLine = '"' + $JAVA + '" -J-Duser.language=en "@' + $argsFile + '" > "' + $logFile + '" 2>&1'
& cmd /c $cmdLine
$exit = $LASTEXITCODE
$out = [System.IO.File]::ReadAllText($logFile)
if ($exit -ne 0) {
    [System.IO.File]::WriteAllText((Join-Path $W 'out\javac263.log'), $out)
    $all = $out -split "\r?\n" | Where-Object { $_ -match ': error:' }
    Write-Host ("errors: " + $all.Count)
    throw 'javac263 failed'
}
Write-Host 'javac263 OK'

$baseVer = (Get-Content -LiteralPath (Join-Path $RES 'fabric.mod.json') -Raw | ConvertFrom-Json).version
if ($Version -ne '') {
    $text = [System.IO.File]::ReadAllText((Join-Path $RES 'fabric.mod.json'))
    $text = [regex]::Replace($text, '"version"\s*:\s*"[^"]*"', '"version": "' + $Version + '"')
    [System.IO.File]::WriteAllText($RES + '\fabric.mod.json', $text, (New-Object System.Text.UTF8Encoding($false)))
}
$modVer = (Get-Content -LiteralPath (Join-Path $RES 'fabric.mod.json') -Raw | ConvertFrom-Json).version

$pkg = Join-Path $W 'pkgbuild263'
if (Test-Path -LiteralPath $pkg) { Remove-Item -LiteralPath $pkg -Recurse -Force }
New-Item -ItemType Directory -Force -Path $pkg | Out-Null
Copy-Item -Path (Join-Path $CLS '*') -Destination $pkg -Recurse -Force
Copy-Item -Path (Join-Path $RES '*') -Destination $pkg -Recurse -Force

if (-not (Test-Path -LiteralPath (Join-Path $W 'out'))) { New-Item -ItemType Directory -Force -Path (Join-Path $W 'out') | Out-Null }
$outJar = Join-Path $W ('out\aimcore-' + $modVer + '.jar')
if (Test-Path -LiteralPath $outJar) { Remove-Item -LiteralPath $outJar -Force }
Push-Location $pkg
& $JAR --create --file $outJar . | Out-Null
Pop-Location
Write-Host ("artifact: $outJar ($((Get-Item -LiteralPath $outJar).Length) B)")

if (-not $SkipDeploy) {
    $running = @(Get-Process -Name javaw -ErrorAction SilentlyContinue)
    if ($running.Count -gt 0) { Write-Host 'WARN: javaw running, jar may be locked' }
    Get-ChildItem -LiteralPath $MODS -Filter 'aimcore*' | ForEach-Object {
        try { Remove-Item -LiteralPath $_.FullName -Force -ErrorAction Stop; Write-Host "  removed $($_.Name)" }
        catch { Write-Host "  LOCKED $($_.Name)" }
    }
    $dst = Join-Path $MODS ("aimcore-$modVer.jar")
    Copy-Item -LiteralPath $outJar -Destination $dst -Force
    Write-Host "deployed: $dst"
    Get-ChildItem -LiteralPath $MODS -Filter 'aimcore*' | ForEach-Object { Write-Host "  $($_.Name)  $($_.Length) B" }
}
