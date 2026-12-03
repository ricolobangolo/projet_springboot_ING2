# Demo HTTP : interroge les services deja demarres (docker compose ou jars locaux).
# Usage : .\scripts\demo.ps1 [-Monitor http://localhost:8081] [-Graph http://localhost:8084]
param(
    [string]$Monitor = "http://localhost:8081",
    [string]$Supervisor = "http://localhost:8082",
    [string]$Coordination = "http://localhost:8083",
    [string]$Graph = "http://localhost:8084",
    [string]$Philosopher = ""
)

$ErrorActionPreference = "Stop"

function Write-Section($title) {
    Write-Host ""
    Write-Host "=== $title ===" -ForegroundColor Cyan
}

function Get-Json($url) {
    return Invoke-RestMethod -Method Get -Uri $url -TimeoutSec 20
}

if ([string]::IsNullOrWhiteSpace($Philosopher)) {
    foreach ($candidate in @("http://localhost:8091", "http://localhost:8090")) {
        try {
            Invoke-RestMethod -Method Get -Uri "$candidate/api/philosopher/state" -TimeoutSec 2 |
                Out-Null
            $Philosopher = $candidate
            break
        } catch {
            # Essaie le port Compose apres le port local.
        }
    }
    if ([string]::IsNullOrWhiteSpace($Philosopher)) {
        throw "Aucun philosophe joignable sur les ports locaux 8091 ou 8090. Demarrez le projet ou passez -Philosopher."
    }
    Write-Host "Philosophe detecte : $Philosopher" -ForegroundColor Green
}

Write-Section "Moniteur : etat des philosophes"
Get-Json "$Monitor/api/dashboard" | ConvertTo-Json -Depth 8

Write-Section "Superviseur : statistiques et violations"
Get-Json "$Supervisor/api/supervisor/stats" | ConvertTo-Json -Depth 8

Write-Section "Coordination : backend et verrous"
Get-Json "$Coordination/api/coordination/info" | ConvertTo-Json -Depth 8

Write-Section "Philosophe P1"
Get-Json "$Philosopher/api/philosopher/state" | ConvertTo-Json -Depth 8

Write-Section "Generation d'un graphe de 300 noeuds"
$graphPayload = Invoke-RestMethod -Method Post -Uri "$Graph/api/master/graph" `
    -ContentType "application/json" `
    -Body '{"nodes":300,"averageDegree":4,"seed":42}'
Write-Host ("Noeuds : {0} / arcs : {1}" -f $graphPayload.nodes.Count, $graphPayload.edges.Count)

Write-Section "Calcul distribue du degre (3 partitions)"
$degreeBody = @{ graph = $graphPayload; partitions = 3 } | ConvertTo-Json -Depth 20 -Compress
$degrees = Invoke-RestMethod -Method Post -Uri "$Graph/api/master/degree" `
    -ContentType "application/json" -Body $degreeBody
Write-Host ("Noeuds calcules : {0} / Workers : {1} / duree : {2} ms / degrade : {3}" -f `
    $degrees.degrees.PSObject.Properties.Count, ($degrees.workersUsed -join ", "), $degrees.durationMs, $degrees.degraded)

Write-Section "Accessibilite n0 -> n299"
$reachBody = @{ graph = $graphPayload; source = "n0"; target = "n299"; partitions = 3 } |
    ConvertTo-Json -Depth 20 -Compress
$reach = Invoke-RestMethod -Method Post -Uri "$Graph/api/master/reachability" `
    -ContentType "application/json" -Body $reachBody
Write-Host ("Accessible : {0} / noeuds visites : {1} / iterations : {2} / duree : {3} ms" -f `
    $reach.reachable, $reach.visited, $reach.iterations, $reach.durationMs)
Write-Host ("Chemin : {0}" -f ($reach.path -join " -> "))

Write-Section "Benchmark Master-Worker"
$benchBody = '{"nodes":500,"averageDegree":4,"maxWorkers":3,"repetitions":2,"seed":7}'
$bench = Invoke-RestMethod -Method Post -Uri "$Graph/api/master/benchmark" `
    -ContentType "application/json" -Body $benchBody
Write-Host ("Sequentiel : {0} ms" -f $bench.sequentialMs)
$bench.runs | ForEach-Object {
    Write-Host ("{0} Worker(s) : {1:N1} ms (min {2} / max {3}), acceleration x{4:N2}, correct={5}" -f `
        $_.workers, $_.averageMs, $_.minMs, $_.maxMs, $_.speedup, $_.correct)
}

Write-Section "Fin de la demo"
