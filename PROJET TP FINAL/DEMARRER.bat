@echo off
rem ============================================================================
rem  DEMARRER.bat - Verification et installation des dependances du projet
rem  "Diner des philosophes en microservices" (Spring Boot / Java 21)
rem
rem  Usage :
rem    DEMARRER.bat            menu interactif
rem    DEMARRER.bat --check    verification seule (aucune installation)
rem    DEMARRER.bat --test     compile et lance les tests
rem    DEMARRER.bat --run      compile et demarre la plateforme locale
rem    DEMARRER.bat --stop     arrete les services locaux
rem    DEMARRER.bat --docker   affiche les instructions Docker
rem ============================================================================

setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"
title Diner des Philosophes - Installation et demarrage

rem --- Elevation : utile uniquement pour installer des outils via winget.
rem     --run, --test, --check, --stop et --docker n'ont pas besoin des droits administrateur.
if /i "%~1"=="--run" goto :skip_elevation
if /i "%~1"=="--test" goto :skip_elevation
if /i "%~1"=="--check" goto :skip_elevation
if /i "%~1"=="--docker" goto :skip_elevation
if /i "%~1"=="--stop" goto :skip_elevation
net session >nul 2>&1
if errorlevel 1 (
    echo.
    echo   Droits administrateur necessaires pour installer les outils.
    echo   Une fenetre UAC va s'ouvrir, acceptez-la.
    echo.
    if "%~1"=="" (
        powershell -NoProfile -Command "Start-Process -FilePath '%~f0' -WorkingDirectory '%~dp0' -Verb RunAs"
    ) else (
        powershell -NoProfile -Command "Start-Process -FilePath '%~f0' -WorkingDirectory '%~dp0' -ArgumentList '%~1' -Verb RunAs"
    )
    exit /b
)

:skip_elevation

rem --- Couleurs ANSI (Windows 10/11) ---
reg add HKCU\Console /v VirtualTerminalLevel /t REG_DWORD /d 1 /f >nul 2>&1
for /f "usebackq delims=" %%a in (`powershell -NoProfile -Command "[char]27"`) do set "ESC=%%a"
set "OK=!ESC![92m[OK]!ESC![0m"
set "NO=!ESC![91m[MANQUANT]!ESC![0m"
set "WARN=!ESC![93m[OPTIONNEL]!ESC![0m"
set "INFO=!ESC![96m[INFO]!ESC![0m"
set "TITLE=!ESC![1;36m"
set "RESET=!ESC![0m"
set "MISSING=0"
set "FATAL=0"
set "BAD=0"
set "EXIT_CODE=0"

rem --- Arret des services : aucune dependance necessaire.
if /i "%~1"=="--stop" goto :stop

echo.
echo  !TITLE!============================================================================!RESET!
echo  !TITLE!   DINER DES PHILOSOPHES - Microservices Spring Boot (Java 21)              !RESET!
echo  !TITLE!   Verification et installation automatique des dependances                 !RESET!
echo  !TITLE!============================================================================!RESET!
echo.

call :check_windows
call :check_winget
if "!FATAL!"=="1" goto :summary

call :check_java
call :check_maven
call :check_git
call :check_python
call :check_docker

call :refresh_path
call :detect_java_home

echo.
echo  !INFO! Verification finale des outils...
call :verify_java
call :verify_maven

:summary
echo.
echo  !TITLE!--------------------------------------------------------------------------!RESET!
if "!MISSING!"=="0" (
    echo   !OK! Toutes les dependances obligatoires sont presentes.
) else (
    echo   !NO! !MISSING! dependance^(s^) obligatoire^(s^) manquante^(s^).
    echo        Corrigez les erreurs ci-dessus puis relancez DEMARRER.bat.
)
echo  !TITLE!--------------------------------------------------------------------------!RESET!

if "!FATAL!"=="1" set "EXIT_CODE=1"
if "!MISSING!" NEQ "0" set "EXIT_CODE=1"
if /i "%~1"=="--check" goto :end
if "!FATAL!"=="1" goto :end
if "!MISSING!" NEQ "0" goto :end

if /i "%~1"=="--test" goto :run_tests
if /i "%~1"=="--run" goto :run_local
if /i "%~1"=="--docker" goto :docker_help

:menu
echo.
echo   Que voulez-vous faire ?
echo.
echo     [1] Compiler et lancer les tests          ^(mvn -B verify^)
echo     [2] Compiler et demarrer la plateforme    ^(recommande^)
echo     [3] Instructions Docker Desktop            ^(optionnel^)
echo     [4] Quitter
echo.
set /p "CHOIX=   Votre choix [1-4] : "
if "!CHOIX!"=="1" goto :run_tests
if "!CHOIX!"=="2" goto :run_local
if "!CHOIX!"=="3" goto :docker_help
if "!CHOIX!"=="4" goto :end
set /a BAD+=1
if !BAD! GEQ 5 (
    echo   Aucune entree valide detectee : arret du script.
    goto :end
)
echo   Choix invalide.
goto :menu

