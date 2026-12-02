param(
    [Parameter(Mandatory)]
    [string]$ForgeServerDirectory,
    [string]$JavaExecutable = 'java'
)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$base = (Resolve-Path -LiteralPath $ForgeServerDirectory).Path
$java = (Get-Command -Name $JavaExecutable -CommandType Application -ErrorAction Stop).Source
$target = Join-Path $project 'build\qa\dedicated'
if (Test-Path -LiteralPath $target) { throw "QA profile already exists: $target" }
New-Item -ItemType Directory -Path (Join-Path $target 'mods') -Force | Out-Null
Copy-Item -LiteralPath (Join-Path $base 'libraries') -Destination $target -Recurse
Copy-Item -LiteralPath (Join-Path $base 'eula.txt') -Destination $target
Copy-Item -LiteralPath (Join-Path $project 'build\libs\clear_water_glass-1.0.0+forge-1.20.1.jar') -Destination (Join-Path $target 'mods')
@('online-mode=false', 'server-ip=127.0.0.1', 'server-port=0', 'level-type=minecraft:flat', 'view-distance=3', 'simulation-distance=3') |
    Set-Content -Encoding ascii -LiteralPath (Join-Path $target 'server.properties')

$start = [Diagnostics.ProcessStartInfo]::new($java)
$start.WorkingDirectory = $target
$start.CreateNoWindow = $true
$start.UseShellExecute = $false
$start.RedirectStandardInput = $true
$start.RedirectStandardOutput = $true
$start.RedirectStandardError = $true
foreach ($arg in @('-Xms512M', '-Xmx1536M', '-XX:ActiveProcessorCount=4', '@libraries/net/minecraftforge/forge/1.20.1-47.4.29/win_args.txt', 'nogui')) {
    $start.ArgumentList.Add($arg)
}
$server = [Diagnostics.Process]::Start($start)
$stderr = $server.StandardError.ReadToEndAsync()
$log = [IO.StreamWriter]::new((Join-Path $target 'console.log'))
$started = $false
try {
    $deadline = [DateTime]::UtcNow.AddSeconds(85)
    while ([DateTime]::UtcNow -lt $deadline) {
        $read = $server.StandardOutput.ReadLineAsync()
        if (!$read.Wait(40000)) { throw 'Forge emitted no output within 40 seconds.' }
        $line = $read.GetAwaiter().GetResult()
        if ($null -eq $line) { break }
        $log.WriteLine($line)
        if (!$started -and $line -match 'Done \(') {
            $started = $true
            $server.StandardInput.WriteLine('stop')
            $line
        }
    }
    if (!$started -or !$server.WaitForExit(15000) -or $server.ExitCode -ne 0) { throw 'Dedicated server did not start and exit cleanly.' }
} finally {
    $log.Dispose()
    if (!$server.HasExited) { $server.StandardInput.WriteLine('stop') }
    if ($stderr.IsCompletedSuccessfully) { $stderr.Result | Set-Content -LiteralPath (Join-Path $target 'stderr.log') }
}
