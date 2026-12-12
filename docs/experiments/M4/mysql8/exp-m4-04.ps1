#Requires -Version 7.0
[CmdletBinding()]
param(
    [string]$MvnExe,
    [string]$MysqlExe
)

& (Join-Path $PSScriptRoot 'run_mysql8_experiments.ps1') -Experiment '04' @PSBoundParameters