rem ============================================================================
rem  VERIFICATIONS
rem ============================================================================

:check_windows
set "WINBUILD=0"
for /f "tokens=*" %%b in ('powershell -NoProfile -Command "[Environment]::OSVersion.Version.Build"') do set "WINBUILD=%%b"
if !WINBUILD! LSS 19045 (
    echo   !NO! Windows !WINBUILD! : Windows 10 22H2 ou Windows 11 est requis.
    set "FATAL=1"
) else (
    echo   !OK! Windows build !WINBUILD!
)
exit /b

:check_winget
where winget >nul 2>&1
if errorlevel 1 (
    echo   !WARN! winget introuvable : installation automatique indisponible.
    echo        Installez manuellement les outils manquants, ou "App Installer" depuis le Store.
) else (
    for /f "tokens=*" %%v in ('winget --version 2^>nul') do echo   !OK! winget %%v
)
exit /b

:check_java
where java >nul 2>&1
if errorlevel 1 (
    echo   !NO! Java 21+ absent
    call :install_pkg EclipseAdoptium.Temurin.21.JDK "Java 21 (Temurin)"
    exit /b
)
java -version 2>&1 | findstr /r /c:"version \"2[1-9]" /c:"version \"[3-9][0-9]" >nul
if errorlevel 1 (
    echo   !NO! Java 21+ requis ^(version trop ancienne^)
    call :install_pkg EclipseAdoptium.Temurin.21.JDK "Java 21 (Temurin)"
) else (
    for /f "tokens=3" %%v in ('java -version 2^>^&1 ^| findstr /i "version"') do echo   !OK! Java %%~v
)
exit /b

:check_maven
where mvn >nul 2>&1
if errorlevel 1 (
    echo   !NO! Maven absent
    call :install_pkg Apache.Maven "Apache Maven"
) else (
    for /f "tokens=3" %%v in ('mvn -v 2^>^&1 ^| findstr /i /c:"Apache Maven"') do echo   !OK! Maven %%v
)
exit /b

:check_git
where git >nul 2>&1
if errorlevel 1 (
    echo   !WARN! Git absent ^(recommande pour cloner/versionner^)
    call :install_pkg Git.Git "Git"
) else (
    for /f "tokens=3" %%v in ('git --version') do echo   !OK! Git %%v
)
exit /b

:check_python
where python >nul 2>&1
if errorlevel 1 (
    where py >nul 2>&1
    if errorlevel 1 (
        echo   !WARN! Python absent ^(utile pour scripts/verify_devops.py^)
        call :install_pkg Python.Python.3.12 "Python 3.12"
    ) else (
        for /f "tokens=2" %%v in ('py --version 2^>^&1') do echo   !OK! Python %%v ^(via py^)
    )
) else (
    for /f "tokens=2" %%v in ('python --version 2^>^&1') do echo   !OK! Python %%v
)
exit /b

:check_docker
where docker >nul 2>&1
if errorlevel 1 (
    echo   !WARN! Docker Desktop absent ^(optionnel : mode distribue/ZooKeeper/Kafka^)
    exit /b
)
docker version >nul 2>&1
if errorlevel 1 (
    echo   !WARN! Docker installe mais le demon ne repond pas ^(lancez Docker Desktop^)
) else (
    for /f "tokens=3" %%v in ('docker --version') do echo   !OK! Docker %%v
)
exit /b

rem ============================================================================
rem  INSTALLATION
rem ============================================================================

:install_pkg
set "PKG=%~1"
set "LABEL=%~2"
where winget >nul 2>&1
if errorlevel 1 (
    echo        !NO! winget absent : installez !LABEL! manuellement.
    echo             https://winget.run/pkg/!PKG!
    set /a MISSING+=1
    exit /b
)
echo        Installation de !LABEL! via winget...
winget install --id !PKG! -e --source winget --accept-package-agreements --accept-source-agreements --silent
if errorlevel 1 (
    echo        !NO! Echec de l'installation de !LABEL!.
    echo             Installation manuelle : https://winget.run/pkg/!PKG!
    set /a MISSING+=1
) else (
    echo        !OK! !LABEL! installe.
)
exit /b

