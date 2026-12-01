# Prueba de la Fase 10: importacion de alumnos con apoderados (migracion del piloto), cambio de la propia clave,
# endpoint de autorizacion de certificados (TLS) y datos de configuracion que usa la pantalla Configuracion.
# Reinicie la API antes (la importacion con apoderados es codigo nuevo).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase10.ps1 -SuperPassword "TU_CLAVE"
param(
  [Parameter(Mandatory=$true)][string]$SuperPassword,
  [string]$SuperUser = "superadmin",
  [string]$Base = "http://127.0.0.1:5090/api/v1"
)
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Net.Http
Add-Type -AssemblyName System.IO.Compression.FileSystem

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

# Descarga la plantilla y la guarda en una ruta temporal
function BajaPlantilla($token, $ruta) {
  Invoke-WebRequest -UseBasicParsing -Uri "$Base/alumnos/importar/plantilla" -Headers @{ Authorization = "Bearer $token" } -OutFile $ruta
}
# Sube un .xlsx por multipart y devuelve el JSON
function SubeExcel($token, $ruta, $soloValidar) {
  $cli = New-Object System.Net.Http.HttpClient
  $cli.DefaultRequestHeaders.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", $token)
  $mp = New-Object System.Net.Http.MultipartFormDataContent
  $bytes = [IO.File]::ReadAllBytes($ruta)
  $parte = New-Object System.Net.Http.ByteArrayContent(,$bytes)
  $parte.Headers.ContentType = [System.Net.Http.Headers.MediaTypeHeaderValue]::Parse("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
  $mp.Add($parte, "archivo", "alumnos.xlsx")
  $sv = if ($soloValidar) { "true" } else { "false" }
  $resp = $cli.PostAsync("$Base/alumnos/importar?soloValidar=$sv", $mp).Result
  $txt = $resp.Content.ReadAsStringAsync().Result
  if (-not $resp.IsSuccessStatusCode) { throw "HTTP $([int]$resp.StatusCode): $txt" }
  $txt | ConvertFrom-Json
}

$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999
$tmp = Join-Path $env:TEMP "plantilla_fase10_$suf.xlsx"

Write-Host "1) Colegio de prueba"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0111"; razonSocial = "Colegio M $suf"; adminUsername = "adminM_$suf"; adminEmail = "adminM_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Mara"; adminApellidos = "M"; planCodigo = "PRO" } $t
$a = (Api POST "/auth/login" @{ username = "adminM_$suf"; password = "Clave12345" } $null).accessToken
Ok "colegio creado"

Write-Host "2) Datos que usa la pantalla Configuracion"
$null = Api POST "/academico/plantilla-peru" $null $a
$roles = L (Api GET "/roles" $null $a)
Verifica (($roles | Where-Object { $_.codigo -eq "DOCENTE" }) -and -not ($roles | Where-Object { $_.codigo -eq "SUPERADMIN" })) "el administrador ve los roles asignables (sin SUPERADMIN)"
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$per = Api POST "/academico/periodos" @{ anioEscolarId = $anio.id; nombre = "Bimestre 1"; orden = 1; fechaInicio = "2027-03-15"; fechaFin = "2027-05-15" } $a
$null = Api PATCH "/academico/periodos/$($per.id)/estado?valor=CERRADO" $null $a
$null = Api PATCH "/academico/periodos/$($per.id)/estado?valor=ABIERTO" $null $a
Ok "anio, periodo, cierre y reapertura de periodo"
$suc = (L (Api GET "/sucursales" $null $a))[0]
$g1 = (L (Api GET "/academico/grados" $null $a) | Where-Object { $_.nivel -eq "Primaria" })[0]
$sec = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 30; turno = "MANANA" } $a
$null = Api PUT "/academico/secciones/$($sec.id)" @{ capacidad = 25; turno = "TARDE" } $a
$secs = L (Api GET "/academico/secciones?anioId=$($anio.id)" $null $a)
Verifica ($secs.Count -eq 1 -and $secs[0].capacidad -eq 25 -and $secs[0].turno -eq "TARDE") "seccion creada y editada"
$curso = Api POST "/academico/cursos" @{ codigo = "MAT"; nombre = "Matematica" } $a
$prof = Api POST "/usuarios" @{ username = "prof_$suf"; email = "prof_$suf@test.pe"; password = "Clave12345"; nombres = "Pedro"; apellidos = "Docente"; roles = @("DOCENTE") } $a
$asig = Api POST "/academico/asignaciones" @{ seccionId = $sec.id; cursoId = $curso.id; docenteUsuarioId = $prof.id } $a
$as = L (Api GET "/academico/asignaciones?seccionId=$($sec.id)" $null $a)
Verifica ($as.Count -eq 1 -and $as[0].docenteUsuarioId -eq $prof.id) "curso asignado a la seccion con su docente"
$null = Api PUT "/academico/asignaciones/$($asig.id)/docente" @{ docenteUsuarioId = $null } $a
$null = Api PUT "/usuarios/$($prof.id)" @{ email = "prof_$suf@test.pe"; nombres = "Pedro"; apellidos = "Docente"; roles = @("DOCENTE","SECRETARIA"); sucursalIds = @() } $a
$u = Api GET "/usuarios/$($prof.id)" $null $a
Verifica ($u.roles.Count -eq 2) "usuario editado con 2 roles"
$null = Api POST "/usuarios/$($prof.id)/reset-password" @{ password = "OtraClave123" } $a
$lg = Api POST "/auth/login" @{ username = "prof_$suf"; password = "OtraClave123" } $null
Verifica ($lg.accessToken) "restablecer clave: el usuario ingresa con la nueva"

