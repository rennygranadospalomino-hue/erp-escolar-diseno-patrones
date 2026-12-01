@echo off
REM Inicia la API (http://localhost:5090). Requisitos: JDK 25 y MySQL iniciado.
REM Maven se descarga solo la primera vez en la carpeta tools\ (no hay que instalarlo).
REM Si root tiene contrasena:  iniciar_api.bat TU_PASSWORD
REM NOTA: no usar bloques con parentesis que expandan %PATH% (contiene "Program Files (x86)").
setlocal
REM Clave para cifrar las credenciales SUNAT en la BD (en produccion defina una propia y no la cambie).
if not defined ERP_CRYPTO_KEY set "ERP_CRYPTO_KEY=clave-local-de-desarrollo-no-usar-en-produccion"
REM Para probar la facturacion electronica SIN SUNAT:  set FACTURACION_SIMULADO=true  (antes de iniciar_api.bat)
set "MAVEN_VER=3.9.11"
set "BASE=%~dp0"
set "MVN_HOME=%BASE%tools\apache-maven-%MAVEN_VER%"
if not "%~1"=="" set "MYSQL_PASSWORD=%~1"

echo === Verificando Java ===
where java >nul 2>nul
if not errorlevel 1 goto java_ok
if not defined JAVA_HOME for /d %%D in ("C:\Program Files\Java\jdk-25*") do set "JAVA_HOME=%%D"
if not defined JAVA_HOME goto sin_java
set "PATH=%JAVA_HOME%\bin;%PATH%"
:java_ok
where java >nul 2>nul
if errorlevel 1 goto sin_java
java -version
goto maven

:sin_java
echo ERROR: no se encontro Java. Instale JDK 25 o defina JAVA_HOME.
goto fin

:maven
echo.
echo === Verificando Maven ===
where mvn >nul 2>nul
if not errorlevel 1 goto maven_ok
if exist "%MVN_HOME%\bin\mvn.cmd" goto maven_local

echo Maven no esta instalado. Descargando Maven %MAVEN_VER% - una sola vez, unos 9 MB...
if not exist "%BASE%tools" mkdir "%BASE%tools"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; [Net.ServicePointManager]::SecurityProtocol=[Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -UseBasicParsing -Uri 'https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/%MAVEN_VER%/apache-maven-%MAVEN_VER%-bin.zip' -OutFile '%BASE%tools\maven.zip'; Expand-Archive -Force -Path '%BASE%tools\maven.zip' -DestinationPath '%BASE%tools'; Remove-Item '%BASE%tools\maven.zip'"
if exist "%MVN_HOME%\bin\mvn.cmd" goto maven_local
echo ERROR: no se pudo descargar Maven. Revise su conexion a internet.
echo Alternativa: descargue apache-maven-%MAVEN_VER%-bin.zip de https://maven.apache.org/download.cgi y extraigalo en la carpeta tools\
goto fin

:maven_local
set "PATH=%MVN_HOME%\bin;%PATH%"

:maven_ok
call mvn -v

echo.
echo === Iniciando API en http://localhost:5090 ===
echo La primera vez descarga dependencias y puede tardar unos minutos.
REM Abre el navegador solo cuando la API ya responde (espera hasta 3 minutos)
start "" /min powershell -NoProfile -WindowStyle Hidden -Command "for($i=0;$i -lt 90;$i++){try{$c=New-Object Net.Sockets.TcpClient;$c.Connect('localhost',5090);$c.Close();Start-Process 'http://localhost:5090';break}catch{Start-Sleep 2}}"
cd /d "%BASE%backend"
echo Registro guardado en api.log
powershell -NoProfile -Command "cmd /c 'mvn spring-boot:run 2>&1' | Tee-Object -FilePath '%BASE%api.log'"
echo.
echo La API se detuvo. Revise los mensajes de arriba.

:fin
echo.
pause
