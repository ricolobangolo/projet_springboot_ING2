# Demarrage local sans Docker : un processus Java par microservice.
# Usage : .\scripts\run-local.ps1            (compile puis demarre)
#         .\scripts\run-local.ps1 -SkipBuild (jars deja construits)
param(
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root

if (-not $SkipBuild) {
    Write-Host "Compilation des jars..." -ForegroundColor Cyan
    mvn -B -ntp -DskipTests package
    if ($LASTEXITCODE -ne 0) {
        throw "La compilation a echoue (code $LASTEXITCODE)"
    }
}

# Un fichier .ps1 par service est genere dans le dossier temporaire puis lance
# avec -File. Ce passage par fichier evite les problemes d'echappement des
# guillemets du JSON (SPRING_APPLICATION_JSON) dans Start-Process -Command,
# qui cassaient le chemin du jar partage (java: Unable to access jarfile C:\all).
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"

function Start-ServiceProcess {
    param(
        [string]$Title,
        [string]$Jar,
        [hashtable]$Environment = @{},
        [string]$SpringJson = ""
    )
    $scriptLines = @("Set-Location '$root'")
    foreach ($key in $Environment.Keys) {
        $value = $Environment[$key]
        $scriptLines += "`$env:$key='$value'"
    }
    if ($SpringJson -ne "") {
        $scriptLines += "`$env:SPRING_APPLICATION_JSON='$SpringJson'"
    }
    $scriptLines += "Write-Host '$Title' -ForegroundColor Green"
    $scriptLines += "java -jar '$Jar'"

    $scriptPath = Join-Path $env:TEMP "dining-local-$stamp-$($Environment['PHILOSOPHER_ID']).ps1"
    if (Test-Path $scriptPath) { $scriptPath = Join-Path $env:TEMP "dining-local-$stamp-$([IO.Path]::GetFileNameWithoutExtension($Jar))-$([guid]::NewGuid().ToString('N').Substring(0,6)).ps1" }
    [IO.File]::WriteAllText($scriptPath, ($scriptLines -join "`r`n") + "`r`n", (New-Object System.Text.UTF8Encoding($false)))

    Start-Process powershell -ArgumentList "-NoExit", "-ExecutionPolicy", "Bypass", "-File", "`"$scriptPath`"" -WindowStyle Normal
    Start-Sleep -Seconds 3
}

$monitorJar = Join-Path $root "monitor-service\target\monitor-service-1.0.0.jar"
$supervisorJar = Join-Path $root "supervisor-service\target\supervisor-service-1.0.0.jar"
$coordinationJar = Join-Path $root "coordination-service\target\coordination-service-1.0.0.jar"
$graphJar = Join-Path $root "graph-service\target\graph-service-1.0.0.jar"
$philosopherJar = Join-Path $root "philosopher-service\target\philosopher-service-1.0.0.jar"

Start-ServiceProcess -Title "monitor-service (http://localhost:8081)" `
    -Jar $monitorJar

Start-ServiceProcess -Title "supervisor-service (http://localhost:8082)" `
    -Jar $supervisorJar

Start-ServiceProcess -Title "coordination-service, backend local (http://localhost:8083)" `
    -Jar $coordinationJar `
    -Environment @{ COORDINATION_BACKEND = "local" }

Start-ServiceProcess -Title "graph-service, transport en processus (http://localhost:8084)" `
    -Jar $graphJar `
    -Environment @{ GRAPH_TRANSPORT = "in-process"; GRAPH_ROLE = "BOTH" }

$ports = [ordered]@{
    P1 = 8091
    P2 = 8092
    P3 = 8093
    P4 = 8094
    P5 = 8095
}

foreach ($id in $ports.Keys) {
    $peers = @{}
    foreach ($other in $ports.Keys) {
        if ($other -ne $id) {
            $peers[$other] = "http://localhost:$($ports[$other])"
        }
    }
    $springJson = @{ app = @{ philosopher = @{ peers = $peers } } } |
        ConvertTo-Json -Depth 8 -Compress

    Start-ServiceProcess -Title "philosophe $id, mode TOKEN (http://localhost:$($ports[$id]))" `
        -Jar $philosopherJar `
        -Environment @{
            PHILOSOPHER_ID = $id
            PHILOSOPHER_MODE = "TOKEN"
            FORK_COUNT = "5"
            SERVER_PORT = "$($ports[$id])"
            MONITOR_URL = "http://localhost:8081"
            SUPERVISOR_URL = "http://localhost:8082"
            COORDINATION_URL = "http://localhost:8083"
        } `
        -SpringJson $springJson
}

Write-Host ""
Write-Host "Services demarres dans des fenetres separees :" -ForegroundColor Green
Write-Host "  Moniteur       http://localhost:8081"
Write-Host "  Superviseur    http://localhost:8082"
Write-Host "  Coordination   http://localhost:8083"
Write-Host "  Graphe         http://localhost:8084"
Write-Host "  Philosophes    http://localhost:8091 .. 8095"
Write-Host ""
Write-Host "Demo : .\scripts\demo.ps1 -Philosopher http://localhost:8091"
Write-Host "Fermez les fenetres pour arreter les services."