Write-Host "3) Cambiar la propia contrasena"
$tp = $lg.accessToken
Espera-Error 400 { Api POST "/auth/cambiar-password" @{ actual = "incorrecta"; nueva = "NuevaClave123" } $tp }
$null = Api POST "/auth/cambiar-password" @{ actual = "OtraClave123"; nueva = "NuevaClave123" } $tp
Espera-Error 401 { Api POST "/auth/login" @{ username = "prof_$suf"; password = "OtraClave123" } $null }
$lg2 = Api POST "/auth/login" @{ username = "prof_$suf"; password = "NuevaClave123" } $null
Verifica ($lg2.accessToken) "la clave anterior deja de servir y la nueva funciona"

Write-Host "4) Importar alumnos con apoderados desde Excel"
BajaPlantilla $a $tmp
$zip = [IO.Compression.ZipFile]::OpenRead($tmp)
$ss = $zip.Entries | Where-Object { $_.FullName -like "xl/sharedStrings.xml" }
$rd = New-Object IO.StreamReader($ss.Open()); $xml = $rd.ReadToEnd(); $rd.Close(); $zip.Dispose()
Verifica (($xml -match "apoderado_nro_doc") -and ($xml -match "parentesco")) "la plantilla trae las columnas del apoderado"
$v = SubeExcel $a $tmp $true
Verifica ($v.filas -eq 1 -and $v.creados -eq 1 -and $v.apoderadosVinculados -eq 1 -and $v.errores.Count -eq 0 -and $v.soloValidacion) "validar: 1 fila valida con apoderado, sin guardar"
$nAntes = (L (Api GET "/alumnos?limite=100" $null $a)).Count
Verifica ($nAntes -eq 0) "validar no guardo nada"
$r = SubeExcel $a $tmp $false
Verifica ($r.creados -eq 1 -and $r.apoderadosVinculados -eq 1) "importar: 1 alumno con su apoderado"
$al = (L (Api GET "/alumnos?limite=100" $null $a))[0]
$det = Api GET "/alumnos/$($al.id)" $null $a
Verifica ($det.apoderados.Count -eq 1 -and $det.apoderados[0].parentesco -eq "MADRE" -and $det.apoderados[0].esPrincipal) "el apoderado quedo vinculado como MADRE y principal"
$r2 = SubeExcel $a $tmp $false
Verifica ($r2.creados -eq 0 -and $r2.omitidos -eq 1) "repetir la carga es seguro: el alumno existente se omite"
Remove-Item $tmp -ErrorAction SilentlyContinue

Write-Host "5) Autorizacion de certificados (TLS bajo demanda)"
$raiz = $Base -replace "/api/v1$", ""
$c = 0
try { $null = Invoke-WebRequest -UseBasicParsing -Uri "$Base/public/tls-permitido?domain=cualquiera.example.com" -Method GET; $c = 200 } catch { $c = [int]$_.Exception.Response.StatusCode }
Verifica ($c -eq 404) "sin DOMINIO_BASE configurado, ningun dominio recibe certificado (404)"

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 10" -ForegroundColor Green } else { Write-Host "$($script:fallas) FALLAS" -ForegroundColor Red; exit 1 }
