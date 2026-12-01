# Crea un colegio de DEMOSTRACION con datos para ver el sistema funcionando.
# La API debe estar arrancada. Uso:
#   powershell -ExecutionPolicy Bypass -File .\crear_demo.ps1 -SuperPassword "MiClaveNueva123"
param(
  [Parameter(Mandatory=$true)][string]$SuperPassword,
  [string]$SuperUser = "superadmin",
  [string]$Base = "http://127.0.0.1:5090/api/v1"
)
$ErrorActionPreference = "Stop"

function Api($method, $path, $body, $token) {
  $h = @{}
  if ($token) { $h["Authorization"] = "Bearer $token" }
  $p = @{ Method = $method; Uri = "$Base$path"; Headers = $h; ContentType = "application/json; charset=utf-8" }
  if ($body) { $p.Body = [System.Text.Encoding]::UTF8.GetBytes(($body | ConvertTo-Json -Depth 8)) }
  try { $r = Invoke-RestMethod @p; $r }
  catch { if ($_.ErrorDetails) { Write-Host "  [servidor: $method $path -> $($_.ErrorDetails.Message)]" -ForegroundColor Yellow }; throw }
}

Write-Host "Creando colegio de demostracion..."
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
try {
  $null = Api POST "/empresas" @{ ruc = "20999999991"; razonSocial = "Colegio Demo Premium S.A.C."; adminUsername = "admin.demo"; adminEmail = "admin.demo@premium.pe"; adminPassword = "Demo12345"; adminNombres = "Carla"; adminApellidos = "Directora" } $t
} catch {
  Write-Host "El colegio demo ya existe. Puede ingresar con admin.demo / Demo12345" -ForegroundColor Yellow
  exit 0
}
$a = (Api POST "/auth/login" @{ username = "admin.demo"; password = "Demo12345" } $null).accessToken

Write-Host "- usuarios"
$null = Api POST "/usuarios" @{ username = "secretaria.demo"; email = "secretaria.demo@premium.pe"; password = "Demo12345"; nombres = "Rosa"; apellidos = "Secretaria"; roles = @("SECRETARIA") } $a
$null = Api POST "/usuarios" @{ username = "tesoreria.demo"; email = "tesoreria.demo@premium.pe"; password = "Demo12345"; nombres = "Luis"; apellidos = "Tesorero"; roles = @("TESORERIA") } $a

Write-Host "- estructura academica (plantilla Peru)"
$null = Api POST "/academico/plantilla-peru" $null $a
$anio = Api POST "/academico/anios" @{ anio = 2026; nombre = "Anio escolar 2026"; fechaInicio = "2026-03-16"; fechaFin = "2026-12-18" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$suc = @(Api GET "/sucursales" $null $a)[0]
$grados = @(Api GET "/academico/grados" $null $a)
$g1p = @($grados | Where-Object { $_.nivel -eq "Primaria" })[0]
$g2p = @($grados | Where-Object { $_.nivel -eq "Primaria" })[1]
$g1s = @($grados | Where-Object { $_.nivel -eq "Secundaria" })[0]
$secs = @()
foreach ($def in @(@($g1p, "A", "MANANA"), @($g1p, "B", "MANANA"), @($g2p, "A", "MANANA"), @($g1s, "A", "TARDE"))) {
  $secs += Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $def[0].id; nombre = $def[1]; capacidad = 6; turno = $def[2] } $a
}

Write-Host "- alumnos y matriculas"
$nombres = @(
  @("Sofia","Quispe","Mamani","F"), @("Mateo","Flores","Huaman","M"), @("Valentina","Ramos","Condori","F"), @("Santiago","Torres","Vargas","M"),
  @("Camila","Rojas","Salazar","F"), @("Diego","Castillo","Paredes","M"), @("Lucia","Mendoza","Rios","F"), @("Gabriel","Chavez","Soto","M"),
  @("Isabella","Vega","Navarro","F"), @("Adrian","Cruz","Medina","M"), @("Renata","Silva","Campos","F"), @("Thiago","Ortiz","Leon","M"),
  @("Mia","Delgado","Prado","F"), @("Joaquin","Reyes","Aguilar","M"), @("Antonella","Gomez","Lazo","F"), @("Sebastian","Diaz","Luna","M"))
