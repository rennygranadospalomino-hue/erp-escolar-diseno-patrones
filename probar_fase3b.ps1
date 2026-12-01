# Prueba de la Fase 3B: mora e intereses, proveedores, cuentas por pagar, bancos y conciliacion.
# Reinicie la API antes (aplica la migracion V9).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase3b.ps1 -SuperPassword "TU_CLAVE"
param(
  [Parameter(Mandatory=$true)][string]$SuperPassword,
  [string]$SuperUser = "superadmin",
  [string]$Base = "http://127.0.0.1:5090/api/v1"
)
$ErrorActionPreference = "Stop"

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
$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999

Write-Host "1) Preparar colegios y alumno con cuota vencida"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0041"; razonSocial = "Colegio G $suf"; adminUsername = "adminG_$suf"; adminEmail = "adminG_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Gina"; adminApellidos = "G" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0042"; razonSocial = "Colegio H $suf"; adminUsername = "adminH_$suf"; adminEmail = "adminH_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Hugo"; adminApellidos = "H" } $t
$a = (Api POST "/auth/login" @{ username = "adminG_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminH_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/academico/plantilla-peru" $null $a
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$suc = (Api GET "/sucursales" $null $a)[0]
$g1 = (Api GET "/academico/grados" $null $a | Where-Object { $_.nivel -eq "Primaria" })[0]
$sec = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 30; turno = "MANANA" } $a
$dni = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
$al = (Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = $dni; nombres = "Mora"; apellidoPaterno = "Prueba"; fechaNacimiento = "2018-04-04"; sexo = "M" } $a).id
$null = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al; seccionId = $sec.id } $a
$con = Api POST "/finanzas/conceptos" @{ codigo = "PEN"; nombre = "Pension"; tipo = "PENSION"; montoDefecto = 300 } $a
$venc = (Get-Date).AddDays(-60).ToString("yyyy-MM-dd")
$null = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio.id; conceptoId = $con.id; cantidad = 1; primerVencimiento = $venc } $a
Ok "cuota de S/ 300 vencida hace 60 dias"

Write-Host "2) Mora: configuracion y calculo"
$cfg0 = Api GET "/finanzas/mora/config" $null $a
Verifica (-not $cfg0.activo) "la mora viene desactivada por defecto"
Espera-Error 400 { Api PUT "/finanzas/mora/config" @{ tasaDiaria = 9; diasGracia = 0; activo = $true } $a }
Espera-Error 400 { Api POST "/finanzas/mora/generar" $null $a }
$null = Api PUT "/finanzas/mora/config" @{ tasaDiaria = 0.5; diasGracia = 5; activo = $true } $a
$calc = Api GET "/finanzas/mora/calculo?alumnoId=$al" $null $a
Verifica ($calc.items.Count -eq 1) "una cuota vencida"
Verifica ($calc.items[0].diasAtraso -eq 60 -and $calc.items[0].diasMora -eq 55) "60 dias de atraso, 55 de mora (5 de gracia)"
Verifica ([decimal]$calc.items[0].mora -eq 82.50) "mora = 300 x 0.5% x 55 = $($calc.items[0].mora) (esperado 82.50)"
$cfgB = Api GET "/finanzas/mora/config" $null $b
Verifica (-not $cfgB.activo) "la configuracion de mora del colegio H no se ve afectada"

Write-Host "3) Mora: generacion idempotente"
$g = Api POST "/finanzas/mora/generar" $null $a
Verifica ($g.cuotasMoraCreadas -eq 1) "se creo $($g.cuotasMoraCreadas) cuota de mora"
$g2 = Api POST "/finanzas/mora/generar" $null $a
Verifica ($g2.cuotasMoraCreadas -eq 0) "segunda generacion no duplica"
$ec = Api GET "/finanzas/estado-cuenta/$al" $null $a
Verifica ($ec.cuotas.Count -eq 2) "el estado de cuenta muestra la pension y la mora"
$calc2 = Api GET "/finanzas/mora/calculo?alumnoId=$al" $null $a
Verifica ($calc2.items[0].yaGenerada -eq $true) "la cuota queda marcada como mora ya generada"

Write-Host "4) Proveedores y cuentas por pagar"
$ruc = "20" + [string](Get-Random -Minimum 100000000 -Maximum 999999999)
$prov = Api POST "/compras/proveedores" @{ nroDoc = $ruc; razonSocial = "Libreria Andina SAC" } $a
Espera-Error 409 { Api POST "/compras/proveedores" @{ nroDoc = $ruc; razonSocial = "Duplicado" } $a }
Espera-Error 400 { Api POST "/compras/proveedores" @{ nroDoc = "123"; razonSocial = "RUC corto" } $a }
$hoy = Get-Date -Format "yyyy-MM-dd"
$cp1 = Api POST "/compras/cuentas" @{ proveedorId = $prov.id; documento = "F001-100"; descripcion = "Material de oficina"; fechaEmision = $hoy; fechaVencimiento = (Get-Date).AddDays(10).ToString("yyyy-MM-dd"); monto = 1000 } $a
Espera-Error 409 { Api POST "/compras/cuentas" @{ proveedorId = $prov.id; documento = "F001-100"; descripcion = "Repetida"; fechaEmision = $hoy; fechaVencimiento = $hoy; monto = 50 } $a }
Espera-Error 400 { Api POST "/compras/cuentas" @{ proveedorId = $prov.id; documento = "F001-101"; descripcion = "Venc. anterior"; fechaEmision = $hoy; fechaVencimiento = (Get-Date).AddDays(-3).ToString("yyyy-MM-dd"); monto = 50 } $a }
$cp2 = Api POST "/compras/cuentas" @{ proveedorId = $prov.id; documento = "F001-102"; descripcion = "Servicio vencido"; fechaEmision = (Get-Date).AddDays(-30).ToString("yyyy-MM-dd"); fechaVencimiento = (Get-Date).AddDays(-5).ToString("yyyy-MM-dd"); monto = 200 } $a
$res = Api GET "/compras/cuentas/resumen" $null $a
Verifica ([decimal]$res.totalPendiente -eq 1200 -and [decimal]$res.totalVencido -eq 200) "resumen: pendiente $($res.totalPendiente), vencido $($res.totalVencido) (esperado 1200 y 200)"
$venc = Api GET "/compras/cuentas?soloVencidas=true" $null $a
Verifica ($venc.Count -eq 1) "una cuenta vencida"

