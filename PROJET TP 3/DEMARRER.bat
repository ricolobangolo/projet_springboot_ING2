@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"
title TP3 - Kafka et Spring Boot

set "ROOT=%~dp0"
set "MISSING=0"
set "BROKER_OK=0"
set "SKIP_BROKER=0"
if /i "%~1"=="--test" set "SKIP_BROKER=1"

echo.
echo ===========================================================================
echo  TP3 - Communication asynchrone avec Apache Kafka
echo  commandes :8080  -^>  topic commandes-creees  -^>  clients :8081 / stats :8082
echo ===========================================================================
echo.

if /i "%~1"=="--stop" goto :stop

call :detect_java_home
call :check_java
call :check_maven
call :check_docker
call :check_broker
call :summary
if "!MISSING!" NEQ "0" goto :fail

if /i "%~1"=="--check" goto :end
if /i "%~1"=="--test" goto :compile

echo [1/4] Infrastructure Kafka...
if "!BROKER_OK!"=="1" (
    echo [OK] Un broker repond deja sur localhost:9092 : infrastructure Docker ignoree.
) else (
    echo [INFO] Demarrage du conteneur Kafka (docker compose up -d)...
    docker compose up -d
    if errorlevel 1 (
        echo [ERREUR] Impossible de demarrer Kafka avec Docker.
        goto :fail
    )
    call :wait_port 9092 90
    if errorlevel 1 (
        echo [ERREUR] Kafka n'ecoute pas sur 9092. Verifiez : docker compose logs kafka
        goto :fail
    )
    echo [OK] Kafka demarre sur localhost:9092.
)
echo.

:compile
echo [2/4] Compilation et tests...
call mvn -B -ntp clean package
if errorlevel 1 (
    echo.
    echo [ERREUR] La compilation a echoue. Voir les messages Maven ci-dessus.
    goto :fail
)
echo [OK] Compilation terminee.
echo.

if /i "%~1"=="--test" (
    echo [OK] Tests executes avec succes. Lancement ignore ^(--test^).
    goto :end
)

echo [3/4] Verification des ports 8080, 8081 et 8082...
call :require_port 8080
if errorlevel 1 goto :fail
call :require_port 8081
if errorlevel 1 goto :fail
call :require_port 8082
if errorlevel 1 goto :fail
echo [OK] Ports 8080, 8081 et 8082 libres.
echo.

echo [4/4] Demarrage des trois microservices dans trois fenetres...
powershell -NoProfile -Command "Start-Process -FilePath 'cmd.exe' -WorkingDirectory '%ROOT%commandes-service' -ArgumentList '/k','title commandes-service : 8080 && java -jar target\\commandes-service-1.0.0.jar'"
powershell -NoProfile -Command "Start-Process -FilePath 'cmd.exe' -WorkingDirectory '%ROOT%clients-service' -ArgumentList '/k','title clients-service : 8081 && java -jar target\\clients-service-1.0.0.jar'"
powershell -NoProfile -Command "Start-Process -FilePath 'cmd.exe' -WorkingDirectory '%ROOT%statistiques-service' -ArgumentList '/k','title statistiques-service : 8082 && java -jar target\\statistiques-service-1.0.0.jar'"

call :wait_url "http://localhost:8080/commandes" 90
if errorlevel 1 (
    echo [ERREUR] commandes-service ne repond pas sur 8080. Consultez sa fenetre.
    goto :fail
)
call :wait_url "http://localhost:8081/clients" 90
if errorlevel 1 (
    echo [ERREUR] clients-service ne repond pas sur 8081. Consultez sa fenetre.
    goto :fail
)
call :wait_url "http://localhost:8082/statistiques" 90
if errorlevel 1 (
    echo [ERREUR] statistiques-service ne repond pas sur 8082. Consultez sa fenetre.
    goto :fail
)

echo.
echo ===========================================================================
echo  TP3 demarre.
echo    Commandes (producteur) : http://localhost:8080/commandes
echo    Clients (consommateur) : http://localhost:8081/clients
echo    Statistiques           : http://localhost:8082/statistiques
echo    Kafka                  : localhost:9092  (topic commandes-creees)
echo.
echo  Publier une commande :
echo    curl -X POST http://localhost:8080/commandes -H "Content-Type: application/json" -d "{\"commande_id\":10,\"client_id\":2,\"produit\":\"PC\",\"montant\":1200}"
echo.
echo  Arret : DEMARRER.bat --stop   (services + conteneur Kafka)
echo ===========================================================================
echo.
if /i "%~1"=="--no-pause" goto :end
pause
goto :end