$ids = @()
for ($i = 0; $i -lt $nombres.Count; $i++) {
  $n = $nombres[$i]
  $al = Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = ("7{0:D7}" -f (1000 + $i)); nombres = $n[0]; apellidoPaterno = $n[1]; apellidoMaterno = $n[2]; fechaNacimiento = ("{0}-0{1}-1{2}" -f (2014 + ($i % 4)), (1 + ($i % 9)), ($i % 9)); sexo = $n[3]; telefono = ("9870{0:D5}" -f (10000 + $i)) } $a
  $ids += $al.id
  $sec = $secs[$i % $secs.Count]
  $null = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al.id; seccionId = $sec.id } $a
}
# dos alumnos sin matricular, para probar la matricula desde la pantalla
foreach ($n in @(@("Nicolas","Bravo","Teran","M"), @("Fernanda","Acosta","Pinto","F"))) {
  $null = Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = ("6{0:D7}" -f (Get-Random -Minimum 1000000 -Maximum 9999999)); nombres = $n[0]; apellidoPaterno = $n[1]; apellidoMaterno = $n[2]; fechaNacimiento = "2016-05-12"; sexo = $n[3] } $a
}

Write-Host "- conceptos y cuotas"
$cm = Api POST "/finanzas/conceptos" @{ codigo = "MAT"; nombre = "Matricula"; tipo = "MATRICULA"; montoDefecto = 250 } $a
$cp = Api POST "/finanzas/conceptos" @{ codigo = "PEN"; nombre = "Pension"; tipo = "PENSION"; montoDefecto = 350 } $a
$null = Api POST "/finanzas/conceptos" @{ codigo = "MAT-ACT"; nombre = "Actividades"; tipo = "OTRO"; montoDefecto = 40 } $a
$null = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio.id; conceptoId = $cm.id; cantidad = 1; primerVencimiento = "2026-03-10" } $a
$null = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio.id; conceptoId = $cp.id; cantidad = 10; primerVencimiento = "2026-03-31" } $a

Write-Host "- cobranza de ejemplo"
$c = (Api POST "/auth/login" @{ username = "tesoreria.demo"; password = "Demo12345" } $null).accessToken
$null = Api POST "/cobranza/caja/abrir" @{ sucursalId = $suc.id; montoInicial = 100 } $c
for ($i = 0; $i -lt $ids.Count; $i++) {
  $hoy = (Get-Date).ToString("yyyy-MM-dd")
  $cuotas = @(Api GET "/finanzas/cuotas?alumnoId=$($ids[$i])" $null $c)
  $vencidas = @($cuotas | Where-Object { $_.fechaVencimiento -lt $hoy -and ($_.estado -eq "PENDIENTE" -or $_.estado -eq "PARCIAL") })
  if ($i % 4 -eq 0) { continue }                       # morosos: no pagan nada
  if ($i % 4 -eq 1) { $sel = $vencidas; $medio = "YAPE" }       # al dia
  elseif ($i % 4 -eq 2) { $sel = $vencidas | Select-Object -First 4; $medio = "EFECTIVO" }  # atrasados
  else { $sel = $vencidas | Select-Object -First 7; $medio = "TRANSFERENCIA" }
  $sel = @($sel)
  if ($sel.Count -eq 0) { continue }
  $items = @($sel | ForEach-Object { @{ cuotaId = $_.id; monto = [decimal]$_.saldo } })
  $body = @{ alumnoId = $ids[$i]; medio = $medio; items = $items }
  if ($medio -ne "EFECTIVO") { $body.referencia = "Op " + (Get-Random -Minimum 100000 -Maximum 999999) }
  $null = Api POST "/cobranza/pagos" $body $c
}

Write-Host ""
Write-Host "LISTO. Abra http://localhost:5090 e ingrese con:" -ForegroundColor Green
Write-Host "  Director/Admin : admin.demo       / Demo12345"
Write-Host "  Secretaria     : secretaria.demo  / Demo12345"
Write-Host "  Tesoreria      : tesoreria.demo   / Demo12345  (tiene la caja abierta)"
