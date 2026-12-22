# Build all NeoForge 1.21.1 mods and package the 6-in-1 Xingyuan (星愿) Jar-in-Jar
# Requirements: JDK 21 on PATH or JAVA_HOME

$ErrorActionPreference = 'Stop'
$RepoRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$NeoRoot = Join-Path $RepoRoot 'mods\neoforge-1.21.1'
$BundledDir = Join-Path $NeoRoot 'modao_qianren\bundled_mods'

function Invoke-ModBuild($ModName) {
    $Dir = Join-Path $NeoRoot $ModName
    Write-Host "`n=== Building $ModName ===" -ForegroundColor Cyan
    Push-Location $Dir
    try {
        & .\gradlew.bat build --no-daemon
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle build failed for $ModName (exit code $LASTEXITCODE)"
        }
    } finally {
        Pop-Location
    }
}

# 1. Build all 5 sub-mods bundled into the 6-in-1 Xingyuan (星愿) jar-in-jar
$SubMods = @(
    @{ Name = 'firefly_sword';    BuiltJar = 'firefly_sword-3.1.9.jar';                        StagedJar = 'firefly_sword-3.1.9-mc1.21.1-neoforge.jar' },
    @{ Name = 'castorice_scythe'; BuiltJar = 'castorice_scythe-2.11.7-mc1.21.1-neoforge.jar';  StagedJar = 'castorice_scythe-2.11.7-mc1.21.1-neoforge.jar' },
    @{ Name = 'cyrene_bow';       BuiltJar = 'cyrene_bow-1.4.18-mc1.21.1-neoforge.jar';        StagedJar = 'cyrene_bow-1.4.18-mc1.21.1-neoforge.jar' },
    @{ Name = 'aris_gear';        BuiltJar = 'aris_gear-1.5.22-mc1.21.1-neoforge.jar';         StagedJar = 'aris_gear-1.5.22-mc1.21.1-neoforge.jar' },
    @{ Name = 'miku_twinblades';  BuiltJar = 'miku_twinblades-1.0.2-mc1.21.1-neoforge.jar';    StagedJar = 'miku_twinblades-1.0.2-mc1.21.1-neoforge.jar' }
)

New-Item -ItemType Directory -Path $BundledDir -Force | Out-Null
foreach ($m in $SubMods) {
    Invoke-ModBuild $m.Name
    $BuiltJar = Join-Path $NeoRoot "$($m.Name)\build\libs\$($m.BuiltJar)"
    if (-not (Test-Path $BuiltJar)) {
        throw "Expected jar not found: $BuiltJar"
    }
    Copy-Item -LiteralPath $BuiltJar -Destination (Join-Path $BundledDir $m.StagedJar) -Force
    Write-Host "Staged $($m.StagedJar) -> modao_qianren/bundled_mods/" -ForegroundColor Green
}

# 2. Build 6-in-1 Xingyuan (星愿) bundle
Invoke-ModBuild 'modao_qianren'

Write-Host "`n=== All builds finished! Output: ===" -ForegroundColor Green
Write-Host "  6-in-1 Xingyuan (星愿): mods\neoforge-1.21.1\modao_qianren\build\libs\arsenal_firefly_castorice_modao-1.4.66-mc1.21.1-neoforge.jar"