:refresh_path
for /f "usebackq delims=" %%p in (`powershell -NoProfile -Command "[Environment]::GetEnvironmentVariable('Path','Machine') + ';' + [Environment]::GetEnvironmentVariable('Path','User')"`) do set "PATH=%%p"
exit /b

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
    echo   !OK! JAVA_HOME=!JDK_OK!
) else (
    set "JAVA_HOME="
    echo   !WARN! Aucun JDK 21+ detecte ^(JAVA_HOME invalide ignore^).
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

:verify_java
where java >nul 2>&1
if errorlevel 1 (
    echo   !NO! java reste introuvable apres installation.
    echo        Fermez cette fenetre, rouvrez-la et relancez DEMARRER.bat.
    exit /b
)
java -version 2>&1 | findstr /r /c:"version \"2[1-9]" /c:"version \"[3-9][0-9]" >nul
if errorlevel 1 (
    echo   !NO! Java 21+ non detecte apres installation.
    set /a MISSING+=1
) else (
    echo   !OK! Java 21+ operationnel.
)
exit /b

:verify_maven
where mvn >nul 2>&1
if errorlevel 1 (
    echo   !NO! mvn reste introuvable apres installation.
    echo        Fermez cette fenetre, rouvrez-la et relancez DEMARRER.bat.
    exit /b
)
call mvn -v >nul 2>&1
if errorlevel 1 (
    echo   !NO! Maven ne demarre pas ^(JAVA_HOME incorrect ?^).
    set /a MISSING+=1
) else (
    echo   !OK! Maven operationnel.
)
exit /b

rem ============================================================================
rem  ACTIONS
rem ============================================================================

:run_tests
echo.
echo   !INFO! Compilation et tests de tous les modules...
echo.
call mvn -B verify
if errorlevel 1 (
    echo.
    echo   !NO! Les tests ont echoue. Consultez le message ci-dessus.
    set "EXIT_CODE=1"
    goto :end
)
echo.
echo   !OK! Build et tests termines avec succes.
echo        Rapports : module\target\surefire-reports\
goto :end

:run_local
echo.
echo   !INFO! Compilation puis demarrage des services...
echo        Une fenetre par service va s'ouvrir. C'est normal.
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\run-local.ps1"
if errorlevel 1 (
    echo.
    echo   !NO! Le demarrage a echoue. Verifiez que les ports 8081-8084 et 8091-8095 sont libres.
    set "EXIT_CODE=1"
    goto :end
)
echo.
echo   !OK! Plateforme locale demarree.
echo.
echo        Tableau de bord : http://localhost:8081
echo        Superviseur     : http://localhost:8082
echo        Coordination    : http://localhost:8083
echo        Graphe          : http://localhost:8084
echo        Philosophes     : http://localhost:8091 a 8095
echo.
echo        Pour arreter : DEMARRER.bat --stop  (ou fermez les fenetres).
echo.
start "" http://localhost:8081
goto :end

:docker_help
echo.
echo   !TITLE! Docker Desktop - etapes!RESET!
echo.
echo     1. Installer Docker Desktop ^(Microsoft Store ou https://www.docker.com/products/docker-desktop/^)
echo     2. Activer WSL2 si demande :
echo          dism.exe /online /enable-feature /featurename:VirtualMachinePlatform /all
echo          dism.exe /online /enable-feature /featurename:Microsoft-Windows-Subsystem-Linux /all
echo          puis redemarrer le PC
echo     3. Verifier : docker version
echo     4. Lancer la plateforme complete :
echo          docker compose up --build
echo     5. Tableau de bord : http://localhost:8081
echo     6. Arreter : docker compose down
echo.
echo     Docker n'est PAS necessaire pour compiler ni pour les 119 tests.
echo     Il sert au deploiement distribue : ZooKeeper, Kafka, 5 philosophes, Master + 3 Workers.
goto :end

:stop
echo.
echo   !INFO! Arret des services locaux...
powershell -NoProfile -Command "Get-CimInstance Win32_Process | Where-Object { $_.Name -eq 'java.exe' -and ($_.CommandLine -like '*monitor-service-1.0.0.jar*' -or $_.CommandLine -like '*supervisor-service-1.0.0.jar*' -or $_.CommandLine -like '*coordination-service-1.0.0.jar*' -or $_.CommandLine -like '*graph-service-1.0.0.jar*' -or $_.CommandLine -like '*philosopher-service-1.0.0.jar*') } | ForEach-Object { try { Stop-Process -Id $_.ProcessId -Force -ErrorAction Stop } catch {} }"
powershell -NoProfile -Command "Get-CimInstance Win32_Process | Where-Object { $_.Name -eq 'powershell.exe' -and $_.ProcessId -ne $PID -and $_.CommandLine -like '*dining-local-*.ps1*' } | ForEach-Object { try { Stop-Process -Id $_.ProcessId -Force -ErrorAction Stop } catch {} }"
echo   !OK! Services locaux arretes.
goto :end

:end
echo.
if /i "%~1"=="--check"  exit /b !EXIT_CODE!
if /i "%~1"=="--test"   exit /b !EXIT_CODE!
if /i "%~1"=="--run"    exit /b !EXIT_CODE!
if /i "%~1"=="--stop"   exit /b 0
if /i "%~1"=="--docker" exit /b 0
pause
exit /b !EXIT_CODE!
