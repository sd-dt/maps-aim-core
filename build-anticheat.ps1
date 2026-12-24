# ================================================================
# Map AimCore - anticheat variant build (no dev options / no sv_* sliders)
#   powershell -ExecutionPolicy Bypass -File build-anticheat.ps1
# Output: out\aimcore-<ver>-anticheat.jar   (NOT deployed, mods untouched)
# Pipeline: make_anticheat.py -> javac -> Remap2 -> jar
# ================================================================
$ErrorActionPreference = 'Stop'

$JDK    = 'C:\Program Files\BellSoft\LibericaJDK-21\bin'
$W      = 'D:\1sd_dt\mapsaimcore'
$MERGED = 'D:\1sd_dt\mapsaimcore\.mcdeps\merged-1.21.11\minecraft-merged-2ae02fda0f-1.21.11-net.fabricmc.yarn.1_21_11.1.21.11+build.4-v2.jar'
$ASM    = "$W\libs\asm-9.7.1.jar;$W\libs\asm-tree-9.7.1.jar;$W\libs\asm-commons-9.7.1.jar"
$AC     = "$W\_ac_build"
$PY     = 'C:\Users\sd_dt\AppData\Local\Programs\Python\Python312\python.exe'

if (-not (Test-Path $MERGED)) { throw "merged jar missing: $MERGED" }

# 1) generate variant source (copy src/main, strip dev options)
& $PY "$W\tools\make_anticheat.py"
if ($LASTEXITCODE -ne 0) { throw "make_anticheat.py failed" }

$RES = "$AC\src\main\resources"
$curVer = (Get-Content (Join-Path $RES 'fabric.mod.json') -Raw | ConvertFrom-Json).version
$jarVer = $curVer -replace '\+1\.21\.11$', ''
Write-Host "building anticheat $curVer"

# 2) javac (same classpath as build.ps1)
$libs = @($MERGED)
$libs += (Get-ChildItem "$W\libs" -Filter *.jar |
          Where-Object { $_.Name -notlike 'fabric-api-0*' -and $_.Name -notlike 'yarn-*' -and $_.Name -notlike 'intermediary-*' } |
          ForEach-Object { $_.FullName })
$libs += (Get-ChildItem "$W\libs\fabric-api-split" -Filter *.jar | ForEach-Object { $_.FullName })
$libs += "$W\stub-classes"
$cp = $libs -join ';'

if (Test-Path "$AC\classes") { Remove-Item "$AC\classes" -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$AC\classes" | Out-Null

$srcs = Get-ChildItem "$AC\src\main\java" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$out = & "$JDK\javac.exe" -encoding UTF-8 -proc:none -cp $cp -d "$AC\classes" $srcs 2>&1 | Out-String
if ($LASTEXITCODE -ne 0) {
    Write-Host (($out -split "\r?\n" | Select-Object -First 40) -join [Environment]::NewLine)
    throw "javac failed"
}
Write-Host "javac OK"

# 3) Remap2: yarn -> intermediary
if (-not (Test-Path "$AC\remapped")) { New-Item -ItemType Directory -Force -Path "$AC\remapped" | Out-Null }
& "$JDK\java.exe" -cp "$ASM;$W\libs\gson-2.10.1.jar;$W\tools" Remap2 "$W\mappings.json" "$AC\classes" "$AC\remapped\classes.jar" $MERGED 2>&1 | Select-Object -First 5

# 4) package (same layout as build.ps1)
$pkg = "$AC\pkgbuild"
if (Test-Path $pkg) { Remove-Item $pkg -Recurse -Force }
New-Item -ItemType Directory -Force -Path $pkg | Out-Null
Copy-Item "$AC\remapped\classes.jar" "$pkg\_c.zip" -Force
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

Write-Host "artifact: $outJar ($((Get-Item $outJar).Length) B)  [NOT deployed]"
Write-Host ("sha256: " + (Get-FileHash $outJar -Algorithm SHA256).Hash)
