# Prueba de la Fase 2C: horarios (sin choques), libreta en PDF e importacion de alumnos desde Excel.
# Reinicie la API antes (aplica la migracion V8 y carga OpenPDF/POI).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase2c.ps1 -SuperPassword "TU_CLAVE"
param(
  [Parameter(Mandatory=$true)][string]$SuperPassword,
  [string]$SuperUser = "superadmin",
  [string]$Base = "http://127.0.0.1:5090/api/v1"
)
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Net.Http

function Api($method, $path, $body, $token) {
  $h = @{}
  if ($token) { $h["Authorization"] = "Bearer $token" }
  $p = @{ Method = $method; Uri = "$Base$path"; Headers = $h; ContentType = "application/json" }
  if ($body) { $p.Body = ($body | ConvertTo-Json -Depth 8) }
  Invoke-RestMethod @p
}
function Espera-Error($codigo, $bloque) {
  try { & $bloque; Write-Host "  FALLA: se esperaba error $codigo" -ForegroundColor Red; $script:fallas++ }
  catch {
    $c = [int]$_.Exception.Response.StatusCode
    if ($c -eq $codigo) { Write-Host "  ok (error $codigo esperado)" -ForegroundColor Green }
    else { Write-Host "  FALLA: error $c, se esperaba $codigo" -ForegroundColor Red; $script:fallas++ }
  }
}
function Ok($msg) { Write-Host "  ok, $msg" -ForegroundColor Green }
function Verifica($cond, $msg) {
  if ($cond) { Write-Host "  ok, $msg" -ForegroundColor Green } else { Write-Host "  FALLA: $msg" -ForegroundColor Red; $script:fallas++ }
}
function Descarga($path, $token, $destino) {
  Invoke-WebRequest -Uri "$Base$path" -Headers @{ Authorization = "Bearer $token" } -OutFile $destino -UseBasicParsing
}
function SubeExcel($path, $archivo, $token) {
  $cli = New-Object System.Net.Http.HttpClient
  $cli.DefaultRequestHeaders.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", $token)
  $mp = New-Object System.Net.Http.MultipartFormDataContent
  $bytes = [System.IO.File]::ReadAllBytes($archivo)
  $parte = New-Object System.Net.Http.ByteArrayContent(,$bytes)
  $mp.Add($parte, "archivo", [System.IO.Path]::GetFileName($archivo))
  $resp = $cli.PostAsync("$Base$path", $mp).Result
  $txt = $resp.Content.ReadAsStringAsync().Result
  if (-not $resp.IsSuccessStatusCode) { throw "HTTP $([int]$resp.StatusCode): $txt" }
  $txt | ConvertFrom-Json
}
$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999
$tmp = Join-Path $env:TEMP "erp_fase2c"
New-Item -ItemType Directory -Force -Path $tmp | Out-Null

Write-Host "1) Preparar colegios, estructura y docentes"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0031"; razonSocial = "Colegio E $suf"; adminUsername = "adminE_$suf"; adminEmail = "adminE_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Eva"; adminApellidos = "E" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0032"; razonSocial = "Colegio F $suf"; adminUsername = "adminF_$suf"; adminEmail = "adminF_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Fito"; adminApellidos = "F" } $t
$a = (Api POST "/auth/login" @{ username = "adminE_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminF_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/academico/plantilla-peru" $null $a
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$suc = (Api GET "/sucursales" $null $a)[0]
$g1 = (Api GET "/academico/grados" $null $a | Where-Object { $_.nivel -eq "Primaria" })[0]
$secA = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 30; turno = "MANANA" } $a
$secB = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "B"; capacidad = 30; turno = "MANANA" } $a
$mat = Api POST "/academico/cursos" @{ codigo = "MAT"; nombre = "Matematica" } $a
$com = Api POST "/academico/cursos" @{ codigo = "COM"; nombre = "Comunicacion" } $a
$null = Api POST "/academico/periodos" @{ anioEscolarId = $anio.id; nombre = "Bimestre 1"; orden = 1; fechaInicio = "2027-03-15"; fechaFin = "2027-05-15" } $a
$null = Api POST "/usuarios" @{ username = "doc_$suf"; email = "doc_$suf@test.pe"; password = "Clave12345"; nombres = "Dora"; apellidos = "Uno"; roles = @("DOCENTE") } $a
$doc = Api POST "/auth/login" @{ username = "doc_$suf"; password = "Clave12345" } $null
$asMatA = Api POST "/academico/asignaciones" @{ seccionId = $secA.id; cursoId = $mat.id; docenteUsuarioId = $doc.user.id } $a
$asComA = Api POST "/academico/asignaciones" @{ seccionId = $secA.id; cursoId = $com.id } $a
$asMatB = Api POST "/academico/asignaciones" @{ seccionId = $secB.id; cursoId = $mat.id; docenteUsuarioId = $doc.user.id } $a
Ok "estructura lista"

