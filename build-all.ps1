# Build all NeoForge 1.21.1 mods and package the 4-in-1 Arsenal Jar-in-Jar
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

# 1. Build sub-mods bundled into the 4-in-1 arsenal
$SubMods = @(
    @{ Name = 'firefly_sword';    BuiltJar = 'firefly_sword-3.1.4.jar';                         StagedJar = 'firefly_sword-3.1.4-mc1.21.1-neoforge.jar' },
    @{ Name = 'castorice_scythe'; BuiltJar = 'castorice_scythe-2.11.2-mc1.21.1-neoforge.jar';   StagedJar = 'castorice_scythe-2.11.2-mc1.21.1-neoforge.jar' },
    @{ Name = 'cyrene_bow';       BuiltJar = 'cyrene_bow-1.4.8-mc1.21.1-neoforge.jar';          StagedJar = 'cyrene_bow-1.4.8-mc1.21.1-neoforge.jar' }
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

# 2. Build 4-in-1 Modao Qianren & Star Rail Arsenal bundle
Invoke-ModBuild 'modao_qianren'

# 3. Build standalone Aris Armed Gear mod
Invoke-ModBuild 'aris_gear'

Write-Host "`n=== All builds finished! Outputs: ===" -ForegroundColor Green
Write-Host "  4-in-1 Arsenal: mods\neoforge-1.21.1\modao_qianren\build\libs\"
Write-Host "  Aris Gear:      mods\neoforge-1.21.1\aris_gear\build\libs\"
