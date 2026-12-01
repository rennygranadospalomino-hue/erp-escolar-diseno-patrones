# Prueba de la Fase 9: reportes (JSON/Excel/PDF), reportes programados, tableros por rol,
# aislamiento entre colegios, cabeceras de seguridad y acceso a metricas.
# Reinicie la API antes (aplica la migracion V15).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase9.ps1 -SuperPassword "TU_CLAVE" [-ProbarLimite]
#   -ProbarLimite  ademas dispara el limite de intentos de ingreso (bloquea esta IP ~1 minuto).
param(
  [Parameter(Mandatory=$true)][string]$SuperPassword,
  [string]$SuperUser = "superadmin",
  [string]$Base = "http://127.0.0.1:5090/api/v1",
  [switch]$ProbarLimite
)
$ErrorActionPreference = "Stop"
$Raiz = $Base -replace "/api/v1$", ""

function Api($method, $path, $body, $token) {
  $h = @{}
  if ($token) { $h["Authorization"] = "Bearer $token" }
  $p = @{ Method = $method; Uri = "$Base$path"; Headers = $h; ContentType = "application/json" }
  if ($body) { $p.Body = ($body | ConvertTo-Json -Depth 8) }
  try { Invoke-RestMethod @p }
  catch {
    if (-not $script:esperando) {
      $msg = $_.ErrorDetails.Message
      if (-not $msg -and $_.Exception.Response) { try { $msg = (New-Object IO.StreamReader($_.Exception.Response.GetResponseStream())).ReadToEnd() } catch {} }
      Write-Host "  ERROR en $method $path -> $msg" -ForegroundColor Red
    }
    throw
  }
}
function Espera-Error($codigo, $bloque) {
  $script:esperando = $true
  try { & $bloque; Write-Host "  FALLA: se esperaba error $codigo" -ForegroundColor Red; $script:fallas++ }
  catch {
    $c = [int]$_.Exception.Response.StatusCode
    if ($c -eq $codigo) { Write-Host "  ok (error $codigo esperado)" -ForegroundColor Green }
    else { Write-Host "  FALLA: error $c, se esperaba $codigo" -ForegroundColor Red; $script:fallas++ }
  }
  finally { $script:esperando = $false }
}
function Ok($msg) { Write-Host "  ok, $msg" -ForegroundColor Green }
function Verifica($cond, $msg) {
  if ($cond) { Write-Host "  ok, $msg" -ForegroundColor Green } else { Write-Host "  FALLA: $msg" -ForegroundColor Red; $script:fallas++ }
}
# En PowerShell 5.1 una lista vacia o de un solo elemento llega de forma distinta: estas funciones la normalizan.
function L($x) { $r = @(); foreach ($i in $x) { $r += $i }; ,$r }
function N($x) { $n = 0; foreach ($i in $x) { if ($i -is [array]) { $n += $i.Count } else { $n++ } }; $n }
function NuevoAlumno($token, $nombre) {
  $dni = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
  (Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = $dni; nombres = $nombre; apellidoPaterno = "IA"; fechaNacimiento = "2018-04-04"; sexo = "F" } $token).id
}
function NuevoApoderado($token, $nombre, $alumnoId, $suf) {
  $dni = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
  $ap = Api POST "/apoderados" @{ tipoDoc = "DNI"; nroDoc = $dni; nombres = $nombre; apellidoPaterno = "Apoderado"; telefono = "9$((Get-Random -Minimum 10000000 -Maximum 99999999))"; email = "$($nombre.ToLower())$suf@test.pe" } $token
  $null = Api POST "/alumnos/$alumnoId/apoderados" @{ apoderadoId = $ap.id; parentesco = "MADRE"; esPrincipal = $true; esResponsablePago = $true } $token
  $ap.id
}
function NuevoUsuario($token, $user, $rol, $suf) {
  $null = Api POST "/usuarios" @{ username = "${user}_$suf"; email = "${user}_$suf@test.pe"; password = "Clave12345"; nombres = $user; apellidos = "Prueba"; roles = @($rol) } $token
  Api POST "/auth/login" @{ username = "${user}_$suf"; password = "Clave12345" } $null
}

# Descarga binaria: devuelve estado, tipo de contenido y bytes
function Descarga($path, $token) {
  $r = Invoke-WebRequest -UseBasicParsing -Uri "$Base$path" -Headers @{ Authorization = "Bearer $token" } -Method GET
  $ms = New-Object IO.MemoryStream
  $r.RawContentStream.CopyTo($ms)
  [pscustomobject]@{ Estado = [int]$r.StatusCode; Tipo = [string]$r.Headers["Content-Type"]; Bytes = $ms.ToArray() }
}
function Cnt($x) { if ($null -eq $x) { 0 } else { @($x).Count } }
function Cabecera($resp, $nombre) { [string]$resp.Headers[$nombre] }

$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999

