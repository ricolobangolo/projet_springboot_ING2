# Execute aussi les tests marques "docker" (Testcontainers : ZooKeeper).
# Necessite Docker Desktop.
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    mvn -B -ntp test "-Dexcluded.groups=integration-desactivee"
    if ($LASTEXITCODE -ne 0) {
        throw "Les tests Docker ont echoue (code $LASTEXITCODE)"
    }
}
finally {
    Pop-Location
}
