@echo off
rem ============================================================================
rem  DEMARRER.bat - Verification, installation puis demarrage direct
rem  Diner des philosophes en microservices (Spring Boot / Java 21)
rem
rem  Double-cliquez sur ce fichier : il verifie les dependances necessaires,
rem  installe Java 21 et Maven si besoin, puis lance directement la plateforme.
rem  Aucun menu et aucune option en ligne de commande.
rem ============================================================================

setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"
title Diner des Philosophes - Installation et demarrage

rem --- Les installations winget peuvent demander les droits administrateur.
fltmc >nul 2>&1
if errorlevel 1 (
    echo.
    echo   Droits administrateur necessaires pour installer les dependances.
    echo   Une fenetre UAC va s'ouvrir, acceptez-la.
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -Command "Start-Process -FilePath '%~f0' -WorkingDirectory '%~dp0' -Verb RunAs"
    exit /b
)

rem --- Couleurs ANSI (Windows 10/11) ---
for /f "usebackq delims=" %%a in (`powershell -NoProfile -Command "[char]27"`) do set "ESC=%%a"
set "OK=!ESC![92m[OK]!ESC![0m"
set "NO=!ESC![91m[ERREUR]!ESC![0m"
set "WARN=!ESC![93m[INFO]!ESC![0m"
set "INFO=!ESC![96m[INFO]!ESC![0m"
set "TITLE=!ESC![1;36m"
set "RESET=!ESC![0m"
set "FAILED=0"
set "WINGET_OK=0"
set "MAVEN_HOME="
set "JAVA_HOME="

echo.
echo  !TITLE!============================================================================!RESET!
echo  !TITLE!   DINER DES PHILOSOPHES - Microservices Spring Boot (Java 21)              !RESET!
echo  !TITLE!   Verification, installation et demarrage automatique                     !RESET!
echo  !TITLE!============================================================================!RESET!
echo.

call :check_windows
if "!FAILED!"=="1" goto :failure

call :check_powershell
if "!FAILED!"=="1" goto :failure

call :check_winget

echo.
echo  !INFO! Verification de Java 21...
call :ensure_java
if errorlevel 1 set "FAILED=1"

echo.
echo  !INFO! Verification de Maven...
call :ensure_maven
if errorlevel 1 set "FAILED=1"

if "!FAILED!"=="1" goto :failure

echo.
echo  !TITLE!--------------------------------------------------------------------------!RESET!
echo   !OK! Dependances pretes. Lancement direct du projet...
echo  !TITLE!--------------------------------------------------------------------------!RESET!
echo.

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\run-local.ps1"
if errorlevel 1 goto :failure

echo.
echo   !OK! Plateforme locale demarree.
echo        Tableau de bord : http://localhost:8081
echo        Superviseur     : http://localhost:8082
echo        Coordination    : http://localhost:8083
echo        Graphe          : http://localhost:8084
echo        Philosophes     : http://localhost:8091 a 8095
echo.
start "" "http://localhost:8081"
exit /b 0

rem ============================================================================
rem  VERIFICATIONS
rem ============================================================================

:check_windows
set "WINBUILD="
for /f "tokens=*" %%b in ('powershell -NoProfile -Command "[Environment]::OSVersion.Version.Build"') do set "WINBUILD=%%b"
if not defined WINBUILD (
    echo   !NO! Impossible de verifier la version de Windows.
    set "FAILED=1"
    exit /b 1
)
if !WINBUILD! LSS 19045 (
    echo   !NO! Windows !WINBUILD! detecte : Windows 10 22H2 ou Windows 11 est requis.
    set "FAILED=1"
) else (
    echo   !OK! Windows build !WINBUILD!
)
exit /b 0

:check_powershell
where powershell >nul 2>&1
if errorlevel 1 (
    echo   !NO! PowerShell est necessaire pour installer et lancer le projet.
    set "FAILED=1"
) else (
    echo   !OK! PowerShell disponible
)
exit /b 0

:check_winget
where winget >nul 2>&1
if errorlevel 1 (
    echo   !WARN! winget absent : impossible d'installer automatiquement Java si necessaire.
    echo        Installez App Installer depuis le Microsoft Store puis relancez ce fichier.
    set "WINGET_OK=0"
) else (
    set "WINGET_OK=1"
    for /f "tokens=*" %%v in ('winget --version 2^>nul') do echo   !OK! winget %%v
)
exit /b 0

:ensure_java
call :refresh_path
call :detect_java_home
call :java_ok
if not errorlevel 1 (
    echo   !OK! Java 21+ operationnel
    exit /b 0
)

echo   !WARN! Java 21+ absent : installation automatique...
if "!WINGET_OK!"=="0" (
    echo   !NO! Java 21+ ne peut pas etre installe sans winget.
    exit /b 1
)