rem ===========================================================================
:check_java
where java >nul 2>&1
if errorlevel 1 (
    echo [MANQUANT] Java 21+.
    call :install_pkg EclipseAdoptium.Temurin.21.JDK "Java 21 (Temurin)"
    call :refresh_path
    call :detect_java_home
    where java >nul 2>&1
    if errorlevel 1 (
        echo [ERREUR] Java reste introuvable. Fermez cette fenetre, rouvrez-la puis relancez.
        set /a MISSING+=1
        exit /b
    )
)
java -version 2>&1 | findstr /r /c:"version \"2[1-9]" /c:"version \"[3-9][0-9]" >nul
if errorlevel 1 (
    echo [MANQUANT] Java 21+ ^(version installee trop ancienne^).
    call :install_pkg EclipseAdoptium.Temurin.21.JDK "Java 21 (Temurin)"
    call :refresh_path
    call :detect_java_home
)
echo [OK] Java operationnel.
exit /b

:check_maven
where mvn >nul 2>&1
if errorlevel 1 (
    echo [MANQUANT] Maven 3.9+.
    call :install_pkg Apache.Maven "Apache Maven"
    call :refresh_path
    where mvn >nul 2>&1
    if errorlevel 1 (
        echo [ERREUR] Maven reste introuvable. Fermez cette fenetre, rouvrez-la puis relancez.
        set /a MISSING+=1
        exit /b
    )
)
call mvn -v >nul 2>&1
if errorlevel 1 (
    echo [ERREUR] Maven ne demarre pas ^(verifiez JAVA_HOME^).
    set /a MISSING+=1
    exit /b
)
echo [OK] Maven operationnel.
exit /b

:check_docker
where docker >nul 2>&1
if errorlevel 1 (
    echo [INFO] Docker Desktop absent.
    echo        Kafka sera lance uniquement si un broker ecoute deja sur 9092.
    echo        Installation : winget install Docker.DockerDesktop ^(redemarrage requis^)
    exit /b
)
docker info >nul 2>&1
if errorlevel 1 (
    echo [INFO] Docker installe mais non demarre ^(lancez Docker Desktop^).
) else (
    echo [OK] Docker operationnel.
)
exit /b

:check_broker
if "!SKIP_BROKER!"=="1" (
    echo [INFO] Mode --test : Kafka n'est pas requis pour compiler et tester.
    exit /b
)
netstat -ano | findstr /r /c:":9092 .*LISTENING" >nul 2>&1
if not errorlevel 1 (
    set "BROKER_OK=1"
    echo [OK] Broker Kafka deja present sur localhost:9092.
    exit /b
)
where docker >nul 2>&1
if errorlevel 1 (
    echo [MANQUANT] Kafka : ni broker sur 9092, ni Docker Desktop.
    echo            Installez Docker Desktop ^(winget install Docker.DockerDesktop^)
    echo            puis relancez DEMARRER.bat, ou demarrez un broker sur 9092.
    set /a MISSING+=1
    exit /b
)
docker info >nul 2>&1
if errorlevel 1 (
    echo [MANQUANT] Kafka : Docker n'est pas demarre et aucun broker n'ecoute sur 9092.
    echo            Lancez Docker Desktop puis relancez DEMARRER.bat.
    set /a MISSING+=1
    exit /b
)
exit /b

:install_pkg
echo         Installation automatique de %~2 via winget...
where winget >nul 2>&1
if errorlevel 1 (
    echo [ERREUR] winget absent : installation automatique impossible.
    echo          Installez %~2 manuellement puis relancez ce script.
    set /a MISSING+=1
    exit /b
)
winget install --id %~1 -e --source winget --accept-package-agreements --accept-source-agreements --silent --disable-interactivity
if errorlevel 1 (
    echo [ERREUR] Echec de l'installation de %~2.
    echo          Installation manuelle : https://winget.run/pkg/%~1
    set /a MISSING+=1
) else (
    echo [OK] %~2 installe.
)
exit /b

:refresh_path
for /f "usebackq delims=" %%p in (`powershell -NoProfile -Command "[Environment]::GetEnvironmentVariable('Path','Machine') + ';' + [Environment]::GetEnvironmentVariable('Path','User')"`) do set "PATH=%%p"
exit /b