Write-Host "5) Bancos y pagos a proveedores"
$bc = Api POST "/bancos/cuentas" @{ banco = "BCP"; numero = "194-1234567-0-01"; moneda = "PEN"; saldoInicial = 5000 } $a
Espera-Error 409 { Api POST "/bancos/cuentas" @{ banco = "BCP"; numero = "194-1234567-0-01" } $a }
Espera-Error 400 { Api POST "/compras/cuentas/$($cp1.id)/pagos" @{ monto = 1500; medio = "TRANSFERENCIA"; bancoCuentaId = $bc.id } $a }
Espera-Error 400 { Api POST "/compras/cuentas/$($cp1.id)/pagos" @{ monto = 100; medio = "TRUEQUE" } $a }
$p1 = Api POST "/compras/cuentas/$($cp1.id)/pagos" @{ monto = 400; medio = "TRANSFERENCIA"; referencia = "OP-1"; bancoCuentaId = $bc.id } $a
Verifica ($p1.estado -eq "PARCIAL" -and [decimal]$p1.saldo -eq 600) "pago parcial: estado $($p1.estado), saldo $($p1.saldo)"
$p2 = Api POST "/compras/cuentas/$($cp1.id)/pagos" @{ monto = 600; medio = "TRANSFERENCIA"; bancoCuentaId = $bc.id } $a
Verifica ($p2.estado -eq "PAGADA") "pago final: estado $($p2.estado)"
Espera-Error 409 { Api POST "/compras/cuentas/$($cp1.id)/pagos" @{ monto = 1; medio = "EFECTIVO" } $a }
Espera-Error 409 { Api PATCH "/compras/cuentas/$($cp1.id)/anular" $null $a }
$null = Api PATCH "/compras/cuentas/$($cp2.id)/anular" $null $a
$res = Api GET "/compras/cuentas/resumen" $null $a
Verifica ([decimal]$res.totalPendiente -eq 0) "tras pagar y anular no queda deuda pendiente"
$cuentas = Api GET "/bancos/cuentas" $null $a
Verifica ([decimal]$cuentas[0].saldoLibros -eq 4000) "saldo en libros $($cuentas[0].saldoLibros) (esperado 4000 = 5000 - 1000)"
$movs = Api GET "/bancos/cuentas/$($bc.id)/movimientos" $null $a
Verifica ($movs.Count -eq 2) "dos egresos registrados automaticamente"

Write-Host "6) Conciliacion y movimientos manuales"
$ing = Api POST "/bancos/cuentas/$($bc.id)/movimientos" @{ fecha = $hoy; tipo = "INGRESO"; monto = 250; descripcion = "Deposito de padre de familia" } $a
Espera-Error 400 { Api POST "/bancos/cuentas/$($bc.id)/movimientos" @{ fecha = $hoy; tipo = "EGRESO"; monto = 0; descripcion = "cero" } $a }
$m400 = $movs | Where-Object { [decimal]$_.monto -eq 400 }
$null = Api PATCH "/bancos/movimientos/$($m400.id)/conciliar?valor=true" $null $a
$cuentas = Api GET "/bancos/cuentas" $null $a
Verifica ([decimal]$cuentas[0].saldoLibros -eq 4250) "saldo en libros $($cuentas[0].saldoLibros) (esperado 4250)"
Verifica ([decimal]$cuentas[0].saldoConciliado -eq 4600) "saldo conciliado $($cuentas[0].saldoConciliado) (esperado 4600)"
Verifica ($cuentas[0].sinConciliar -eq 2) "$($cuentas[0].sinConciliar) movimientos sin conciliar (esperado 2)"
$pend = Api GET "/bancos/cuentas/$($bc.id)/movimientos?conciliado=false" $null $a
Verifica ($pend.Count -eq 2) "el filtro de no conciliados devuelve $($pend.Count)"

Write-Host "7) Aislamiento entre colegios"
Verifica ((Api GET "/compras/proveedores" $null $b).Count -eq 0) "H no ve proveedores de G"
Verifica ((Api GET "/bancos/cuentas" $null $b).Count -eq 0) "H no ve cuentas bancarias de G"
Espera-Error 404 { Api GET "/bancos/cuentas/$($bc.id)/movimientos" $null $b }
Espera-Error 404 { Api POST "/compras/cuentas/$($cp1.id)/pagos" @{ monto = 1; medio = "EFECTIVO" } $b }
Espera-Error 404 { Api PATCH "/bancos/movimientos/$($m400.id)/conciliar?valor=false" $null $b }

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 3B funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
