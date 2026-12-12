[CmdletBinding()]
param(
    [string]$EnvFile = "",
    [switch]$SkipEnvFile
)

. (Join-Path $PSScriptRoot "_common.ps1")
$root = Get-ProjectRoot
$backend = Join-Path $root "backend"

if (-not (Test-Path (Join-Path $backend "pom.xml"))) {
    throw "Backend pom.xml not found: $backend"
}

if (-not $SkipEnvFile) {
    if (-not $EnvFile) { $EnvFile = Join-Path $root ".env.local" }
    if (Test-Path -LiteralPath $EnvFile) {
        Import-ProjectEnvFile -Path $EnvFile
    } else {
        Write-Warning "No .env.local found at project root. Existing process/user environment variables will be used."
    }
}

if (-not $env:JAVA_HOME) {
    Write-Warning "JAVA_HOME is not set. The Maven launcher will use Java from PATH."
} elseif (-not (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    throw "JAVA_HOME does not contain bin\java.exe: $env:JAVA_HOME"
} else {
    $env:Path = "$(Join-Path $env:JAVA_HOME 'bin');$env:Path"
}

if (-not $env:DB_USERNAME -or -not $env:DB_PASSWORD) {
    throw "DB_USERNAME and DB_PASSWORD must be supplied through .env.local or the process environment. Values are not displayed."
}
if (-not $env:JWT_SECRET -or $env:JWT_SECRET.Length -lt 32) {
    throw "JWT_SECRET must be set to a randomly generated secret of at least 32 characters."
}

$mvn = if ($env:MVN_CMD) { $env:MVN_CMD } else { "mvn" }
if ($mvn -ne "mvn" -and -not (Test-Path -LiteralPath $mvn -PathType Leaf)) {
    throw "MVN_CMD does not point to an existing Maven executable: $mvn"
}

Set-Location $backend
Write-Host "Starting DHU-FIX backend with Spring profile 'local'..."
& $mvn "-Dspring-boot.run.profiles=local" "spring-boot:run"
exit $LASTEXITCODE
