# Arret cible des services locaux demarres par run-local.ps1.
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
$runtimeDirectory = Join-Path $root "target\local-runtime"
$registryPath = Join-Path $runtimeDirectory "services.json"

if (-not (Test-Path -LiteralPath $registryPath)) {
    Write-Host "Aucun registre de services locaux actif." -ForegroundColor Yellow
    exit 0
}

try {
    $entries = Get-Content -LiteralPath $registryPath -Raw | ConvertFrom-Json
} catch {
    Write-Warning "Registre de services illisible : $registryPath"
    exit 1
}

$failed = $false
foreach ($entry in $entries) {
    try {
        $process = Get-CimInstance Win32_Process `
            -Filter "ProcessId = $([int]$entry.Pid)" `
            -ErrorAction Stop
    } catch {
        Write-Warning "Impossible d'inspecter le PID $($entry.Pid) : $($_.Exception.Message)"
        $failed = $true
        continue
    }

    if (-not $process) {
        Write-Host "PID $($entry.Pid) deja termine ($($entry.Name))." -ForegroundColor Yellow
        continue
    }

    $commandLine = [string]$process.CommandLine
    if ($process.Name -notin @("java.exe", "javaw.exe") -or
        $commandLine.IndexOf([string]$entry.Jar, [StringComparison]::OrdinalIgnoreCase) -lt 0) {
        Write-Warning "PID $($entry.Pid) ne correspond pas au jar attendu : arret refuse."
        $failed = $true
        continue
    }

    try {
        Stop-Process -Id ([int]$entry.Pid) -Force -ErrorAction Stop
        Wait-Process -Id ([int]$entry.Pid) -Timeout 10 -ErrorAction SilentlyContinue
        if (Get-Process -Id ([int]$entry.Pid) -ErrorAction SilentlyContinue) {
            Write-Warning "Le processus $($entry.Name) (PID $($entry.Pid)) est encore actif."
            $failed = $true
        } else {
            Write-Host "Arrete $($entry.Name) (PID $($entry.Pid))." -ForegroundColor Yellow
        }
    } catch {
        if (-not (Get-Process -Id ([int]$entry.Pid) -ErrorAction SilentlyContinue)) {
            Write-Host "PID $($entry.Pid) deja termine ($($entry.Name))." -ForegroundColor Yellow
        } else {
            Write-Warning "Impossible d'arreter $($entry.Name) (PID $($entry.Pid)) : $($_.Exception.Message)"
            $failed = $true
        }
    }
}

if ($failed) {
    Write-Warning "Arret incomplet : le registre est conserve pour permettre une nouvelle tentative."
    exit 1
}
Remove-Item -LiteralPath $registryPath -Force -ErrorAction SilentlyContinue
foreach ($entry in $entries) {
    if ($entry.LauncherPath) {
        Remove-Item -LiteralPath ([string]$entry.LauncherPath) -Force -ErrorAction SilentlyContinue
    }
}

Write-Host "Services locaux arretes." -ForegroundColor Green
exit 0