rem Choisit un JDK 21+ valide et l'exporte dans JAVA_HOME pour Maven.
rem Corrige le cas ou JAVA_HOME pointe vers un dossier inexistant ou trop ancien.
:detect_java_home
set "JDK_OK="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" (
    "%JAVA_HOME%\bin\java.exe" -version 2>&1 | findstr /r /c:"version \"2[1-9]" /c:"version \"[3-9][0-9]" >nul
    if not errorlevel 1 set "JDK_OK=%JAVA_HOME%"
)
if not defined JDK_OK (
    for /f "delims=" %%j in ('where java 2^>nul') do if not defined JDK_OK call :try_jdk "%%~dpj.."
)
if not defined JDK_OK (
    for /d %%d in ("%ProgramFiles%\Eclipse Adoptium\jdk-*") do if not defined JDK_OK call :try_jdk "%%~fd"
)
if not defined JDK_OK (
    for /d %%d in ("%ProgramFiles%\Java\jdk-*") do if not defined JDK_OK call :try_jdk "%%~fd"
)
if not defined JDK_OK (
    for /d %%d in ("%ProgramFiles%\Microsoft\jdk-*") do if not defined JDK_OK call :try_jdk "%%~fd"
)
if defined JDK_OK (
    set "JAVA_HOME=!JDK_OK!"
    set "PATH=!JDK_OK!\bin;!PATH!"
    echo [OK] JDK utilise : !JDK_OK!
)
exit /b

:try_jdk
if defined JDK_OK exit /b
set "JDK_CAND="
for %%x in ("%~1") do set "JDK_CAND=%%~fx"
if not defined JDK_CAND exit /b
if not exist "%JDK_CAND%\bin\java.exe" exit /b
"%JDK_CAND%\bin\java.exe" -version 2>&1 | findstr /r /c:"version \"2[1-9]" /c:"version \"[3-9][0-9]" >nul
if errorlevel 1 exit /b
set "JDK_OK=%JDK_CAND%"
exit /b

:wait_port
powershell -NoProfile -Command "for($i=0;$i -lt %~2;$i++){ if((Test-NetConnection -ComputerName localhost -Port %~1 -WarningAction SilentlyContinue).TcpTestSucceeded){ exit 0 } ; Start-Sleep -Seconds 1 }; exit 1"
exit /b %errorlevel%

:require_port
netstat -ano | findstr /r /c:":%~1 .*LISTENING" >nul 2>&1
if not errorlevel 1 (
    echo [ERREUR] Le port %~1 est deja utilise.
    echo          Arretez le processus concerne ^(DEMARRER.bat --stop^) puis relancez.
    exit /b 1
)
exit /b 0

:wait_url
powershell -NoProfile -Command "for($i=0;$i -lt %~2;$i++){ try { $r=Invoke-WebRequest -UseBasicParsing -Uri '%~1' -TimeoutSec 3; if($r.StatusCode -eq 200){ exit 0 } } catch {}; Start-Sleep -Seconds 1 }; exit 1"
exit /b %errorlevel%

:summary
echo.
if "!MISSING!"=="0" (
    echo [OK] Toutes les dependances obligatoires sont presentes.
) else (
    echo [ERREUR] !MISSING! dependance^(s^) manquante^(s^). Voir ci-dessus.
)
echo.
exit /b

:stop
echo [INFO] Arret des microservices TP3...
powershell -NoProfile -Command "Get-CimInstance Win32_Process | Where-Object { $_.Name -eq 'java.exe' -and ($_.CommandLine -like '*commandes-service-1.0.0.jar*' -or $_.CommandLine -like '*clients-service-1.0.0.jar*' -or $_.CommandLine -like '*statistiques-service-1.0.0.jar*') } | ForEach-Object { try { Stop-Process -Id $_.ProcessId -Force -ErrorAction Stop } catch {} }"
where docker >nul 2>&1
if not errorlevel 1 (
    docker info >nul 2>&1
    if not errorlevel 1 (
        docker compose down >nul 2>&1
        echo [OK] Conteneur Kafka arrete.
    )
)
echo [OK] Microservices TP3 arretes.
goto :end

:fail
echo.
echo [ECHEC] Corrigez le probleme ci-dessus puis relancez DEMARRER.bat.
if /i "%~1"=="--check" exit /b 1
if /i "%~1"=="--test" exit /b 1
if /i "%~1"=="--no-pause" exit /b 1
pause
exit /b 1

:end
endlocal
exit /b 0
