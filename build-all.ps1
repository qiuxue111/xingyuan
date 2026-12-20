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
    @{ Name = 'firefly_sword';    Jar = 'firefly_sword-3.1.4-mc1.21.1-neoforge.jar' },
    @{ Name = 'castorice_scythe'; Jar = 'castorice_scythe-2.11.2-mc1.21.1-neoforge.jar' },
    @{ Name = 'cyrene_bow';       Jar = 'cyrene_bow-1.4.7-mc1.21.1-neoforge.jar' }
)

New-Item -ItemType Directory -Path $BundledDir -Force | Out-Null
foreach ($m in $SubMods) {
    Invoke-ModBuild $m.Name
    $BuiltJar = Join-Path $NeoRoot "$($m.Name)\build\libs\$($m.Jar)"
    if (-not (Test-Path $BuiltJar)) {
        throw "Expected jar not found: $BuiltJar"
    }
    Copy-Item -LiteralPath $BuiltJar -Destination $BundledDir -Force
    Write-Host "Staged $($m.Jar) -> modao_qianren/bundled_mods/" -ForegroundColor Green
}

# 2. Build 4-in-1 Modao Qianren & Star Rail Arsenal bundle
Invoke-ModBuild 'modao_qianren'

# 3. Build standalone Aris Armed Gear mod
Invoke-ModBuild 'aris_gear'

Write-Host "`n=== All builds finished! Outputs: ===" -ForegroundColor Green
Write-Host "  4-in-1 Arsenal: mods\neoforge-1.21.1\modao_qianren\build\libs\"
Write-Host "  Aris Gear:      mods\neoforge-1.21.1\aris_gear\build\libs\"
