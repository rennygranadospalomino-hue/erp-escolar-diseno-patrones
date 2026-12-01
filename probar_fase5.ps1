# Prueba de la Fase 5: recursos humanos (empleados, contratos, asistencia, ausencias y planilla).
# Reinicie la API antes (aplica la migracion V11).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase5.ps1 -SuperPassword "TU_CLAVE"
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

Write-Host "1) Preparar colegios y usuario sin permisos de RR. HH."
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0061"; razonSocial = "Colegio K $suf"; adminUsername = "adminK_$suf"; adminEmail = "adminK_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Karla"; adminApellidos = "K" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0062"; razonSocial = "Colegio L $suf"; adminUsername = "adminL_$suf"; adminEmail = "adminL_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Luis"; adminApellidos = "L" } $t
$a = (Api POST "/auth/login" @{ username = "adminK_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminL_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/usuarios" @{ username = "sec_$suf"; email = "sec_$suf@test.pe"; password = "Clave12345"; nombres = "Sara"; apellidos = "Sec"; roles = @("SECRETARIA") } $a
$sec = (Api POST "/auth/login" @{ username = "sec_$suf"; password = "Clave12345" } $null).accessToken
Espera-Error 403 { Api GET "/rrhh/empleados" $null $sec }
Ok "la secretaria no accede a RR. HH."

Write-Host "2) Cargos, empleados y contratos"
$cargo = Api POST "/rrhh/cargos" @{ nombre = "Docente de aula" } $a
Espera-Error 409 { Api POST "/rrhh/cargos" @{ nombre = "Docente de aula" } $a }
$d1 = "1" + [string](Get-Random -Minimum 1000000 -Maximum 9999999)
$d2 = "2" + [string](Get-Random -Minimum 1000000 -Maximum 9999999)
$e1 = Api POST "/rrhh/empleados" @{ nroDoc = $d1; nombres = "Rosa"; apellidoPaterno = "Aliaga"; cargoId = $cargo.id; tipoPersonal = "DOCENTE"; fechaIngreso = "2026-01-15"; sistemaPension = "ONP"; asignacionFamiliar = $true } $a
$e2 = Api POST "/rrhh/empleados" @{ nroDoc = $d2; nombres = "Mario"; apellidoPaterno = "Barrios"; tipoPersonal = "ADMINISTRATIVO"; fechaIngreso = "2026-01-15"; sistemaPension = "AFP"; tasaPension = 11.5 } $a
Espera-Error 409 { Api POST "/rrhh/empleados" @{ nroDoc = $d1; nombres = "Repetido"; apellidoPaterno = "X"; tipoPersonal = "APOYO"; fechaIngreso = "2026-01-15" } $a }
Espera-Error 400 { Api POST "/rrhh/empleados" @{ nroDoc = "123"; nombres = "DNI corto"; apellidoPaterno = "X"; tipoPersonal = "APOYO"; fechaIngreso = "2026-01-15" } $a }
Espera-Error 400 { Api POST "/rrhh/empleados" @{ nroDoc = "30000001"; nombres = "Tipo malo"; apellidoPaterno = "X"; tipoPersonal = "ALIEN"; fechaIngreso = "2026-01-15" } $a }
$null = Api POST "/rrhh/empleados/$($e1.id)/contratos" @{ tipo = "INDEFINIDO"; fechaInicio = "2026-01-15"; remuneracion = 2000 } $a
$null = Api POST "/rrhh/empleados/$($e2.id)/contratos" @{ tipo = "PLAZO_FIJO"; fechaInicio = "2026-01-15"; fechaFin = "2026-12-31"; remuneracion = 1500 } $a
Espera-Error 400 { Api POST "/rrhh/empleados/$($e1.id)/contratos" @{ tipo = "INDEFINIDO"; fechaInicio = "2026-01-01"; remuneracion = 2100 } $a }
$null = Api POST "/rrhh/empleados/$($e1.id)/contratos" @{ tipo = "INDEFINIDO"; fechaInicio = "2026-11-01"; remuneracion = 2500 } $a
$cs = Api GET "/rrhh/empleados/$($e1.id)/contratos" $null $a
Verifica (@($cs).Count -eq 2 -and @($cs | Where-Object { $_.estado -eq "VIGENTE" }).Count -eq 1) "2 contratos, uno solo vigente"
$emp1 = Api GET "/rrhh/empleados/$($e1.id)" $null $a
Verifica ([decimal]$emp1.remuneracion -eq 2500) "la remuneracion vigente es $($emp1.remuneracion) (esperado 2500)"

Write-Host "3) Asistencia del personal"
$f1 = "2026-10-05"; $f2 = "2026-10-06"
$l = Api GET "/rrhh/asistencia?fecha=$f1" $null $a
Verifica ($l.Count -eq 2) "la lista del dia trae $($l.Count) empleados activos"
$null = Api PUT "/rrhh/asistencia" @{ fecha = $f1; registros = @(@{ empleadoId = $e1.id; estado = "FALTA" }, @{ empleadoId = $e2.id; estado = "ASISTIO"; horaEntrada = "07:55"; horaSalida = "15:30" }) } $a
$null = Api PUT "/rrhh/asistencia" @{ fecha = $f2; registros = @(@{ empleadoId = $e1.id; estado = "FALTA" }, @{ empleadoId = $e2.id; estado = "TARDANZA"; horaEntrada = "08:20" }) } $a
Espera-Error 400 { Api PUT "/rrhh/asistencia" @{ fecha = "2099-01-01"; registros = @(@{ empleadoId = $e1.id; estado = "FALTA" }) } $a }
Espera-Error 400 { Api PUT "/rrhh/asistencia" @{ fecha = $f1; registros = @(@{ empleadoId = $e1.id; estado = "SIESTA" }) } $a }
Espera-Error 400 { Api PUT "/rrhh/asistencia" @{ fecha = $f1; registros = @(@{ empleadoId = $e2.id; estado = "ASISTIO"; horaEntrada = "09:00"; horaSalida = "08:00" }) } $a }
Espera-Error 400 { Api PUT "/rrhh/asistencia" @{ fecha = $f1; registros = @(@{ empleadoId = $e1.id; estado = "FALTA" }) } $b }

Write-Host "4) Vacaciones y permisos"
$v1 = Api POST "/rrhh/ausencias" @{ empleadoId = $e2.id; tipo = "VACACIONES"; fechaInicio = "2026-12-01"; fechaFin = "2026-12-10" } $a
Espera-Error 409 { Api POST "/rrhh/ausencias" @{ empleadoId = $e2.id; tipo = "PERMISO"; fechaInicio = "2026-12-05"; fechaFin = "2026-12-06" } $a }
$null = Api PATCH "/rrhh/ausencias/$($v1.id)/resolver?aprobar=true" $null $a
$sv = Api GET "/rrhh/empleados/$($e2.id)/vacaciones?anio=2026" $null $a
Verifica ($sv.aprobados -eq 10 -and $sv.saldo -eq 20) "vacaciones aprobadas $($sv.aprobados), saldo $($sv.saldo) (esperado 10 y 20)"
Espera-Error 409 { Api PATCH "/rrhh/ausencias/$($v1.id)/resolver?aprobar=false" $null $a }
$v2 = Api POST "/rrhh/ausencias" @{ empleadoId = $e2.id; tipo = "VACACIONES"; fechaInicio = "2026-06-01"; fechaFin = "2026-06-25" } $a
Espera-Error 400 { Api PATCH "/rrhh/ausencias/$($v2.id)/resolver?aprobar=true" $null $a }
$null = Api PATCH "/rrhh/ausencias/$($v2.id)/resolver?aprobar=false" $null $a
$pend = Api GET "/rrhh/ausencias?estado=SOLICITADA" $null $a
Verifica ($pend.Count -eq 0) "no quedan solicitudes pendientes"

Write-Host "5) Planilla de octubre 2026"
Espera-Error 400 { Api POST "/rrhh/planillas" @{ periodo = "2026-13" } $a }
Espera-Error 400 { Api POST "/rrhh/planillas" @{ periodo = "2099-01" } $a }
$cfg = Api GET "/rrhh/planilla/config" $null $a
Verifica ([decimal]$cfg.rmv -eq 1130 -and [decimal]$cfg.essaludPct -eq 9) "configuracion por defecto: RMV $($cfg.rmv), EsSalud $($cfg.essaludPct)%"
$pl = Api POST "/rrhh/planillas" @{ periodo = "2026-10" } $a
Verifica ($pl.planilla.empleados -eq 2) "la planilla incluye $($pl.planilla.empleados) empleados"
$r1 = $pl.detalle | Where-Object { $_.empleadoId -eq $e1.id }
Verifica ([decimal]$r1.remuneracion -eq 2000) "se usa el contrato de octubre (2000), no el de noviembre"
Verifica ([decimal]$r1.asignacionFamiliar -eq 113 -and $r1.faltas -eq 2 -and [decimal]$r1.descuentoFaltas -eq 133.33) "asignacion 113, 2 faltas, descuento $($r1.descuentoFaltas) (esperado 133.33)"
Verifica ([decimal]$r1.bruto -eq 1979.67 -and [decimal]$r1.descuentoPension -eq 257.36 -and [decimal]$r1.neto -eq 1722.31) "Rosa: bruto $($r1.bruto), ONP $($r1.descuentoPension), neto $($r1.neto)"
$r2 = $pl.detalle | Where-Object { $_.empleadoId -eq $e2.id }
Verifica ([decimal]$r2.bruto -eq 1500 -and [decimal]$r2.descuentoPension -eq 172.50 -and [decimal]$r2.neto -eq 1327.50) "Mario: bruto $($r2.bruto), AFP $($r2.descuentoPension), neto $($r2.neto)"
Verifica ([decimal]$pl.planilla.totalNeto -eq 3049.81 -and [decimal]$pl.planilla.totalEssalud -eq 313.17) "totales: neto $($pl.planilla.totalNeto), EsSalud $($pl.planilla.totalEssalud) (esperado 3049.81 y 313.17)"
$pl2 = Api POST "/rrhh/planillas" @{ periodo = "2026-10" } $a
Verifica ($pl2.planilla.id -eq $pl.planilla.id -and $pl2.detalle.Count -eq 2) "recalcular el borrador no duplica la planilla"
$bol = Api GET "/rrhh/planillas/$($pl.planilla.id)/boleta/$($e1.id)" $null $a
Verifica ([decimal]$bol.detalle.neto -eq 1722.31 -and $bol.periodo -eq "2026-10") "boleta de pago de Rosa: neto $($bol.detalle.neto)"
$null = Api PATCH "/rrhh/planillas/$($pl.planilla.id)/cerrar" $null $a
Espera-Error 409 { Api PATCH "/rrhh/planillas/$($pl.planilla.id)/cerrar" $null $a }
Espera-Error 409 { Api POST "/rrhh/planillas" @{ periodo = "2026-10" } $a }
Espera-Error 409 { Api DELETE "/rrhh/planillas/$($pl.planilla.id)" $null $a }
$borr = Api POST "/rrhh/planillas" @{ periodo = "2026-09" } $a
$null = Api DELETE "/rrhh/planillas/$($borr.planilla.id)" $null $a
Verifica ((Api GET "/rrhh/planillas" $null $a).Count -eq 1) "se elimino la planilla en borrador"

Write-Host "6) Cese y aislamiento"
$null = Api PATCH "/rrhh/empleados/$($e2.id)/cesar" @{ fecha = "2026-11-20" } $a
Espera-Error 409 { Api PATCH "/rrhh/empleados/$($e2.id)/cesar" @{ fecha = "2026-11-21" } $a }
Espera-Error 409 { Api POST "/rrhh/empleados/$($e2.id)/contratos" @{ tipo = "INDEFINIDO"; fechaInicio = "2026-11-21"; remuneracion = 1800 } $a }
Verifica ((Api GET "/rrhh/empleados/$($e2.id)/contratos" $null $a)[0].estado -eq "FINALIZADO") "el cese finaliza el contrato"
Verifica ((Api GET "/rrhh/empleados?estado=ACTIVO" $null $a).Count -eq 1) "queda 1 empleado activo"
Verifica ((Api GET "/rrhh/empleados" $null $b).Count -eq 0) "L no ve empleados de K"
Espera-Error 404 { Api GET "/rrhh/empleados/$($e1.id)" $null $b }
Espera-Error 404 { Api GET "/rrhh/planillas/$($pl.planilla.id)" $null $b }
Espera-Error 404 { Api GET "/rrhh/empleados/$($e1.id)/contratos" $null $b }

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 5 funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
