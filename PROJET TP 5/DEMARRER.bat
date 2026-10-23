@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"
title TP5 - Resilience4j

set "ROOT=%~dp0"
set "CLIENT_JAR=%ROOT%service-client\target\service-client-1.0.0.jar"
set "COMMANDE_JAR=%ROOT%service-commande\target\service-commande-1.0.0.jar"
set "MISSING=0"

echo.
echo ===========================================================================
echo  TP5 - Resilience des microservices avec Resilience4j
echo  service-commande :8080  -^>  service-client :8081
echo  Fallback + Retry + Circuit Breaker + Timeout
echo ===========================================================================
echo.

if /i "%~1"=="--stop" goto :stop

call :check_java
call :check_maven
call :summary
if "!MISSING!" NEQ "0" goto :fail

if /i "%~1"=="--check" goto :end

echo [1/3] Compilation et tests...
call mvn -B -ntp clean package
if errorlevel 1 (
    echo.
    echo [ERREUR] La compilation a echoue. Voir les messages Maven ci-dessus.
    goto :fail
)
if not exist "%CLIENT_JAR%" (
    echo [ERREUR] Jar introuvable : %CLIENT_JAR%
    goto :fail
)
if not exist "%COMMANDE_JAR%" (
    echo [ERREUR] Jar introuvable : %COMMANDE_JAR%
    goto :fail
)
echo [OK] Compilation terminee.
echo.

if /i "%~1"=="--test" (
    echo [OK] Tests executes avec succes. Lancement ignore ^(--test^).
    goto :end
)

echo [2/3] Verification des ports 8080 et 8081...
call :require_port 8080
if errorlevel 1 goto :fail
call :require_port 8081
if errorlevel 1 goto :fail
echo [OK] Ports 8080 et 8081 libres.

echo.
echo [3/3] Demarrage du service Client puis du service Commande...
if /i "%~1"=="--slow" (
    echo [INFO] Mode service lent : le client repondra en 10 s ^(timeout = 2 s^).
    powershell -NoProfile -Command "Start-Process -FilePath 'cmd.exe' -WorkingDirectory '%ROOT%service-client' -ArgumentList '/k','title service-client : 8081 (lent 10s) && set CLIENT_DELAY_MS=10000 && java -jar target\\service-client-1.0.0.jar'"
) else (
    powershell -NoProfile -Command "Start-Process -FilePath 'cmd.exe' -WorkingDirectory '%ROOT%service-client' -ArgumentList '/k','title service-client : 8081 && java -jar target\\service-client-1.0.0.jar'"
)
call :wait_url "http://localhost:8081/clients/1" 60
if errorlevel 1 (
    echo [ERREUR] Le service Client ne repond pas sur 8081. Consultez sa fenetre.
    goto :fail
)
powershell -NoProfile -Command "Start-Process -FilePath 'cmd.exe' -WorkingDirectory '%ROOT%service-commande' -ArgumentList '/k','title service-commande : 8080 && java -jar target\\service-commande-1.0.0.jar'"
call :wait_url "http://localhost:8080/commandes/10" 60
if errorlevel 1 (
    echo [ERREUR] Le service Commande ne repond pas sur 8080. Consultez sa fenetre.
    goto :fail
)

echo.
echo ===========================================================================
echo  TP5 demarre.
echo    Commande (nominal) : http://localhost:8080/commandes/10
echo    Client             : http://localhost:8081/clients/1
echo.
echo  Scenarios a tester :
echo    1. Nominal                      : reponse "Commande 10 pour le client Alice"
echo    2. Fallback                     : fermer service-client puis rappeler /commandes/10
echo    3. Retry + Circuit Breaker      : enchainer les appels, observer les logs
echo    4. Timeout                      : DEMARRER.bat --slow puis rappeler /commandes/10
echo.
echo  Arret : DEMARRER.bat --stop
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
echo [INFO] Arret des processus TP5...
powershell -NoProfile -Command "Get-CimInstance Win32_Process | Where-Object { $_.CommandLine -like '*service-client-1.0.0.jar*' -or $_.CommandLine -like '*service-commande-1.0.0.jar*' } | ForEach-Object { try { Stop-Process -Id $_.ProcessId -Force -ErrorAction Stop } catch {} }"
echo [OK] service-client et service-commande arretes.
goto :end

:fail
echo.
echo [ECHEC] Corrigez le probleme ci-dessus puis relancez DEMARRER.bat.
pause
exit /b 1

:end
endlocal
exit /b 0
