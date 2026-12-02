param(
    [Parameter(Mandatory)]
    [ValidateSet('baseline', 'enabled', 'disabled', 'opacity80', 'embeddium', 'oculus', 'shader')]
    [string]$Profile,
    [Parameter(Mandatory)]
    [string]$FixtureClient,
    [string]$JavaExecutable = 'java',
    [string]$EmbeddiumJar,
    [string]$OculusJar,
    [string]$ShaderPackFile,
    [ValidatePattern('^[a-zA-Z0-9-]*$')]
    [string]$Tag = '',
    [switch]$Quick,
    [switch]$Edges,
    [switch]$Smoke,
    [switch]$Controls
)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$fixture = (Resolve-Path -LiteralPath $FixtureClient).Path
$java = (Get-Command -Name $JavaExecutable -CommandType Application -ErrorAction Stop).Source
$runtime = Join-Path $project ('build\qa\' + $Profile + $Tag)
if (Test-Path -LiteralPath $runtime) { throw "QA profile already exists: $runtime" }
if ($Profile -in 'embeddium', 'oculus', 'shader') {
    if (!$EmbeddiumJar -or !(Test-Path -LiteralPath $EmbeddiumJar -PathType Leaf)) { throw 'Provide -EmbeddiumJar for this profile.' }
}
if ($Profile -in 'oculus', 'shader') {
    if (!$OculusJar -or !(Test-Path -LiteralPath $OculusJar -PathType Leaf)) { throw 'Provide -OculusJar for this profile.' }
}
if ($Profile -eq 'shader' -and (!$ShaderPackFile -or !(Test-Path -LiteralPath $ShaderPackFile -PathType Leaf))) {
    throw 'Provide -ShaderPackFile for the shader profile.'
}

New-Item -ItemType Directory -Force -Path (Join-Path $runtime 'mods'), (Join-Path $runtime 'config'),
    (Join-Path $runtime 'natives'), (Join-Path $runtime 'saves'), (Join-Path $runtime 'quickPlay') | Out-Null
Copy-Item -LiteralPath (Join-Path $fixture 'saves\CWG QA') -Destination (Join-Path $runtime 'saves') -Recurse
Copy-Item -LiteralPath (Join-Path $fixture 'launcher.args') -Destination $runtime
Copy-Item -LiteralPath (Join-Path $project 'build\libs\clear_water_glass_qa-1.0.0+forge-1.20.1.jar') -Destination (Join-Path $runtime 'mods')

if ($Profile -ne 'baseline') {
    Copy-Item -LiteralPath (Join-Path $project 'build\libs\clear_water_glass-1.0.0+forge-1.20.1.jar') -Destination (Join-Path $runtime 'mods')
    $enabled = if ($Profile -eq 'disabled') { 'false' } else { 'true' }
    $opacity = if ($Profile -eq 'opacity80') { '0.8' } else { '0.4' }
    @("enabled = $enabled", "waterOpacity = $opacity") | Set-Content -Encoding ascii -LiteralPath (Join-Path $runtime 'config\clear_water_glass-client.toml')
}

if ($Profile -in 'embeddium', 'oculus', 'shader') {
    Copy-Item -LiteralPath $EmbeddiumJar -Destination (Join-Path $runtime 'mods')
    if ($Profile -in 'oculus', 'shader') {
        Copy-Item -LiteralPath $OculusJar -Destination (Join-Path $runtime 'mods')
        $oculusConfig = Join-Path $runtime 'config\oculus.properties'
        if ($Profile -eq 'shader') {
            $shaderpacks = Join-Path $runtime 'shaderpacks'
            New-Item -ItemType Directory -Path $shaderpacks | Out-Null
            $shaderName = (Get-Item -LiteralPath $ShaderPackFile).Name
            Copy-Item -LiteralPath $ShaderPackFile -Destination $shaderpacks
            @('enableShaders=true', "shaderPack=$shaderName") | Set-Content -Encoding ascii -LiteralPath $oculusConfig
        } else {
            'enableShaders=false' | Set-Content -Encoding ascii -LiteralPath $oculusConfig
        }
    }
}

@('version:3465','lang:en_us','onboardAccessibility:false','pauseOnLostFocus:false','fullscreen:false',
    'overrideWidth:1024','overrideHeight:576','bobView:false','fov:0.0','guiScale:2','renderDistance:8','simulationDistance:5',
    'enableVsync:false','maxFps:260','tutorialStep:none','graphicsMode:1','gamma:0.5','resourcePacks:[]','incompatibleResourcePacks:[]') |
    Set-Content -LiteralPath (Join-Path $runtime 'options.txt') -Encoding ascii
$launcher = Get-Content -LiteralPath (Join-Path $runtime 'launcher.args')
foreach ($entry in @(@('--width','1024'), @('--height','576'))) {
    $index = [Array]::IndexOf($launcher, '"' + $entry[0] + '"')
    if ($index -lt 0) { throw "Missing launcher argument: $($entry[0])" }
    $launcher[$index+1] = '"' + $entry[1] + '"'
}
$launcher | Set-Content -LiteralPath (Join-Path $runtime 'launcher.args') -Encoding ascii

$jvmArgs = @('-XX:ActiveProcessorCount=4','-Dcwg.qa.capture=true')
if ($Quick) { $jvmArgs += '-Dcwg.qa.quick=true' }
if ($Edges) { $jvmArgs += '-Dcwg.qa.edges=true' }
if ($Smoke) { $jvmArgs += '-Dcwg.qa.smoke=true' }
if ($Controls) { $jvmArgs += '-Dcwg.qa.controls=true' }
Push-Location -LiteralPath $runtime
try {
    & $java @jvmArgs '@launcher.args' --quickPlayPath 'quickPlay/log.json' --quickPlaySingleplayer 'CWG QA' *> 'console.log'
    if ($LASTEXITCODE -ne 0) { throw "Forge exited with $LASTEXITCODE. See $runtime\console.log" }
    if (!(Test-Path -LiteralPath 'measurements.csv')) { throw "QA did not complete. See $runtime\console.log" }
    Get-Content -LiteralPath 'measurements.csv' | Select-Object -First 2
} finally { Pop-Location }
