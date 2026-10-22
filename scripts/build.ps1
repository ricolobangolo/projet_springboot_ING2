# Build complet : compilation, tests, packaging des cinq microservices.
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    Write-Host "Build du projet dans $root" -ForegroundColor Cyan
    mvn -B -ntp clean verify
    if ($LASTEXITCODE -ne 0) {
        throw "Le build a echoue (code $LASTEXITCODE)"
    }
    Write-Host "Build termine : jars dans */target/" -ForegroundColor Green
}
finally {
    Pop-Location
}