call :install_winget "EclipseAdoptium.Temurin.21.JDK" "Java 21 (Temurin)"
if errorlevel 1 exit /b 1

call :refresh_path
call :detect_java_home
call :java_ok
if errorlevel 1 (
    echo   !NO! Java 21+ reste indisponible apres installation.
    exit /b 1
)
echo   !OK! Java 21+ installe et operationnel
exit /b 0

:java_ok
where java >nul 2>&1
if errorlevel 1 exit /b 1
java -version 2>&1 | findstr /r /c:"version \"2[1-9]" /c:"version \"[3-9][0-9]" >nul
if errorlevel 1 exit /b 1
exit /b 0

:ensure_maven
call :refresh_path
where mvn >nul 2>&1
if not errorlevel 1 (
    call mvn -v >nul 2>&1
    if not errorlevel 1 (
        for /f "tokens=3" %%v in ('mvn -v 2^>^&1 ^| findstr /i /c:"Apache Maven"') do echo   !OK! Maven %%v
        exit /b 0
    )
)

set "MAVEN_VERSION=3.9.9"
set "MAVEN_HOME=%ProgramData%\Apache\Maven\apache-maven-!MAVEN_VERSION!"
if exist "!MAVEN_HOME!\bin\mvn.cmd" (
    set "PATH=!MAVEN_HOME!\bin;!PATH!"
    call mvn -v >nul 2>&1
    if not errorlevel 1 (
        echo   !OK! Maven !MAVEN_VERSION! disponible
        exit /b 0
    )
)

echo   !WARN! Maven absent : telechargement de Maven !MAVEN_VERSION!...
call :install_maven
if errorlevel 1 exit /b 1

call :refresh_path
set "PATH=!MAVEN_HOME!\bin;!PATH!"
call mvn -v >nul 2>&1
if errorlevel 1 (
    echo   !NO! Maven ne demarre pas apres installation.
    exit /b 1
)
echo   !OK! Maven !MAVEN_VERSION! installe et operationnel
exit /b 0

:install_maven
set "MAVEN_URL=https://archive.apache.org/dist/maven/maven-3/!MAVEN_VERSION!/binaries/apache-maven-!MAVEN_VERSION!-bin.zip"
set "MAVEN_ZIP=%TEMP%\apache-maven-!MAVEN_VERSION!-bin.zip"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $url='!MAVEN_URL!'; $zip='!MAVEN_ZIP!'; $root=Join-Path $env:ProgramData 'Apache\Maven'; $home=Join-Path $root 'apache-maven-!MAVEN_VERSION!'; New-Item -ItemType Directory -Force -Path $root ^| Out-Null; Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $zip; $expected=(Invoke-WebRequest -UseBasicParsing -Uri ($url+'.sha512')).Content.Trim().Split()[0].ToLower(); $actual=(Get-FileHash -LiteralPath $zip -Algorithm SHA512).Hash.ToLower(); if($actual -ne $expected){throw 'Checksum Maven invalide.'}; if(Test-Path $home){Remove-Item -LiteralPath $home -Recurse -Force}; Expand-Archive -LiteralPath $zip -DestinationPath $root -Force; Remove-Item -LiteralPath $zip -Force"
if errorlevel 1 (
    echo   !NO! Echec de l'installation de Maven.
    exit /b 1
)
exit /b 0

:install_winget
set "PKG=%~1"
set "LABEL=%~2"
echo        Installation de !LABEL! via winget...
winget install --id !PKG! -e --source winget --accept-package-agreements --accept-source-agreements --silent
if errorlevel 1 (
    echo   !NO! Echec de l'installation de !LABEL!.
    exit /b 1
)
echo   !OK! !LABEL! installe
exit /b 0

:refresh_path
for /f "usebackq delims=" %%p in (`powershell -NoProfile -Command "[Environment]::GetEnvironmentVariable('Path','Machine') + ';' + [Environment]::GetEnvironmentVariable('Path','User')"`) do set "PATH=%%p"
exit /b 0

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
)
exit /b 0

:try_jdk
if defined JDK_OK exit /b 0
set "JDK_CAND="
for %%x in ("%~1") do set "JDK_CAND=%%~fx"
if not defined JDK_CAND exit /b 0
if not exist "%JDK_CAND%\bin\java.exe" exit /b 0
"%JDK_CAND%\bin\java.exe" -version 2>&1 | findstr /r /c:"version \"2[1-9]" /c:"version \"[3-9][0-9]" >nul
if errorlevel 1 exit /b 0
set "JDK_OK=%JDK_CAND%"
exit /b 0

:failure
echo.
echo  !TITLE!--------------------------------------------------------------------------!RESET!
echo   !NO! Le projet n'a pas ete lance.
echo        Corrigez l'erreur ci-dessus puis relancez DEMARRER.bat.
echo  !TITLE!--------------------------------------------------------------------------!RESET!
echo.
pause
exit /b 1
