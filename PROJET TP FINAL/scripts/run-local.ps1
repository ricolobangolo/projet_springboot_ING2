# Demarrage local sans Docker : processus Java masques et readiness verifiee.
# Usage : .\scripts\run-local.ps1            (compile puis demarre)
#         .\scripts\run-local.ps1 -SkipBuild (jars deja construits)
param(
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root
$runtimeDirectory = Join-Path $root "target\local-runtime"
$registryPath = Join-Path $runtimeDirectory "services.json"
$startMutex = New-Object -TypeName System.Threading.Mutex `
    -ArgumentList @($false, "Local\DiningPhilosophersRunLocal")
$mutexHeld = $false

try {
    try {
        $mutexHeld = $startMutex.WaitOne(0)
    } catch [System.Threading.AbandonedMutexException] {
        $mutexHeld = $true
    }
    if (-not $mutexHeld) {
        throw "Un autre demarrage local est deja en cours. Attendez sa fin puis relancez."
    }
    if (Test-Path -LiteralPath $registryPath) {
        throw "Des services locaux sont deja enregistres. Executez .\scripts\stop-local.ps1 avant de relancer."
    }

    if (-not $SkipBuild) {
        Write-Host "Compilation propre des jars..." -ForegroundColor Cyan
        mvn -B -ntp clean -DskipTests package
        if ($LASTEXITCODE -ne 0) {
            throw "La compilation a echoue (code $LASTEXITCODE)"
        }
    }

    $javaCommand = $null
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
        $javaCommand = Join-Path $env:JAVA_HOME "bin\java.exe"
    } else {
        $java = Get-Command java -ErrorAction SilentlyContinue
        if ($java) {
            $javaCommand = $java.Source
        }
    }
    if (-not $javaCommand) {
        throw "Java 21+ est introuvable. Relancez DEMARRER.bat."
    }

    $monitorJar = Join-Path $root "monitor-service\target\monitor-service-1.0.0.jar"
    $supervisorJar = Join-Path $root "supervisor-service\target\supervisor-service-1.0.0.jar"
    $coordinationJar = Join-Path $root "coordination-service\target\coordination-service-1.0.0.jar"
    $graphJar = Join-Path $root "graph-service\target\graph-service-1.0.0.jar"
    $philosopherJar = Join-Path $root "philosopher-service\target\philosopher-service-1.0.0.jar"
    $requiredJars = @($monitorJar, $supervisorJar, $coordinationJar, $graphJar, $philosopherJar)
    foreach ($jar in $requiredJars) {
        if (-not (Test-Path -LiteralPath $jar)) {
            throw "Jar absent : $jar. Relancez sans -SkipBuild pour reconstruire le projet."
        }
    }

    $stamp = Get-Date -Format "yyyyMMdd-HHmmss"
    $logDirectory = Join-Path $root "target\local-logs"
    New-Item -ItemType Directory -Force -Path $logDirectory | Out-Null
    New-Item -ItemType Directory -Force -Path $runtimeDirectory | Out-Null
    Remove-Item -LiteralPath $registryPath -Force -ErrorAction SilentlyContinue

    $script:started = @()

function ConvertTo-PsLiteral {
    param([AllowNull()][string]$Value)
    if ($null -eq $Value) {
        return "''"
    }
    return "'" + $Value.Replace("'", "''") + "'"
}

function Save-Registry {
    if ($script:started.Count -eq 0) {
        Remove-Item -LiteralPath $registryPath -Force -ErrorAction SilentlyContinue
        return
    }
    $script:started | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $registryPath -Encoding utf8
}

function Stop-StartedServices {
    $cleanupFailed = $false
    foreach ($entry in @($script:started)) {
        try {
            $process = Get-CimInstance Win32_Process `
                -Filter "ProcessId = $([int]$entry.Pid)" `
                -ErrorAction Stop
            if (-not $process) {
                continue
            }

            $commandLine = [string]$process.CommandLine
            if ($process.Name -notin @("java.exe", "javaw.exe") -or
                $commandLine.IndexOf([string]$entry.Jar, [StringComparison]::OrdinalIgnoreCase) -lt 0) {
                Write-Warning "Arret refuse pour $($entry.Name) : le PID $($entry.Pid) ne correspond plus au jar attendu."
                $cleanupFailed = $true
                continue
            }

            Stop-Process -Id ([int]$entry.Pid) -Force -ErrorAction Stop
            Wait-Process -Id ([int]$entry.Pid) -Timeout 10 -ErrorAction SilentlyContinue
            if (Get-Process -Id ([int]$entry.Pid) -ErrorAction SilentlyContinue) {
                Write-Warning "Le processus $($entry.Name) (PID $($entry.Pid)) est encore actif."
                $cleanupFailed = $true
            }
        } catch {
            Write-Warning "Arret impossible pour $($entry.Name) (PID $($entry.Pid)) : $($_.Exception.Message)"
            $cleanupFailed = $true
        }
    }
    if ($cleanupFailed) {
        Write-Warning "Arret incomplet : le registre est conserve pour permettre une nouvelle tentative."
        return $false
    }

    foreach ($entry in @($script:started)) {
        if ($entry.LauncherPath) {
            Remove-Item -LiteralPath $entry.LauncherPath -Force -ErrorAction SilentlyContinue
        }
    }
    Remove-Item -LiteralPath $registryPath -Force -ErrorAction SilentlyContinue
    return $true
}

function Start-ServiceProcess {
    param(
        [string]$Name,
        [string]$Title,
        [int]$Port,
        [string]$Jar,
        [hashtable]$Environment = @{},
        [string]$SpringJson = ""
    )

    $stdoutPath = Join-Path $logDirectory "$Name.out.log"
    $stderrPath = Join-Path $logDirectory "$Name.err.log"
    $pidPath = Join-Path $runtimeDirectory "$Name.pid"
    Remove-Item -LiteralPath $pidPath -Force -ErrorAction SilentlyContinue

    $scriptLines = @(
        "Set-Location $(ConvertTo-PsLiteral $root)"
    )
    foreach ($key in $Environment.Keys) {
        $value = [string]$Environment[$key]
        $scriptLines += "`$env:$key=$(ConvertTo-PsLiteral $value)"
    }
    if ($SpringJson -ne "") {
        $scriptLines += "`$env:SPRING_APPLICATION_JSON=$(ConvertTo-PsLiteral $SpringJson)"
    }

    $javaLiteral = ConvertTo-PsLiteral $javaCommand
    $jarArgumentLiteral = ConvertTo-PsLiteral ('"' + $Jar + '"')
    $rootLiteral = ConvertTo-PsLiteral $root
    $stdoutLiteral = ConvertTo-PsLiteral $stdoutPath
    $stderrLiteral = ConvertTo-PsLiteral $stderrPath
    $pidLiteral = ConvertTo-PsLiteral $pidPath
    $scriptLines += "`$process = Start-Process -FilePath $javaLiteral -ArgumentList @('-jar',$jarArgumentLiteral) -WorkingDirectory $rootLiteral -RedirectStandardOutput $stdoutLiteral -RedirectStandardError $stderrLiteral -WindowStyle Hidden -PassThru"
    $scriptLines += "Set-Content -LiteralPath $pidLiteral -Value `$process.Id -Encoding ascii"
    $scriptLines += "Wait-Process -Id `$process.Id"

    $scriptPath = Join-Path $env:TEMP "dining-local-$stamp-$Name.ps1"
    if (Test-Path -LiteralPath $scriptPath) {
        $scriptPath = Join-Path $env:TEMP "dining-local-$stamp-$Name-$([guid]::NewGuid().ToString('N').Substring(0,6)).ps1"
    }
    [IO.File]::WriteAllText(
        $scriptPath,
        ($scriptLines -join "`r`n") + "`r`n",
        (New-Object System.Text.UTF8Encoding($false))
    )

    $launcher = Start-Process powershell `
        -ArgumentList @("-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", "`"$scriptPath`"") `
        -WindowStyle Hidden `
        -PassThru

    $javaPid = $null
    for ($attempt = 0; $attempt -lt 40; $attempt++) {
        if (Test-Path -LiteralPath $pidPath) {
            $rawPid = (Get-Content -LiteralPath $pidPath -Raw).Trim()
            if ([int]::TryParse($rawPid, [ref]$javaPid)) {
                break
            }
        }
        if ($launcher.HasExited) {
            throw "Le lanceur de $Name s'est arrete avant de demarrer Java."
        }
        Start-Sleep -Milliseconds 250
    }
    if (-not $javaPid) {
        throw "PID absent pour $Name : le service Java n'a pas demarre."
    }

    $script:started += [pscustomobject]@{
        Name = $Name
        Title = $Title
        Port = $Port
        Pid = [int]$javaPid
        Jar = $Jar
        HealthUrl = "http://127.0.0.1:$Port/actuator/health"
        PidPath = $pidPath
        LauncherPath = $scriptPath
    }
    Save-Registry
}

function Wait-Healthy {
    param([pscustomobject]$Entry)

    $deadline = (Get-Date).AddSeconds(90)
    while ((Get-Date) -lt $deadline) {
        $process = Get-Process -Id ([int]$Entry.Pid) -ErrorAction SilentlyContinue
        if (-not $process) {
            throw "$($Entry.Name) s'est arrete avant de devenir sain. Consultez $logDirectory."
        }
        try {
            $health = Invoke-RestMethod -Uri $Entry.HealthUrl -TimeoutSec 3 -ErrorAction Stop
            if ($health.status -eq "UP") {
                Write-Host "  [OK] $($Entry.Name) : $($Entry.HealthUrl)" -ForegroundColor Green
                return
            }
        } catch {
        }
        Start-Sleep -Milliseconds 500
    }
    throw "Timeout de readiness pour $($Entry.Name) ($($Entry.HealthUrl)). Consultez $logDirectory."
}

try {
    $ports = [ordered]@{
        P1 = 8091
        P2 = 8092
        P3 = 8093
        P4 = 8094
        P5 = 8095
    }

    Start-ServiceProcess -Name "monitor" -Title "monitor-service" -Port 8081 -Jar $monitorJar
    Start-ServiceProcess -Name "supervisor" -Title "supervisor-service" -Port 8082 -Jar $supervisorJar
    Start-ServiceProcess -Name "coordination" -Title "coordination-service" -Port 8083 -Jar $coordinationJar `
        -Environment @{ COORDINATION_BACKEND = "local" }
    Start-ServiceProcess -Name "graph" -Title "graph-service" -Port 8084 -Jar $graphJar `
        -Environment @{ GRAPH_TRANSPORT = "in-process"; GRAPH_ROLE = "BOTH" }

    foreach ($id in $ports.Keys) {
        $peers = @{}
        foreach ($other in $ports.Keys) {
            if ($other -ne $id) {
                $peers[$other] = "http://localhost:$($ports[$other])"
            }
        }
        $springJson = @{ app = @{ philosopher = @{ peers = $peers } } } |
            ConvertTo-Json -Depth 8 -Compress

        Start-ServiceProcess -Name "philosopher-$id" -Title "philosophe $id" -Port $ports[$id] -Jar $philosopherJar `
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
    Write-Host "Verification de readiness des 9 services..." -ForegroundColor Cyan
    foreach ($entry in @($script:started)) {
        Wait-Healthy $entry
    }

    Write-Host ""
    Write-Host "Services demarres en arriere-plan :" -ForegroundColor Green
    Write-Host "  Moniteur       http://localhost:8081"
    Write-Host "  Superviseur    http://localhost:8082"
    Write-Host "  Coordination   http://localhost:8083"
    Write-Host "  Graphe          http://localhost:8084"
    Write-Host "  Philosophes     http://localhost:8091 .. 8095"
    Write-Host "  Logs            target\local-logs\"
    Write-Host "  Arret           .\scripts\stop-local.ps1"
} catch {
    Stop-StartedServices
    throw
}
} finally {
    if ($mutexHeld) {
        try {
            $startMutex.ReleaseMutex() | Out-Null
        } catch {
        }
    }
    $startMutex.Dispose()
}
