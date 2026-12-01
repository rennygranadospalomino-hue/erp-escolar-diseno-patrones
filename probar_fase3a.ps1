# Prueba de la Fase 3A: conceptos, cuotas, estado de cuenta, morosidad, cobranza, caja y deuda en matricula.
# La API debe estar arrancada (reiniciarla para aplicar la migracion V5).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase3a.ps1 -SuperPassword "TU_CLAVE"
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
  try { $r = Invoke-RestMethod @p; $r }
  catch {
    if ($script:verErrores -and $_.ErrorDetails) { Write-Host "    [detalle del servidor: $method $path -> $($_.ErrorDetails.Message)]" -ForegroundColor DarkYellow }
    throw
  }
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
function NuevoAlumno($token, $nombre) {
  $dni = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
  (Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = $dni; nombres = $nombre; apellidoPaterno = "Finanzas"; fechaNacimiento = "2018-04-04"; sexo = "F" } $token).id
}
$script:fallas = 0
$script:verErrores = $true
$suf = Get-Random -Minimum 1000 -Maximum 9999
$vencido = (Get-Date).AddDays(-10).ToString("yyyy-MM-dd")
$futuro = (Get-Date).AddDays(30).ToString("yyyy-MM-dd")

Write-Host "1) Preparar colegios, estructura, alumnos y usuarios"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0031"; razonSocial = "Colegio E $suf"; adminUsername = "adminE_$suf"; adminEmail = "adminE_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Ana"; adminApellidos = "E" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0032"; razonSocial = "Colegio F $suf"; adminUsername = "adminF_$suf"; adminEmail = "adminF_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Beto"; adminApellidos = "F" } $t
$a = (Api POST "/auth/login" @{ username = "adminE_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminF_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/academico/plantilla-peru" $null $a
$anio27 = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$anio28 = Api POST "/academico/anios" @{ anio = 2028; nombre = "Anio 2028"; fechaInicio = "2028-03-15"; fechaFin = "2028-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio27.id)/estado?valor=ACTIVO" $null $a
$suc = @(Api GET "/sucursales" $null $a)[0]
$g1 = (Api GET "/academico/grados" $null $a | Where-Object { $_.nivel -eq "Primaria" })[0]
$sec27 = Api POST "/academico/secciones" @{ anioEscolarId = $anio27.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 10; turno = "MANANA" } $a
$sec28 = Api POST "/academico/secciones" @{ anioEscolarId = $anio28.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 10; turno = "MANANA" } $a
$al1 = NuevoAlumno $a "Uno"; $al2 = NuevoAlumno $a "Dos"
$null = Api POST "/matriculas" @{ anioEscolarId = $anio27.id; alumnoId = $al1; seccionId = $sec27.id } $a
$null = Api POST "/matriculas" @{ anioEscolarId = $anio27.id; alumnoId = $al2; seccionId = $sec27.id } $a
$null = Api POST "/usuarios" @{ username = "tesor_$suf"; email = "tesor_$suf@test.pe"; password = "Clave12345"; nombres = "Tere"; apellidos = "Tesoreria"; roles = @("TESORERIA") } $a
$null = Api POST "/usuarios" @{ username = "doc_$suf"; email = "doc_$suf@test.pe"; password = "Clave12345"; nombres = "Dora"; apellidos = "Docente"; roles = @("DOCENTE") } $a
$c = (Api POST "/auth/login" @{ username = "tesor_$suf"; password = "Clave12345" } $null).accessToken
$d = (Api POST "/auth/login" @{ username = "doc_$suf"; password = "Clave12345" } $null).accessToken
Ok "listo"

Write-Host "2) Conceptos y generacion de cuotas"
$cMat = Api POST "/finanzas/conceptos" @{ codigo = "MAT"; nombre = "Matricula"; tipo = "MATRICULA"; montoDefecto = 200 } $a
$cPen = Api POST "/finanzas/conceptos" @{ codigo = "PEN"; nombre = "Pension"; tipo = "PENSION"; montoDefecto = 300 } $a
Espera-Error 409 { Api POST "/finanzas/conceptos" @{ codigo = "MAT"; nombre = "Otra"; tipo = "OTRO"; montoDefecto = 10 } $a }
$g = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio27.id; conceptoId = $cMat.id; cantidad = 1; primerVencimiento = $vencido } $a
Verifica ($g.creadas -eq 2) "matricula: $($g.creadas) cuotas creadas (esperado 2)"
$g = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio27.id; conceptoId = $cPen.id; cantidad = 3; primerVencimiento = $futuro } $a
Verifica ($g.creadas -eq 6) "pension: $($g.creadas) cuotas creadas (esperado 6)"
$g = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio27.id; conceptoId = $cPen.id; cantidad = 3; primerVencimiento = $futuro } $a
Verifica ($g.creadas -eq 0 -and $g.omitidas -eq 6) "repetir no duplica (creadas $($g.creadas), omitidas $($g.omitidas))"
Espera-Error 400 { Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio27.id; conceptoId = $cPen.id; cantidad = 13; primerVencimiento = $futuro } $a }

