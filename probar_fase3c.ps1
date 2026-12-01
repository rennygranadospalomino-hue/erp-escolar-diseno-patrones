# Prueba de la Fase 3C: contabilidad basica (plan de cuentas, asientos, libro mayor, balance y resultados).
# Reinicie la API antes (aplica la migracion V10).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase3c.ps1 -SuperPassword "TU_CLAVE"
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
$hoy = Get-Date -Format "yyyy-MM-dd"

Write-Host "1) Preparar colegios con un cobro y una compra"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0051"; razonSocial = "Colegio I $suf"; adminUsername = "adminI_$suf"; adminEmail = "adminI_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Ines"; adminApellidos = "I" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0052"; razonSocial = "Colegio J $suf"; adminUsername = "adminJ_$suf"; adminEmail = "adminJ_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Jose"; adminApellidos = "J" } $t
$a = (Api POST "/auth/login" @{ username = "adminI_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminJ_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/academico/plantilla-peru" $null $a
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$suc = (Api GET "/sucursales" $null $a)[0]
$g1 = (Api GET "/academico/grados" $null $a | Where-Object { $_.nivel -eq "Primaria" })[0]
$sec = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 30; turno = "MANANA" } $a
$dni = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
$al = (Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = $dni; nombres = "Conta"; apellidoPaterno = "Prueba"; fechaNacimiento = "2018-04-04"; sexo = "F" } $a).id
$null = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al; seccionId = $sec.id } $a
$con = Api POST "/finanzas/conceptos" @{ codigo = "PEN"; nombre = "Pension"; tipo = "PENSION"; montoDefecto = 300 } $a
$null = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio.id; conceptoId = $con.id; cantidad = 1; primerVencimiento = $hoy } $a
$cuota = (Api GET "/finanzas/estado-cuenta/$al" $null $a).cuotas[0]
$null = Api POST "/cobranza/pagos" @{ alumnoId = $al; medio = "TRANSFERENCIA"; referencia = "T-1"; items = @(@{ cuotaId = $cuota.id; monto = 300 }) } $a
$ruc = "20" + [string](Get-Random -Minimum 100000000 -Maximum 999999999)
$prov = Api POST "/compras/proveedores" @{ nroDoc = $ruc; razonSocial = "Proveedor Conta SAC" } $a
$cp = Api POST "/compras/cuentas" @{ proveedorId = $prov.id; documento = "F001-900"; descripcion = "Servicio de limpieza"; fechaEmision = $hoy; fechaVencimiento = $hoy; monto = 120 } $a
$null = Api POST "/compras/cuentas/$($cp.id)/pagos" @{ monto = 50; medio = "EFECTIVO" } $a
Ok "cobro de S/ 300, compra de S/ 120 y pago de S/ 50"

Write-Host "2) Plan de cuentas"
Espera-Error 400 { Api POST "/contabilidad/asientos/generar?desde=$hoy&hasta=$hoy" $null $a }
$p = Api POST "/contabilidad/cuentas/plantilla-pcge" $null $a
Verifica ($p.creadas -ge 10) "plantilla cargada ($($p.creadas) cuentas)"
$p2 = Api POST "/contabilidad/cuentas/plantilla-pcge" $null $a
Verifica ($p2.creadas -eq 0) "la plantilla es idempotente"
Espera-Error 409 { Api POST "/contabilidad/cuentas" @{ codigo = "1011"; nombre = "Duplicada"; tipo = "ACTIVO" } $a }
Espera-Error 400 { Api POST "/contabilidad/cuentas" @{ codigo = "9999"; nombre = "Rara"; tipo = "OTRO" } $a }
$cuentas = Api GET "/contabilidad/cuentas" $null $a
$caja = $cuentas | Where-Object { $_.codigo -eq "1011" }
$banc = $cuentas | Where-Object { $_.codigo -eq "1041" }
$ing  = $cuentas | Where-Object { $_.codigo -eq "7041" }

