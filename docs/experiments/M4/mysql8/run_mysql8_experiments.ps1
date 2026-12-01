param(
    [string]$DbHost = $(if ($env:DB_HOST) { $env:DB_HOST } else { "127.0.0.1" }),
    [int]$DbPort = $(if ($env:DB_PORT) { [int]$env:DB_PORT } else { 3306 }),
    [string]$DbName = $(if ($env:DB_NAME) { $env:DB_NAME } else { "dhu_fix_m4_exp" }),
    [string]$DbUser = $(if ($env:DB_USERNAME) { $env:DB_USERNAME } else { "root" }),
    [string]$DbPassword = $(if ($env:DB_PASSWORD) { $env:DB_PASSWORD } else { "" }),
    [string]$MysqlExe = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe",
    [string]$MvnExe = "D:\Program Files\IntelliJ IDEA\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn.cmd",
    [switch]$SkipMavenTests
)

$ErrorActionPreference = "Stop"
if (Test-Path Variable:PSNativeCommandUseErrorActionPreference) {
    $PSNativeCommandUseErrorActionPreference = $false
}
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..\..\..")).Path
$InitSql = Join-Path $PSScriptRoot "00_init_m4_mysql8_env.sql"
$QualitySql = Join-Path $RepoRoot "sql\migrations\04_quality.sql"
$SeedSql = Join-Path $PSScriptRoot "01_seed_m4_golden_data.sql"
$VerifySql = Join-Path $PSScriptRoot "02_verify_m4_mysql8_queries.sql"
$SnapshotOut = Join-Path $RepoRoot "docs\experiments\M4\sql-snapshots\exp-m4-04-golden-check.txt"

if (-not (Test-Path $MysqlExe)) {
    throw "未找到 mysql.exe: $MysqlExe"
}

$mysqlBaseArgs = @("-h", $DbHost, "-P", "$DbPort", "-u", $DbUser, "--default-character-set=utf8mb4")
if ($DbPassword -ne "") {
    $env:MYSQL_PWD = $DbPassword
} else {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
}

function Invoke-MySqlScript([string]$FilePath, [string]$DatabaseName = "", [string]$CaptureOutFile = "", [switch]$TableOutput) {
    $args = @() + $mysqlBaseArgs
    if ($TableOutput) {
        $args += "--table"
    }
    if ($DatabaseName -ne "") {
        $args += $DatabaseName
    }
    $errTmp = [System.IO.Path]::GetTempFileName()
    try {
        if ($CaptureOutFile -ne "") {
            $proc = Start-Process -FilePath $MysqlExe -ArgumentList $args `
                -RedirectStandardInput $FilePath `
                -RedirectStandardOutput $CaptureOutFile `
                -RedirectStandardError $errTmp `
                -Wait -PassThru -NoNewWindow
        } else {
            $outTmp = [System.IO.Path]::GetTempFileName()
            try {
                $proc = Start-Process -FilePath $MysqlExe -ArgumentList $args `
                    -RedirectStandardInput $FilePath `
                    -RedirectStandardOutput $outTmp `
                    -RedirectStandardError $errTmp `
                    -Wait -PassThru -NoNewWindow
            } finally {
                Remove-Item $outTmp -ErrorAction SilentlyContinue
            }
        }
        $errText = Get-Content $errTmp -Raw -Encoding UTF8 -ErrorAction SilentlyContinue
        if ($proc.ExitCode -ne 0) {
            throw "执行 SQL 失败: $FilePath (exit=$($proc.ExitCode))`n$errText"
        }
    } finally {
        Remove-Item $errTmp -ErrorAction SilentlyContinue
    }
}

Write-Host "[1/4] 初始化 MySQL 8 实验库及前置表 ($DbHost`:$DbPort/$DbName)..."
Invoke-MySqlScript -FilePath $InitSql

Write-Host "[2/4] 执行 M4 建表迁移脚本 sql/migrations/04_quality.sql..."
Invoke-MySqlScript -FilePath $QualitySql -DatabaseName $DbName

Write-Host "[3/4] 导入 EXP-M4-04 黄金实验测试数据..."
Invoke-MySqlScript -FilePath $SeedSql -DatabaseName $DbName

Write-Host "[4/4] 执行 MySQL 8 核对查询并输出快照到 $SnapshotOut..."
New-Item -ItemType Directory -Force -Path (Split-Path $SnapshotOut -Parent) | Out-Null
Invoke-MySqlScript -FilePath $VerifySql -CaptureOutFile $SnapshotOut -TableOutput
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Get-Content -Path $SnapshotOut -Encoding UTF8 | ForEach-Object { Write-Host $_ }

if (-not $SkipMavenTests) {
    if (-not (Test-Path $MvnExe)) {
        throw "未找到 mvn.cmd: $MvnExe"
    }
    Write-Host "[5/5] 在 MySQL 8 上运行 M4 全部集成测试..."
    $env:DB_HOST = $DbHost
    $env:DB_PORT = "$DbPort"
    $env:DB_NAME = $DbName
    $env:DB_USERNAME = $DbUser
    $env:DB_PASSWORD = $DbPassword
    Push-Location (Join-Path $RepoRoot "backend")
    try {
        & $MvnExe -o `
            "-Dm4.it.profile=mysql-m4" `
            "-Dtest=AcceptanceTransactionIT,SlaIdempotencyIT,NotificationCompensationIT,AuditTransactionIT,AnalyticsMapperIT" `
            test
        if ($LASTEXITCODE -ne 0) {
            throw "MySQL 8 集成测试失败 (exit=$LASTEXITCODE)"
        }
    } finally {
        Pop-Location
    }
}

Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
Write-Host "MySQL 8 实验环境准备与验证完成。"
