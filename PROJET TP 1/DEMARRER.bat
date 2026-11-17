@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"
title TP1 - hello-service (verification, compilation, lancement)

set "ROOT=%~dp0"
set "JAR=%ROOT%hello-service\target\hello-service-1.0.0.jar"
set "MISSING=0"

echo.
echo ===========================================================================
echo  TP1 - Instances d'un micro-service Spring Boot et Docker
echo  hello-service : /hello?name=Alice
echo ===========================================================================
echo.

if /i "%~1"=="--stop" goto :stop

call :detect_java_home
call :check_java
call :check_maven
call :check_docker
call :summary
if "!MISSING!" NEQ "0" goto :fail

if /i "%~1"=="--check" goto :end
if /i "%~1"=="--docker" goto :docker_run

echo [1/3] Compilation et tests...
call mvn -B -ntp -f "%ROOT%hello-service\pom.xml" clean package
if errorlevel 1 (
    echo.
    echo [ERREUR] La compilation a echoue. Voir les messages Maven ci-dessus.
    goto :fail
)
if not exist "%JAR%" (
    echo [ERREUR] Jar introuvable : %JAR%
    goto :fail
)
echo [OK] Compilation terminee : %JAR%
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
echo [3/3] Demarrage de deux instances dans deux fenetres...
powershell -NoProfile -Command "Start-Process -FilePath 'cmd.exe' -WorkingDirectory '%ROOT%hello-service' -ArgumentList '/k','title hello-service :8080 && java -jar target\hello-service-1.0.0.jar'"
powershell -NoProfile -Command "Start-Process -FilePath 'cmd.exe' -WorkingDirectory '%ROOT%hello-service' -ArgumentList '/k','title hello-service :8081 && java -jar target\hello-service-1.0.0.jar --server.port=8081'"

call :wait_url "http://localhost:8080/hello?name=Alice" 60
if errorlevel 1 (
    echo [ERREUR] L'instance 8080 ne repond pas. Consultez sa fenetre.
    goto :fail
)
call :wait_url "http://localhost:8081/hello?name=Bob" 60
if errorlevel 1 (
    echo [ERREUR] L'instance 8081 ne repond pas. Consultez sa fenetre.
    goto :fail
)

echo.
echo ===========================================================================
echo  TP1 demarre.
echo    Instance 1 : http://localhost:8080/hello?name=Alice
echo    Instance 2 : http://localhost:8081/hello?name=Bob
echo    Sans nom   : http://localhost:8080/hello
echo.
echo  Test rapide :
echo    curl "http://localhost:8080/hello?name=Alex"
echo    curl "http://localhost:8081/hello?name=Bob"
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
    echo [INFO] Docker Desktop absent : mode local uniquement.
    echo        Installation optionnelle : winget install Docker.DockerDesktop
    echo        Docker sert seulement a la partie 4/5 du TP ^(conteneurs^).
    exit /b
)
docker info >nul 2>&1
if errorlevel 1 (
    echo [INFO] Docker installe mais non demarre : mode local utilise.
    echo        Lancez Docker Desktop pour utiliser DEMARRER.bat --docker.
) else (
    echo [OK] Docker operationnel.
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

:require_port
netstat -ano | findstr /r /c:":%~1 .*LISTENING" >nul 2>&1
if not errorlevel 1 (
    echo [ERREUR] Le port %~1 est deja utilise.
    echo          Arretez le processus concerne ^(DEMARRER.bat --stop^) puis relancez.
    exit /b 1
)
exit /b 0

:wait_url
powershell -NoProfile -Command "for($i=0;$i -lt %~2;$i++){ try { $r=Invoke-WebRequest -UseBasicParsing -Uri '%~1' -TimeoutSec 2; if($r.StatusCode -eq 200){ exit 0 } } catch {}; Start-Sleep -Seconds 1 }; exit 1"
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

:docker_run
where docker >nul 2>&1
if errorlevel 1 (
    echo [ERREUR] Docker Desktop n'est pas installe : impossible de lancer les conteneurs.
    echo          Installez-le : winget install Docker.DockerDesktop ^(redemarrage requis^)
    echo          Ou utilisez le mode local : DEMARRER.bat
    goto :fail
)
docker info >nul 2>&1
if errorlevel 1 (
    echo [ERREUR] Docker est installe mais le demon ne repond pas.
    echo          Demarrez Docker Desktop puis relancez DEMARRER.bat --docker
    goto :fail
)
echo [INFO] Construction et demarrage des deux conteneurs...
docker compose up --build -d
if errorlevel 1 goto :fail
echo.
echo [OK] Conteneurs demarres.
echo   http://localhost:8080/hello?name=Alice
echo   http://localhost:8081/hello?name=Bob
echo   Arret : DEMARRER.bat --stop
goto :end

:stop
echo [INFO] Arret des processus hello-service...
powershell -NoProfile -Command "Get-CimInstance Win32_Process | Where-Object { $_.Name -eq 'java.exe' -and $_.CommandLine -like '*hello-service-1.0.0.jar*' } | ForEach-Object { try { Stop-Process -Id $_.ProcessId -Force -ErrorAction Stop } catch {} }"
where docker >nul 2>&1
if not errorlevel 1 (
    docker info >nul 2>&1
    if not errorlevel 1 (
        docker compose down >nul 2>&1
        echo [OK] Conteneurs Docker arretes ^(si presents^).
    )
)
echo [OK] hello-service arrete.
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