Write-Host "3) Asientos automaticos"
$g = Api POST "/contabilidad/asientos/generar?desde=$hoy&hasta=$hoy" $null $a
Verifica ($g.cobros -eq 1 -and $g.compras -eq 1 -and $g.pagosProveedores -eq 1) "generados: $($g.cobros) cobro, $($g.compras) compra, $($g.pagosProveedores) pago"
$g2 = Api POST "/contabilidad/asientos/generar?desde=$hoy&hasta=$hoy" $null $a
Verifica ($g2.cobros -eq 0 -and $g2.compras -eq 0 -and $g2.pagosProveedores -eq 0) "segunda generacion no duplica"
$lista = Api GET "/contabilidad/asientos" $null $a
Verifica ($lista.Count -eq 3) "el libro diario tiene $($lista.Count) asientos (esperado 3)"

Write-Host "4) Asiento manual y validaciones"
$m = Api POST "/contabilidad/asientos" @{ fecha = $hoy; glosa = "Aporte inicial"; lineas = @(@{ cuentaId = $banc.id; debe = 1000 }, @{ cuentaId = ($cuentas | Where-Object { $_.codigo -eq "5011" }).id; haber = 1000 }) } $a
Ok "asiento manual creado (id $($m.id))"
Espera-Error 400 { Api POST "/contabilidad/asientos" @{ fecha = $hoy; glosa = "Descuadrado"; lineas = @(@{ cuentaId = $caja.id; debe = 100 }, @{ cuentaId = $ing.id; haber = 90 }) } $a }
Espera-Error 400 { Api POST "/contabilidad/asientos" @{ fecha = $hoy; glosa = "Una linea"; lineas = @(@{ cuentaId = $caja.id; debe = 100 }) } $a }
Espera-Error 400 { Api POST "/contabilidad/asientos" @{ fecha = $hoy; glosa = "Ambos lados"; lineas = @(@{ cuentaId = $caja.id; debe = 100; haber = 100 }, @{ cuentaId = $ing.id; haber = 0; debe = 0 }) } $a }
$det = Api GET "/contabilidad/asientos/$($m.id)" $null $a
Verifica ($det.lineas.Count -eq 2) "el detalle del asiento muestra sus 2 lineas"

Write-Host "5) Balance, mayor y resultados"
$bal = Api GET "/contabilidad/balance" $null $a
Verifica ([decimal]$bal.totalDebe -eq [decimal]$bal.totalHaber) "el balance de comprobacion cuadra ($($bal.totalDebe) = $($bal.totalHaber))"
$res = Api GET "/contabilidad/resultados" $null $a
Verifica ([decimal]$res.ingresos -eq 300 -and [decimal]$res.gastos -eq 120 -and [decimal]$res.utilidad -eq 180) "resultados: ingresos $($res.ingresos), gastos $($res.gastos), utilidad $($res.utilidad)"
$mayor = Api GET "/contabilidad/mayor?cuentaId=$($banc.id)" $null $a
Verifica ($mayor.Count -eq 2 -and [decimal]$mayor[-1].saldo -eq 1300) "mayor de bancos: $($mayor.Count) movimientos, saldo $($mayor[-1].saldo) (esperado 1300)"
$null = Api PATCH "/contabilidad/asientos/$($m.id)/anular" $null $a
Espera-Error 409 { Api PATCH "/contabilidad/asientos/$($m.id)/anular" $null $a }
$mayor = Api GET "/contabilidad/mayor?cuentaId=$($banc.id)" $null $a
Verifica ($mayor.Count -eq 1) "un asiento anulado sale de los libros"

Write-Host "6) Aislamiento entre colegios"
Verifica ((Api GET "/contabilidad/cuentas" $null $b).Count -eq 0) "J no ve el plan de cuentas de I"
Verifica ((Api GET "/contabilidad/asientos" $null $b).Count -eq 0) "J no ve asientos de I"
Espera-Error 404 { Api GET "/contabilidad/asientos/$($m.id)" $null $b }
Espera-Error 404 { Api GET "/contabilidad/mayor?cuentaId=$($banc.id)" $null $b }

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 3C funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
