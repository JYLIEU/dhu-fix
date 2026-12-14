#Requires -Version 7.0
[CmdletBinding(DefaultParameterSetName = 'Experiments')]
param(
    [Parameter(ParameterSetName = 'Experiments')]
    [ValidateSet('01', '02', '03', '04', '05')]
    [string[]]$Experiment = @('01', '02', '03', '04', '05'),

    [Parameter(ParameterSetName = 'Initialize')]
    [switch]$InitializeOnly,

    [string]$MysqlExe = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe',

    [ValidateRange(1024, 65535)]
    [int]$Port = 3306,

    [Parameter(ParameterSetName = 'Experiments')]
    [string]$MvnExe
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
$database = 'dhu_fix_m4_test'
$env:M4_MYSQL_PORT = "$Port"
$repoRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..\..\..')).Path
$backend = Join-Path $repoRoot 'backend'

if ([string]::IsNullOrWhiteSpace($env:M4_MYSQL_USERNAME) -or
    [string]::IsNullOrEmpty($env:M4_MYSQL_PASSWORD)) {
    throw 'Set M4_MYSQL_USERNAME and M4_MYSQL_PASSWORD in this PowerShell session.'
}
$MysqlExe = (Get-Item -LiteralPath $MysqlExe).FullName

if (-not $InitializeOnly) {
    if (-not $MvnExe) {
        $wrapper = Join-Path $backend 'mvnw.cmd'
        if (Test-Path -LiteralPath $wrapper) {
            $MvnExe = $wrapper
        } else {
            $maven = Get-Command mvn -CommandType Application -ErrorAction SilentlyContinue
            if (-not $maven) {
                throw 'Pass -MvnExe with the full path to an existing mvn.cmd.'
            }
            $MvnExe = $maven.Source
        }
    }
    $MvnExe = (Get-Item -LiteralPath $MvnExe).FullName
}

function Invoke-M4Sql {
    param(
        [Parameter(Mandatory)][string]$Sql,
        [switch]$ServerScope,
        [switch]$Table
    )

    $info = [System.Diagnostics.ProcessStartInfo]::new($MysqlExe)
    $info.UseShellExecute = $false
    $info.RedirectStandardInput = $true
    $info.RedirectStandardOutput = $true
    $info.RedirectStandardError = $true
    $info.StandardInputEncoding = [System.Text.UTF8Encoding]::new($false)
    $info.StandardOutputEncoding = [System.Text.Encoding]::UTF8
    $info.StandardErrorEncoding = [System.Text.Encoding]::UTF8
    $info.Environment['MYSQL_PWD'] = $env:M4_MYSQL_PASSWORD
    # MySQL 8.0 still reads its login-path file with --no-defaults.
    $info.Environment['MYSQL_TEST_LOGIN_FILE'] = Join-Path ([System.IO.Path]::GetTempPath()) ([Guid]::NewGuid().ToString())

    $options = @('--no-defaults', '--protocol=TCP', '--host=127.0.0.1', "--port=$Port",
        '--user', $env:M4_MYSQL_USERNAME, '--default-character-set=utf8mb4',
        '--connect-timeout=5', '--get-server-public-key', '--batch')
    if (-not $ServerScope) {
        $options += @("--database=$database", '--one-database')
    }
    if ($Table) {
        $options += '--table'
    } else {
        $options += '--skip-column-names'
    }
    foreach ($option in $options) {
        $info.ArgumentList.Add($option)
    }

    $process = [System.Diagnostics.Process]::Start($info)
    try {
        $output = $process.StandardOutput.ReadToEndAsync()
        $errorOutput = $process.StandardError.ReadToEndAsync()
        try {
            $inputBytes = [System.Text.Encoding]::UTF8.GetBytes($Sql)
            $process.StandardInput.BaseStream.Write($inputBytes, 0, $inputBytes.Length)
        } catch [System.IO.IOException] {
            # The server may reject the connection before mysql finishes reading stdin.
        } finally {
            $process.StandardInput.Close()
        }
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) {
            throw "mysql.exe failed (exit $($process.ExitCode)): $($errorOutput.GetAwaiter().GetResult())"
        }
        return $output.GetAwaiter().GetResult()
    } finally {
        $process.Dispose()
    }
}