Write-Host "2) Horarios y choques"
$h1 = Api POST "/academico/horarios" @{ asignacionId = $asMatA.id; diaSemana = 1; horaInicio = "08:00"; horaFin = "08:45"; aula = "101" } $a
Ok "horario creado (id $($h1.id))"
Espera-Error 409 { Api POST "/academico/horarios" @{ asignacionId = $asComA.id; diaSemana = 1; horaInicio = "08:30"; horaFin = "09:15" } $a }
Espera-Error 409 { Api POST "/academico/horarios" @{ asignacionId = $asMatB.id; diaSemana = 1; horaInicio = "08:15"; horaFin = "09:00" } $a }
Espera-Error 400 { Api POST "/academico/horarios" @{ asignacionId = $asComA.id; diaSemana = 8; horaInicio = "08:00"; horaFin = "08:45" } $a }
Espera-Error 400 { Api POST "/academico/horarios" @{ asignacionId = $asComA.id; diaSemana = 2; horaInicio = "09:00"; horaFin = "08:00" } $a }
$null = Api POST "/academico/horarios" @{ asignacionId = $asComA.id; diaSemana = 1; horaInicio = "08:45"; horaFin = "09:30" } $a
$null = Api POST "/academico/horarios" @{ asignacionId = $asMatB.id; diaSemana = 1; horaInicio = "09:30"; horaFin = "10:15" } $a
$hs = Api GET "/academico/horarios?seccionId=$($secA.id)" $null $a
Verifica ($hs.Count -eq 2) "la seccion A tiene $($hs.Count) clases (esperado 2)"
$mios = Api GET "/academico/horarios/mios" $null $doc.accessToken
Verifica ($mios.Count -eq 2) "el docente ve sus $($mios.Count) clases (esperado 2: una en A y otra en B)"
Espera-Error 403 { Api POST "/academico/horarios" @{ asignacionId = $asComA.id; diaSemana = 3; horaInicio = "08:00"; horaFin = "08:45" } $doc.accessToken }
$null = Api DELETE "/academico/horarios/$($h1.id)" $null $a
$hs = Api GET "/academico/horarios?seccionId=$($secA.id)" $null $a
Verifica ($hs.Count -eq 1) "tras quitar una clase quedan $($hs.Count)"
Espera-Error 404 { Api DELETE "/academico/horarios/$($h1.id)" $null $b }
$vacioF = Api GET "/academico/horarios" $null $b
Verifica ($vacioF.Count -eq 0) "el colegio F no ve horarios ajenos"

Write-Host "3) Libreta en PDF"
$dni = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
$al = (Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = $dni; nombres = "Luz"; apellidoPaterno = "Prueba"; fechaNacimiento = "2018-04-04"; sexo = "F" } $a).id
$m = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al; seccionId = $secA.id } $a
$pdf = Join-Path $tmp "libreta.pdf"
Descarga "/notas/libreta/$($m.id)/pdf" $a $pdf
$cab = [System.Text.Encoding]::ASCII.GetString([System.IO.File]::ReadAllBytes($pdf), 0, 5)
Verifica ($cab -eq "%PDF-") "el archivo descargado es un PDF ($((Get-Item $pdf).Length) bytes)"
Espera-Error 404 { Descarga "/notas/libreta/$($m.id)/pdf" $b (Join-Path $tmp "x.pdf") }

Write-Host "4) Importacion de alumnos desde Excel"
$xlsx = Join-Path $tmp "plantilla.xlsx"
Descarga "/alumnos/importar/plantilla" $a $xlsx
Verifica ((Get-Item $xlsx).Length -gt 1000) "plantilla descargada"
$antes = (Api GET "/alumnos?limite=500" $null $a).Count
$r = SubeExcel "/alumnos/importar?soloValidar=true" $xlsx $a
Verifica ($r.filas -eq 1 -and $r.creados -eq 1 -and $r.errores.Count -eq 0) "validacion: $($r.filas) fila, $($r.creados) valida, $($r.errores.Count) errores"
$despues = (Api GET "/alumnos?limite=500" $null $a).Count
Verifica ($antes -eq $despues) "solo validar no guardo nada"
$r = SubeExcel "/alumnos/importar" $xlsx $a
Verifica ($r.creados -eq 1) "importacion real creo $($r.creados) alumno"
$r = SubeExcel "/alumnos/importar" $xlsx $a
Verifica ($r.creados -eq 0 -and $r.omitidos -eq 1) "segunda importacion omite el duplicado ($($r.omitidos))"
$enF = Api GET "/alumnos?limite=500" $null $b
Verifica ($enF.Count -eq 0) "el colegio F no recibio alumnos del colegio E"

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 2C funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
