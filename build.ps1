# ================================================================
# Map AimCore build script
#   powershell -ExecutionPolicy Bypass -File build.ps1 [-Version 1.6.1] [-SkipDeploy]
# ================================================================
param(
    [string]$Version = "",
    [switch]$SkipDeploy
)

$ErrorActionPreference = 'Stop'

$JDK    = 'C:\Program Files\BellSoft\LibericaJDK-21\bin'
$W      = 'D:\1sd_dt\mapsaimcore'
# merged jar path is 270 chars (> MAX_PATH) -> reached through a junction
$MERGED = 'D:\1sd_dt\mapsaimcore\.mcdeps\merged-1.21.11\minecraft-merged-2ae02fda0f-1.21.11-net.fabricmc.yarn.1_21_11.1.21.11+build.4-v2.jar'
$ASM    = "$W\libs\asm-9.7.1.jar;$W\libs\asm-tree-9.7.1.jar;$W\libs\asm-commons-9.7.1.jar"
$MODS   = 'D:\1sd_dt\mc\-shot 2.6.8\.minecraft\versions\azusa-v2.1.1-1.21.11-via-test\mods'
$RES    = "$W\src\main\resources"

if (-not (Test-Path $MERGED)) { throw "merged jar missing: $MERGED" }

if ($Version -ne "") {
    $fmjPath = Join-Path $RES 'fabric.mod.json'
    $fmj = Get-Content $fmjPath -Raw | ConvertFrom-Json
    $fmj.version = "$Version+1.21.11"
    $json = $fmj | ConvertTo-Json -Depth 8
    [System.IO.File]::WriteAllText($fmjPath, $json, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "version -> $($fmj.version)"
}

$curVer = (Get-Content (Join-Path $RES 'fabric.mod.json') -Raw | ConvertFrom-Json).version
$jarVer = $curVer -replace '\+1\.21\.11$', ''
Write-Host "building $curVer"

$libs = @($MERGED)
$libs += (Get-ChildItem "$W\libs" -Filter *.jar |
          Where-Object { $_.Name -notlike 'fabric-api-0*' -and $_.Name -notlike 'yarn-*' -and $_.Name -notlike 'intermediary-*' } |
          ForEach-Object { $_.FullName })
$libs += (Get-ChildItem "$W\libs\fabric-api-split" -Filter *.jar | ForEach-Object { $_.FullName })
$libs += "$W\stub-classes"
$cp = $libs -join ';'

if (Test-Path "$W\classes") { Remove-Item "$W\classes" -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$W\classes" | Out-Null

$srcs = Get-ChildItem "$W\src\main\java" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$out = & "$JDK\javac.exe" -encoding UTF-8 -proc:none -cp $cp -d "$W\classes" $srcs 2>&1 | Out-String
if ($LASTEXITCODE -ne 0) {
    Write-Host (($out -split "\r?\n" | Select-Object -First 40) -join [Environment]::NewLine)
    throw "javac failed"
}
Write-Host "javac OK"

& "$JDK\java.exe" -cp "$ASM;$W\libs\gson-2.10.1.jar;$W\tools" Remap2 "$W\mappings.json" "$W\classes" "$W\remapped\classes.jar" $MERGED 2>&1 | Select-Object -First 5

$pkg = "$W\pkgbuild"
if (Test-Path $pkg) { Remove-Item $pkg -Recurse -Force }
New-Item -ItemType Directory -Force -Path $pkg | Out-Null
Copy-Item "$W\remapped\classes.jar" "$pkg\_c.zip" -Force
Expand-Archive -LiteralPath "$pkg\_c.zip" -DestinationPath $pkg -Force
Remove-Item "$pkg\_c.zip" -Force
Copy-Item "$RES\*" $pkg -Recurse -Force

$mf = Join-Path $pkg 'META-INF'
New-Item -ItemType Directory -Force -Path $mf | Out-Null
@('Manifest-Version: 1.0','Created-By: aimcore') | Set-Content (Join-Path $mf 'MANIFEST.MF') -Encoding ASCII

if (-not (Test-Path "$W\out")) { New-Item -ItemType Directory -Force -Path "$W\out" | Out-Null }
$outJar = "$W\out\aimcore-$jarVer.jar"
Push-Location $pkg
& "$JDK\jar.exe" --create --file $outJar --manifest "$mf\MANIFEST.MF" . 2>&1 | Out-Null
Pop-Location

Write-Host "artifact: $outJar ($((Get-Item $outJar).Length) B)"

if (-not $SkipDeploy) {
    $j = @(Get-Process -Name java,javaw -ErrorAction SilentlyContinue)
    if ($j.Count -gt 0) { Write-Host "WARN: java running, jar may be locked" }
    Get-ChildItem $MODS -Filter 'aimcore*' | ForEach-Object {
        try { Remove-Item $_.FullName -Force -ErrorAction Stop; Write-Host "  removed $($_.Name)" }
        catch { Write-Host "  LOCKED $($_.Name)" }
    }
    $dst = Join-Path $MODS "aimcore-$curVer.jar"
    Copy-Item $outJar $dst -Force
    Write-Host "deployed: $dst"
    Get-ChildItem $MODS -Filter 'aimcore*' | ForEach-Object { Write-Host "  $($_.Name)  $($_.Length) B" }
}