Write-Host "3) Estado de cuenta y morosidad"
$ec = Api GET "/finanzas/estado-cuenta/$al1" $null $a
Verifica ($ec.cuotas.Count -eq 4) "el alumno 1 tiene 4 cuotas"
Verifica ([decimal]$ec.totalPendiente -eq 1100 -and [decimal]$ec.totalVencido -eq 200) "pendiente 1100 y vencido 200"
$mor = @(Api GET "/finanzas/morosidad" $null $a)
Verifica ($mor.Count -eq 2 -and [decimal]$mor[0].deudaVencida -eq 200) "2 morosos con 200 de deuda vencida (obtenidos: $($mor.Count); deuda: $(($mor | ForEach-Object { $_.deudaVencida }) -join ', '))"

Write-Host "4) Validacion de deuda al matricular"
Espera-Error 409 { Api POST "/matriculas" @{ anioEscolarId = $anio28.id; alumnoId = $al1; seccionId = $sec28.id } $a }
$null = Api POST "/matriculas" @{ anioEscolarId = $anio28.id; alumnoId = $al1; seccionId = $sec28.id; ignorarDeuda = $true } $a
Ok "con ignorarDeuda y permiso de finanzas se matricula (queda en auditoria)"

Write-Host "5) Caja y cobranza"
$cuotas = @(Api GET "/finanzas/cuotas?alumnoId=$al1" $null $a)
$qMat = $cuotas | Where-Object { $_.descripcion -eq "Matricula" }
$qP1 = $cuotas | Where-Object { $_.descripcion -eq "Pension 1/3" }
$qP2 = $cuotas | Where-Object { $_.descripcion -eq "Pension 2/3" }
$qP3 = $cuotas | Where-Object { $_.descripcion -eq "Pension 3/3" }
Espera-Error 409 { Api POST "/cobranza/pagos" @{ alumnoId = $al1; medio = "EFECTIVO"; items = @(@{ cuotaId = $qMat.id; monto = 200 }) } $c }
$caja = Api POST "/cobranza/caja/abrir" @{ sucursalId = $suc.id; montoInicial = 100 } $c
Espera-Error 409 { Api POST "/cobranza/caja/abrir" @{ sucursalId = $suc.id; montoInicial = 50 } $c }
$p1 = Api POST "/cobranza/pagos" @{ alumnoId = $al1; medio = "EFECTIVO"; items = @(@{ cuotaId = $qMat.id; monto = 200 }, @{ cuotaId = $qP1.id; monto = 100 }) } $c
Verifica ($p1.pago.numero -eq "R001-00000001" -and [decimal]$p1.pago.montoTotal -eq 300) "recibo $($p1.pago.numero) por 300"
Espera-Error 400 { Api POST "/cobranza/pagos" @{ alumnoId = $al1; medio = "YAPE"; items = @(@{ cuotaId = $qP1.id; monto = 250 }) } $c }
Espera-Error 400 { Api POST "/cobranza/pagos" @{ alumnoId = $al1; medio = "YAPE"; items = @(@{ cuotaId = $qMat.id; monto = 10 }) } $c }
$p2 = Api POST "/cobranza/pagos" @{ alumnoId = $al1; medio = "YAPE"; referencia = "Op 123"; items = @(@{ cuotaId = $qP1.id; monto = 200 }) } $c
Verifica ($p2.pago.numero -eq "R001-00000002") "segundo recibo correlativo $($p2.pago.numero)"
$null = Api PATCH "/finanzas/cuotas/$($qP2.id)/descuento" @{ descuento = 50; motivo = "Beca hermanos" } $c
$ec = Api GET "/finanzas/estado-cuenta/$al1" $null $a
Verifica ([decimal]$ec.totalPagado -eq 500 -and [decimal]$ec.totalPendiente -eq 550) "pagado 500 y pendiente 550 (pension 2 con beca de 50)"
$null = Api POST "/cobranza/pagos/$($p2.pago.id)/anular" @{ motivo = "Error de operacion" } $c
$ec = Api GET "/finanzas/estado-cuenta/$al1" $null $a
$q1 = $ec.cuotas | Where-Object { $_.id -eq $qP1.id }
Verifica ($q1.estado -eq "PARCIAL" -and [decimal]$q1.montoPagado -eq 100) "al anular el pago la pension 1 vuelve a PARCIAL con 100 pagados"
Espera-Error 400 { Api POST "/cobranza/pagos/$($p2.pago.id)/anular" @{ motivo = "Otra vez" } $c }