Write-Host "1) Colegios de prueba"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$aId = (Api POST "/empresas" @{ ruc = "20$suf" + "0101"; razonSocial = "Colegio R $suf"; adminUsername = "adminR_$suf"; adminEmail = "adminR_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Rosa"; adminApellidos = "R"; planCodigo = "PRO" } $t).id
$bId = (Api POST "/empresas" @{ ruc = "20$suf" + "0102"; razonSocial = "Colegio Q $suf"; adminUsername = "adminQ_$suf"; adminEmail = "adminQ_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Quino"; adminApellidos = "Q"; planCodigo = "PRO" } $t).id
$a = (Api POST "/auth/login" @{ username = "adminR_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminQ_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/academico/plantilla-peru" $null $a
$null = Api POST "/academico/plantilla-peru" $null $b
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$anioB = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $b
$null = Api PATCH "/academico/anios/$($anioB.id)/estado?valor=ACTIVO" $null $b
$suc = (L (Api GET "/sucursales" $null $a))[0]
$g1 = (L (Api GET "/academico/grados" $null $a) | Where-Object { $_.nivel -eq "Primaria" })[0]
$sec = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 30; turno = "MANANA" } $a
foreach ($n in "Ana","Beto","Carla") { $al = NuevoAlumno $a $n; $null = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al; seccionId = $sec.id } $a }
Ok "dos colegios Pro; el primero con una seccion y 3 alumnos matriculados"

Write-Host "2) Catalogo y reportes en JSON"
$cat = L (Api GET "/reportes/catalogo" $null $a)
$ids = @($cat | ForEach-Object { $_.id })
Verifica (($ids -contains "nomina") -and ($ids -contains "deuda") -and ($ids -contains "cobranza") -and ($ids -contains "asistencia") -and ($ids -contains "matriculas")) "el catalogo trae los 5 reportes ($($ids -join ', '))"
$nom = Api GET "/reportes/nomina" $null $a
Verifica ((Cnt $nom.filas) -eq 3 -and (Cnt $nom.columnas) -ge 3) "la nomina tiene 3 filas y sus columnas"
$nomB = Api GET "/reportes/nomina" $null $b
Verifica ((Cnt $nomB.filas) -eq 0) "el otro colegio no ve alumnos ajenos (aislamiento)"
Espera-Error 404 { Api GET "/reportes/no_existe" $null $a }
Espera-Error 400 { Api GET "/reportes/nomina?formato=DOC" $null $a }

Write-Host "3) Exportar a Excel y PDF"
$x = Descarga "/reportes/nomina?formato=XLSX" $a
Verifica ($x.Estado -eq 200 -and $x.Tipo -like "*spreadsheetml*" -and $x.Bytes.Length -gt 500 -and $x.Bytes[0] -eq 0x50 -and $x.Bytes[1] -eq 0x4B) "XLSX valido ($($x.Bytes.Length) bytes, firma ZIP)"
$p = Descarga "/reportes/nomina?formato=PDF" $a
$cab = [Text.Encoding]::ASCII.GetString($p.Bytes, 0, 4)
Verifica ($p.Estado -eq 200 -and $p.Tipo -like "*pdf*" -and $cab -eq "%PDF") "PDF valido ($($p.Bytes.Length) bytes)"
$d = Descarga "/reportes/deuda?formato=XLSX" $a
Verifica ($d.Estado -eq 200 -and $d.Bytes.Length -gt 500) "el reporte de deuda exporta aunque no haya filas"

Write-Host "4) Permisos"
$doc = NuevoUsuario $a "prof" "DOCENTE" $suf
Espera-Error 403 { Api GET "/reportes/catalogo" $null $doc.accessToken }
Espera-Error 403 { Api GET "/reportes/nomina" $null $doc.accessToken }
Espera-Error 403 { Api GET "/dashboard/direccion" $null $doc.accessToken }
$fam = NuevoUsuario $a "padre" "APODERADO" $suf
Espera-Error 403 { Api GET "/reportes/nomina" $null $fam.accessToken }
Ok "docentes y familias no acceden a reportes ni al tablero de direccion"

