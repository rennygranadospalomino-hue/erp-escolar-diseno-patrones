@echo off
REM Crea la base premium_erp_colegio en MySQL (localhost:3306, usuario root).
REM Requisito: MySQL iniciado (Laragon: Iniciar Todo).
REM Uso: doble clic, o:  crear_bd.bat TU_PASSWORD   (sin argumento = password vacio)
setlocal
set MYSQL_EXE=
for /d %%D in ("C:\laragon\bin\mysql\*") do if exist "%%D\bin\mysql.exe" set MYSQL_EXE=%%D\bin\mysql.exe
if "%MYSQL_EXE%"=="" (
  where mysql >nul 2>nul && set MYSQL_EXE=mysql
)
if "%MYSQL_EXE%"=="" (
  echo ERROR: no se encontro mysql.exe. Revise C:\laragon\bin\mysql o agregue mysql al PATH.
  if not defined NOPAUSE pause
  exit /b 1
)
echo Usando: %MYSQL_EXE%
set PASSARG=
if not "%~1"=="" set PASSARG=-p%~1
"%MYSQL_EXE%" --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u root %PASSARG% < "%~dp0database\001_crear_base_datos.sql"
if errorlevel 1 (echo ERROR: no se pudo crear la base. Inicie MySQL y revise la contrasena.) else (echo OK: base premium_erp_colegio lista.)
if not defined NOPAUSE pause
