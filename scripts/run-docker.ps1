# Demarre la plateforme complete avec Docker Compose.
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    docker version *> $null
    if ($LASTEXITCODE -ne 0) {
        throw "Docker n'est pas disponible. Installez Docker Desktop puis relancez ce script."
    }
    Write-Host "Construction et demarrage de la plateforme..." -ForegroundColor Cyan
    docker compose up --build
}
finally {
    Pop-Location
}