Write-Host "5) Reportes programados"
Espera-Error 400 { Api POST "/reportes/programados" @{ reporte = "nomina"; formato = "XLSX"; frecuencia = "CADA_RATO" } $a }
Espera-Error 400 { Api POST "/reportes/programados" @{ reporte = "nomina"; formato = "XLSX"; frecuencia = "SEMANAL" } $a }
Espera-Error 400 { Api POST "/reportes/programados" @{ reporte = "nomina"; formato = "DOCX"; frecuencia = "DIARIA" } $a }
Espera-Error 404 { Api POST "/reportes/programados" @{ reporte = "inventado"; formato = "XLSX"; frecuencia = "DIARIA" } $a }
$pr = Api POST "/reportes/programados" @{ reporte = "nomina"; formato = "XLSX"; frecuencia = "SEMANAL"; dia = 1 } $a
$pr2 = Api POST "/reportes/programados" @{ reporte = "deuda"; formato = "PDF"; frecuencia = "DIARIA" } $a
$lp = L (Api GET "/reportes/programados" $null $a)
Verifica ($lp.Count -eq 2) "se crearon 2 reportes programados"
Verifica ((N (L (Api GET "/reportes/programados" $null $b))) -eq 0) "el otro colegio no ve los programados ajenos"
$ej = Api POST "/reportes/programados/$($pr.id)/ejecutar" $null $a
Verifica ($ej.ejecucionId -gt 0) "ejecucion inmediata genera un archivo"
$hist = L (Api GET "/reportes/ejecuciones" $null $a)
Verifica ($hist.Count -ge 1 -and $hist[0].filas -eq 3) "el historial registra la ejecucion con 3 filas"
$f = Descarga "/reportes/ejecuciones/$($ej.ejecucionId)/archivo" $a
Verifica ($f.Estado -eq 200 -and $f.Tipo -like "*spreadsheetml*" -and $f.Bytes.Length -gt 500) "se descarga el archivo guardado"
Espera-Error 404 { Descarga "/reportes/ejecuciones/$($ej.ejecucionId)/archivo" $b }
Espera-Error 404 { Api POST "/reportes/programados/$($pr.id)/ejecutar" $null $b }
$null = Api PATCH "/reportes/programados/$($pr2.id)/activo?valor=false" $null $a
$lp = L (Api GET "/reportes/programados" $null $a)
$off = $lp | Where-Object { $_.id -eq $pr2.id }
Verifica (-not $off.activo) "se puede pausar un reporte programado"

Write-Host "6) Tableros por rol"
$dir = Api GET "/dashboard/direccion" $null $a
$pr9 = @($dir.PSObject.Properties.Name)
Verifica (($pr9 -contains "matricula") -and ($pr9 -contains "asistencia7d") -and ($pr9 -contains "finanzas") -and $dir.matricula.matriculados -eq 3) "el tablero de direccion trae matricula (3 matriculados), asistencia y finanzas"
Verifica ([decimal]$dir.finanzas.deudaVencida -eq 0) "colegio sin deudas: deuda vencida 0"
$dd = Api GET "/dashboard/docente" $null $doc.accessToken
Verifica ($dd.cursos -ne $null -or $dd.seccionesSinAsistenciaHoy -ne $null) "el tablero del docente responde (sin cursos asignados)"
Espera-Error 403 { Api GET "/dashboard/docente" $null $fam.accessToken }

Write-Host "7) Seguridad HTTP"
$h = Invoke-WebRequest -UseBasicParsing -Uri "$Raiz/actuator/health" -Method GET
Verifica ($h.StatusCode -eq 200) "health abierto para el balanceador"
Verifica ((Cabecera $h "X-Frame-Options") -match "DENY") "X-Frame-Options: DENY"
Verifica ((Cabecera $h "Content-Security-Policy") -match "default-src") "Content-Security-Policy presente"
Verifica ((Cabecera $h "X-Content-Type-Options") -match "nosniff") "X-Content-Type-Options: nosniff"
Verifica ((Cabecera $h "Referrer-Policy") -ne "") "Referrer-Policy presente"
$cerrado = $true
foreach ($ruta in "/actuator/prometheus", "/actuator/env", "/actuator/beans") {
  try { $null = Invoke-WebRequest -UseBasicParsing -Uri "$Raiz$ruta" -Method GET; $cerrado = $false; Write-Host "  FALLA: $ruta responde sin token" -ForegroundColor Red }
  catch { $c = [int]$_.Exception.Response.StatusCode; if ($c -ne 401 -and $c -ne 403 -and $c -ne 404) { $cerrado = $false; Write-Host "  FALLA: $ruta -> $c" -ForegroundColor Red } }
}
Verifica $cerrado "prometheus, env y beans cerrados sin token"
try { $null = Invoke-WebRequest -UseBasicParsing -Uri "$Raiz/actuator/prometheus" -Headers @{ "X-Metrics-Token" = "token-incorrecto-123456" } -Method GET; Verifica $false "token de metricas incorrecto debe rechazarse" }
catch { Verifica ([int]$_.Exception.Response.StatusCode -in 401,403) "token de metricas incorrecto rechazado" }
$err = $null
try { $null = Invoke-WebRequest -UseBasicParsing -Uri "$Base/alumnos" -Method GET } catch { $err = $_ }
Verifica ($err -and [int]$err.Exception.Response.StatusCode -in 401,403) "API sin sesion rechazada"

if ($ProbarLimite) {
  Write-Host "8) Limite de intentos de ingreso (puede bloquear esta IP un minuto)"
  $bloqueado = $false
  foreach ($i in 1..80) {
    try { $null = Invoke-WebRequest -UseBasicParsing -Uri "$Base/auth/login" -Method POST -ContentType "application/json" -Body '{"username":"nadie_limite","password":"mala"}' }
    catch { if ([int]$_.Exception.Response.StatusCode -eq 429) { $bloqueado = $true; break } }
  }
  Verifica $bloqueado "tras muchos intentos la API responde 429"
  Write-Host "  espere 1 minuto antes de volver a ingresar" -ForegroundColor Yellow
}

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 9" -ForegroundColor Green } else { Write-Host "$($script:fallas) FALLAS" -ForegroundColor Red; exit 1 }