Write-Host "6) Cierre de caja"
$cierre = Api POST "/cobranza/caja/cerrar" @{ montoContado = 400 } $c
Verifica ([decimal]$cierre.montoEsperado -eq 400 -and [decimal]$cierre.diferencia -eq 0) "esperado 400 (100 inicial + 300 efectivo), diferencia 0"
Espera-Error 409 { Api POST "/cobranza/pagos" @{ alumnoId = $al1; medio = "EFECTIVO"; items = @(@{ cuotaId = $qP1.id; monto = 50 }) } $c }
Espera-Error 409 { Api POST "/cobranza/pagos/$($p1.pago.id)/anular" @{ motivo = "Caja cerrada" } $c }
$p3 = Api POST "/cobranza/pagos" @{ alumnoId = $al1; medio = "TRANSFERENCIA"; items = @(@{ cuotaId = $qP1.id; monto = 200 }) } $c
Ok "sin caja abierta se puede cobrar por transferencia ($($p3.pago.numero))"
$null = Api PATCH "/finanzas/cuotas/$($qP3.id)/descuento" @{ descuento = 300; motivo = "Beca total" } $a
$ec = Api GET "/finanzas/estado-cuenta/$al1" $null $a
$q3 = $ec.cuotas | Where-Object { $_.id -eq $qP3.id }
Verifica ($q3.estado -eq "PAGADA") "una beca total deja la cuota PAGADA sin cobro"
$pagos = @(Api GET "/cobranza/pagos?alumnoId=$al1" $null $a)
Verifica ($pagos.Count -eq 3) "hay 3 pagos registrados (uno anulado)"

Write-Host "7) Permisos y aislamiento"
Espera-Error 403 { Api GET "/finanzas/conceptos" $null $d }
Espera-Error 403 { Api POST "/finanzas/conceptos" @{ codigo = "X"; nombre = "X"; tipo = "OTRO"; montoDefecto = 1 } $d }
Espera-Error 404 { Api GET "/finanzas/estado-cuenta/$al1" $null $b }
$v = @(Api GET "/finanzas/cuotas" $null $b)
Verifica ($v.Count -eq 0) "el colegio F no ve cuotas ajenas"
Espera-Error 400 { Api POST "/cobranza/pagos" @{ alumnoId = $al1; medio = "YAPE"; items = @(@{ cuotaId = $qP2.id; monto = 10 }) } $b }

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 3A funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