$testSelectors = @{
    '01' = 'SlaIdempotencyIT#exp01*'
    '02' = 'SlaIdempotencyIT#exp02*'
    '03' = 'AuditTransactionIT,OperationLogAspectIsolationTest,SensitiveDataMaskerTest'
    '04' = 'AnalyticsMapperIT'
    '05' = 'NotificationCompensationIT'
}

# The experiments reset shared fixture tables and must run serially.
$mutex = [System.Threading.Mutex]::new($false, 'Local\DHU-Fix.M4.MySQL8')
$locked = $false
try {
    try {
        $locked = $mutex.WaitOne(0)
    } catch [System.Threading.AbandonedMutexException] {
        $locked = $true
    }
    if (-not $locked) {
        throw 'Another M4 MySQL experiment is using the test schema.'
    }

    $version = (Invoke-M4Sql -Sql 'SELECT VERSION();' -ServerScope).Trim()
    if ($version -notmatch '^8\.' -or $version -match 'MariaDB') {
        throw "Expected MySQL 8 at 127.0.0.1:$Port. Found $version."
    }
    Write-Host "Initializing MySQL $version at 127.0.0.1:$Port/$database"
    $init = Get-Content -LiteralPath (Join-Path $PSScriptRoot '00_init_m4_mysql8_env.sql') -Raw -Encoding UTF8
    Invoke-M4Sql -Sql $init -ServerScope | Out-Null
    $migration = Get-Content -LiteralPath (Join-Path $repoRoot 'sql\migrations\04_quality.sql') -Raw -Encoding UTF8
    Invoke-M4Sql -Sql ("SET time_zone = '+00:00';" + [Environment]::NewLine + $migration) | Out-Null
    if ($InitializeOnly) {
        return
    }

    $runId = '{0}-{1}' -f [DateTime]::UtcNow.ToString('yyyyMMddTHHmmssZ'), [Guid]::NewGuid().ToString('N').Substring(0, 8)
    $evidence = Join-Path $repoRoot "docs/experiments/M4/logs/mysql8/$runId"
    [System.IO.Directory]::CreateDirectory($evidence) | Out-Null
    Write-Host "MySQL $version / $database. Evidence: $evidence"

    Push-Location $backend
    try {
        foreach ($id in $Experiment) {
            Write-Host "Running EXP-M4-$id"
            $log = Join-Path $evidence "exp-m4-$id.log"
            "EXP-M4-$id | MySQL $version | $database | M4 standalone tests" | Set-Content -LiteralPath $log
            if ($id -eq '04') {
                $seed = Get-Content -LiteralPath (Join-Path $PSScriptRoot '01_seed_m4_golden_data.sql') -Raw -Encoding UTF8
                $verify = Get-Content -LiteralPath (Join-Path $PSScriptRoot '02_verify_m4_mysql8_queries.sql') -Raw -Encoding UTF8
                $snapshot = Invoke-M4Sql -Sql (@($seed, $verify, 'ROLLBACK;') -join [Environment]::NewLine) -Table
                $snapshot | Set-Content -LiteralPath (Join-Path $evidence 'exp-m4-04-golden-check.txt') -Encoding UTF8
            }
            $mvnArgs = @('-o', '-Dm4.it.profile=mysql-m4', '-Djunit.jupiter.execution.parallel.enabled=false',
                "-Dtest=$($testSelectors[$id])", 'test')
            & $MvnExe @mvnArgs 2>&1 | Tee-Object -FilePath $log -Append
            if ($LASTEXITCODE -ne 0) {
                throw "EXP-M4-$id failed (Maven exit $LASTEXITCODE). See $log"
            }
        }
    } finally {
        Pop-Location
    }
} finally {
    if ($locked) {
        $mutex.ReleaseMutex()
    }
    $mutex.Dispose()
}
