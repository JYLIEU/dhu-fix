[CmdletBinding()]
param(
    [string]$HostAddress = "127.0.0.1",
    [int]$Port = 5173
)

. (Join-Path $PSScriptRoot "_common.ps1")
$root = Get-ProjectRoot
$frontend = Join-Path $root "frontend"

if (-not (Test-Path (Join-Path $frontend "package.json"))) {
    throw "Frontend package.json not found: $frontend"
}
if (-not (Test-Path (Join-Path $frontend "node_modules"))) {
    throw "frontend/node_modules is missing. Run 'npm ci' in frontend first."
}

Set-Location $frontend
Write-Host "Starting DHU-FIX frontend at http://${HostAddress}:$Port ..."
& npm run dev -- --config vite.m1-local.config.ts --host $HostAddress --port $Port
exit $LASTEXITCODE
