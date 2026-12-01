@echo off
REM Borra el usuario superadmin para que la API lo vuelva a crear al arrancar.
REM Uso: resetear_superadmin.bat [PASSWORD_MYSQL]   (sin argumento = password vacio)
REM Luego, ANTES de iniciar la API, definir la nueva clave:
REM   cmd:         set SEED_ADMIN_PASSWORD=MiClaveNueva123  y despues iniciar_api.bat
REM   PowerShell:  $env:SEED_ADMIN_PASSWORD="MiClaveNueva123"  y despues .\iniciar_api.bat
setlocal
set MYSQL_EXE=
for /d %%D in ("C:\laragon\bin\mysql\*") do if exist "%%D\bin\mysql.exe" set MYSQL_EXE=%%D\bin\mysql.exe
if "%MYSQL_EXE%"=="" where mysql >nul 2>nul && set MYSQL_EXE=mysql
if "%MYSQL_EXE%"=="" goto sin_mysql
set PASSARG=
if not "%~1"=="" set PASSARG=-p%~1
"%MYSQL_EXE%" -h 127.0.0.1 -P 3306 -u root %PASSARG% premium_erp_colegio -e "DELETE FROM refresh_token WHERE usuario_id IN (SELECT id FROM usuario WHERE empresa_id IS NULL); DELETE FROM usuario_rol WHERE usuario_id IN (SELECT id FROM usuario WHERE empresa_id IS NULL); DELETE FROM usuario WHERE empresa_id IS NULL; SELECT ROW_COUNT() AS superadmins_borrados;"
if errorlevel 1 goto fallo
echo.
echo OK. Defina SEED_ADMIN_PASSWORD y reinicie la API para crear el superadmin de nuevo.
goto fin
:sin_mysql
echo ERROR: no se encontro mysql.exe.
goto fin
:fallo
echo ERROR: no se pudo ejecutar. Revise que MySQL este iniciado y la contrasena.
:fin
echo.
pause
