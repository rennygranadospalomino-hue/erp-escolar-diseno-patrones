# Prueba de la Fase 7: IA explicable (riesgo academico, morosidad prevista, scoring de admision, alertas con revision humana,
# resumen automatico y asistente virtual). Reinicie la API antes (aplica la migracion V13).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase7.ps1 -SuperPassword "TU_CLAVE"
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
$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999
$hoy = (Get-Date).ToString("yyyy-MM-dd")
$vencido = (Get-Date).AddDays(-40).ToString("yyyy-MM-dd")

Write-Host "1) Preparar un colegio con un alumno en riesgo y otro sin riesgo"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0081"; razonSocial = "Colegio Q $suf"; adminUsername = "adminQ_$suf"; adminEmail = "adminQ_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Quino"; adminApellidos = "Q" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0082"; razonSocial = "Colegio R $suf"; adminUsername = "adminR_$suf"; adminEmail = "adminR_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Rita"; adminApellidos = "R" } $t
$a = (Api POST "/auth/login" @{ username = "adminQ_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminR_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/academico/plantilla-peru" $null $a
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$suc = (Api GET "/sucursales" $null $a)[0]
$g1 = (Api GET "/academico/grados" $null $a | Where-Object { $_.nivel -eq "Primaria" })[0]
$secA = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 30; turno = "MANANA" } $a
$mat = Api POST "/academico/cursos" @{ codigo = "MAT"; nombre = "Matematica" } $a
$p1 = Api POST "/academico/periodos" @{ anioEscolarId = $anio.id; nombre = "Bimestre 1"; orden = 1; fechaInicio = "2027-03-15"; fechaFin = "2027-05-15" } $a
$p2 = Api POST "/academico/periodos" @{ anioEscolarId = $anio.id; nombre = "Bimestre 2"; orden = 2; fechaInicio = "2027-05-16"; fechaFin = "2027-07-31" } $a
$asM = Api POST "/academico/asignaciones" @{ seccionId = $secA.id; cursoId = $mat.id } $a
$al1 = NuevoAlumno $a "Riesgo"; $al2 = NuevoAlumno $a "Sano"
$m1 = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al1; seccionId = $secA.id } $a
$m2 = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al2; seccionId = $secA.id } $a
# asistencia: Riesgo falta 3 de 5 dias; Sano asiste los 5
$estados1 = @("FALTA", "FALTA", "FALTA", "ASISTIO", "ASISTIO")
for ($i = 1; $i -le 5; $i++) {
  $f = (Get-Date).AddDays(-$i).ToString("yyyy-MM-dd")
  $null = Api PUT "/asistencia" @{ seccionId = $secA.id; fecha = $f; registros = @(@{ matriculaId = $m1.id; estado = $estados1[$i - 1] }, @{ matriculaId = $m2.id; estado = "ASISTIO" }) } $a
}
# notas: Riesgo baja de 15 a 9; Sano sube de 16 a 17
$null = Api PUT "/notas" @{ asignacionId = $asM.id; periodoId = $p1.id; registros = @(@{ matriculaId = $m1.id; nota = 15 }, @{ matriculaId = $m2.id; nota = 16 }) } $a
$null = Api PUT "/notas" @{ asignacionId = $asM.id; periodoId = $p2.id; registros = @(@{ matriculaId = $m1.id; nota = 9 }, @{ matriculaId = $m2.id; nota = 17 }) } $a
# deuda: una pension vencida hace 40 dias para cada uno; Sano la paga (queda con historial de pago tardio)
$cPen = Api POST "/finanzas/conceptos" @{ codigo = "PEN"; nombre = "Pension"; tipo = "PENSION"; montoDefecto = 300 } $a
$null = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio.id; conceptoId = $cPen.id; cantidad = 1; primerVencimiento = $vencido } $a
$null = Api POST "/usuarios" @{ username = "tesor_$suf"; email = "tesor_$suf@test.pe"; password = "Clave12345"; nombres = "Tere"; apellidos = "Tesoreria"; roles = @("TESORERIA") } $a
$c = (Api POST "/auth/login" @{ username = "tesor_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/cobranza/caja/abrir" @{ sucursalId = $suc.id; montoInicial = 100 } $c
$q2 = (Api GET "/finanzas/cuotas?alumnoId=$al2" $null $a)[0]
$null = Api POST "/cobranza/pagos" @{ alumnoId = $al2; medio = "EFECTIVO"; items = @(@{ cuotaId = $q2.id; monto = 300 }) } $c
Ok "colegio Q listo: Riesgo (3 faltas de 5, notas 15 a 9, deuda de 40 dias) y Sano (sin problemas)"

Write-Host "2) Riesgo academico explicable"
$riesgo = L (Api GET "/ia/riesgo" $null $a)
Verifica ($riesgo.Count -eq 2 -and $riesgo[0].alumnoId -eq $al1) "se listan los 2 alumnos y el de mayor puntaje es 'Riesgo'"
$r1 = $riesgo[0]
Verifica ($r1.nivel -eq "ALTO" -and $r1.puntaje -eq 85) "nivel $($r1.nivel), puntaje $($r1.puntaje) (esperado ALTO 85 = 30 asistencia + 30 notas + 10 tendencia + 15 deuda)"
Verifica ((L $r1.factores).Count -eq 4) "el puntaje trae 4 factores que lo explican"
$r2 = $riesgo[1]
Verifica ($r2.nivel -eq "BAJO" -and $r2.puntaje -eq 0 -and $r2.accionSugerida -eq $null) "el alumno sin problemas queda BAJO con 0 puntos y sin accion sugerida"
Verifica ((N (Api GET "/ia/riesgo?nivel=ALTO" $null $a)) -eq 1) "el filtro por nivel ALTO devuelve 1"

Write-Host "3) Morosidad prevista"
$mor = L (Api GET "/ia/morosidad" $null $a)
Verifica ($mor.Count -eq 1 -and $mor[0].alumnoId -eq $al1) "solo aparece el alumno con deuda ($($mor.Count))"
Verifica ($mor[0].nivel -eq "MEDIO" -and $mor[0].puntaje -eq 30 -and [decimal]$mor[0].deudaVencida -eq 300) "nivel MEDIO, 30 puntos y 300 de deuda vencida"
Verifica ($mor[0].accionSugerida -like "*recordatorio*") "sugiere enviar un recordatorio"

Write-Host "4) Scoring de admision"
$gr = (Api GET "/academico/grados" $null $a)[0]
$lA = Api POST "/crm/leads" @{ apoderadoNombres = "Paula"; telefono = "987654321"; alumnoNombres = "Lead Alto"; gradoId = $gr.id; canal = "REFERIDO" } $a
$null = Api PATCH "/crm/leads/$($lA.id)/etapa?valor=VISITA" @{} $a
foreach ($d in @("Primer contacto", "Visita al colegio", "Envio de costos")) { $null = Api POST "/crm/leads/$($lA.id)/interacciones" @{ tipo = "LLAMADA"; detalle = $d } $a }
$lB = Api POST "/crm/leads" @{ apoderadoNombres = "Nelly"; telefono = "987000111"; alumnoNombres = "Lead Bajo"; canal = "WEB" } $a
$lC = Api POST "/crm/leads" @{ apoderadoNombres = "Omar"; telefono = "987000222"; alumnoNombres = "Lead Perdido"; canal = "WEB" } $a
$null = Api POST "/crm/leads/$($lC.id)/perder" @{ motivo = "Otro colegio" } $a
$ls = Api GET "/ia/leads" $null $a
$leads = L $ls.leads
Verifica ($leads.Count -eq 2) "solo se puntuan los prospectos abiertos ($($leads.Count))"
Verifica ($leads[0].id -eq $lA.id -and $leads[0].probabilidad -eq 70 -and $leads[0].nivel -eq "ALTA") "el prospecto avanzado tiene 70% (ALTA)"
Verifica ($leads[1].probabilidad -eq 20 -and $leads[1].siguienteAccion -like "*primer contacto*") "el prospecto nuevo tiene 20% y sugiere el primer contacto"
Verifica ($ls.cerrados -eq 1 -and $ls.tasaHistorica -eq 0) "tasa historica: 0% sobre 1 prospecto cerrado"

Write-Host "5) Alertas con revision humana"
$g = Api POST "/ia/alertas/generar" $null $a
Verifica ($g.creadas -eq 2 -and $g.actualizadas -eq 0) "se crean 2 alertas (riesgo y morosidad): creadas $($g.creadas)"
$g = Api POST "/ia/alertas/generar" $null $a
Verifica ($g.creadas -eq 0 -and $g.actualizadas -eq 2) "repetir no duplica: actualizadas $($g.actualizadas)"
$al = L (Api GET "/ia/alertas?estado=PENDIENTE" $null $a)
Verifica ($al.Count -eq 2 -and $al[0].tipo -eq "RIESGO") "2 alertas pendientes, la de riesgo primero"
Espera-Error 400 { Api PATCH "/ia/alertas/$($al[0].id)" @{ estado = "ELIMINADA" } $a }
Espera-Error 404 { Api PATCH "/ia/alertas/999999" @{ estado = "REVISADA" } $a }
$null = Api PATCH "/ia/alertas/$($al[0].id)" @{ estado = "REVISADA"; nota = "Se cito a la familia" } $a
$null = Api PATCH "/ia/alertas/$($al[1].id)" @{ estado = "DESCARTADA"; nota = "Ya tiene acuerdo de pago" } $a
Espera-Error 409 { Api PATCH "/ia/alertas/$($al[0].id)" @{ estado = "REVISADA" } $a }
Verifica ((N (Api GET "/ia/alertas?estado=PENDIENTE" $null $a)) -eq 0) "no quedan alertas pendientes tras la revision"
$g = Api POST "/ia/alertas/generar" $null $a
Verifica ($g.creadas -eq 0 -and $g.omitidas -eq 2) "no se vuelve a alertar lo revisado en los ultimos 30 dias (omitidas $($g.omitidas))"

Write-Host "6) Resumen automatico"
$rs = Api GET "/ia/resumen/alumno/$al1" $null $a
Verifica ($rs.texto -like "*borrador automatico*" -and $rs.texto -like "*ALTO*" -and $rs.texto -like "*revisado por el tutor*") "el informe es un borrador marcado para revision humana"
Espera-Error 404 { Api GET "/ia/resumen/alumno/999999" $null $a }

Write-Host "7) Permisos y gobernanza"
$null = Api POST "/usuarios" @{ username = "sec_$suf"; email = "sec_$suf@test.pe"; password = "Clave12345"; nombres = "Sara"; apellidos = "Sec"; roles = @("SECRETARIA") } $a
$sec = (Api POST "/auth/login" @{ username = "sec_$suf"; password = "Clave12345" } $null).accessToken
$doc = (NuevoUsuario $a "doc" "DOCENTE" $suf).accessToken
Verifica ((N (Api GET "/ia/morosidad" $null $sec)) -eq 1) "la secretaria puede ver morosidad y admision"
Espera-Error 403 { Api GET "/ia/riesgo" $null $sec }
Espera-Error 403 { Api GET "/ia/alertas" $null $sec }
Espera-Error 403 { Api POST "/ia/alertas/generar" $null $sec }
Espera-Error 403 { Api GET "/ia/resumen/alumno/$al1" $null $sec }
Espera-Error 403 { Api GET "/ia/morosidad" $null $doc }
$gob = Api GET "/ia/gobernanza" $null $a
Verifica ((L $gob.principios).Count -ge 4 -and $gob.limitaciones) "la gobernanza describe principios y limitaciones"

Write-Host "8) Asistente virtual"
$ap1 = NuevoApoderado $a "Ana" $al1 $suf
$ap2 = NuevoApoderado $a "Beatriz" $al2 $suf
$pa = NuevoUsuario $a "papa" "APODERADO" $suf
$pb = NuevoUsuario $a "mama" "APODERADO" $suf
$pn = NuevoUsuario $a "solo" "APODERADO" $suf
$null = Api POST "/portal/vincular" @{ usuarioId = $pa.user.id; apoderadoId = $ap1 } $a
$null = Api POST "/portal/vincular" @{ usuarioId = $pb.user.id; apoderadoId = $ap2 } $a
$x = Api POST "/ia/asistente" @{ pregunta = "Cuanto debo de pension?" } $pa.accessToken
Verifica ($x.intencion -eq "DEUDA" -and $x.respuesta -like "*300.00*" -and $x.respuesta -like "*Riesgo*") "el apoderado pregunta por su deuda: $($x.respuesta)"
$x = Api POST "/ia/asistente" @{ pregunta = "Como van las notas" } $pa.accessToken
Verifica ($x.intencion -eq "NOTAS" -and $x.respuesta -like "*9.0*") "notas del ultimo periodo: $($x.respuesta)"
$x = Api POST "/ia/asistente" @{ pregunta = "Tiene faltas?" } $pa.accessToken
Verifica ($x.intencion -eq "ASISTENCIA" -and $x.respuesta -like "*3 faltas*") "asistencia: $($x.respuesta)"
$x = Api POST "/ia/asistente" @{ pregunta = "cuanto debo" } $pb.accessToken
Verifica ($x.respuesta -like "*no tiene deudas*" -and $x.respuesta -notlike "*Riesgo*") "otro apoderado solo ve a su propio hijo"
$x = Api POST "/ia/asistente" @{ pregunta = "cuanto debo" } $pn.accessToken
Verifica ($x.respuesta -like "*no esta vinculado*") "un usuario sin vinculo no ve datos de nadie"
$x = Api POST "/ia/asistente" @{ pregunta = "resumen de morosidad" } $pa.accessToken
Verifica ($x.intencion -eq "MOROSIDAD" -and $x.respuesta -like "*no esta disponible*") "el apoderado no accede a datos de morosidad del colegio"
$x = Api POST "/ia/asistente" @{ pregunta = "resumen de morosidad" } $a
Verifica ($x.respuesta -like "*1 en MEDIO*" -and $x.respuesta -like "*300.00*") "el administrador ve el resumen de morosidad: $($x.respuesta)"
$x = Api POST "/ia/asistente" @{ pregunta = "alumnos en riesgo" } $a
Verifica ($x.intencion -eq "RIESGO" -and $x.respuesta -like "*1 alumno(s) en nivel ALTO*") "resumen de riesgo para direccion: $($x.respuesta)"
$x = Api POST "/ia/asistente" @{ pregunta = "cuantos alumnos matriculados hay" } $a
Verifica ($x.respuesta -like "*2 alumno(s)*") "alumnos matriculados: $($x.respuesta)"
$x = Api POST "/ia/asistente" @{ pregunta = "cuanto debo" } $a
Verifica ($x.respuesta -like "*no esta disponible*") "el personal no usa las consultas de familia"
$x = Api POST "/ia/asistente" @{ pregunta = "asdf qwerty" } $pa.accessToken
Verifica ($x.intencion -eq "AYUDA") "una pregunta desconocida devuelve la ayuda"
Espera-Error 400 { Api POST "/ia/asistente" @{ pregunta = "" } $pa.accessToken }
Verifica ($x.aviso -like "*automatica*") "toda respuesta lleva el aviso de respuesta automatica"

Write-Host "9) Aislamiento entre colegios"
Verifica ((N (Api GET "/ia/riesgo" $null $b)) -eq 0) "el colegio R no ve riesgo de Q"
Verifica ((N (Api GET "/ia/morosidad" $null $b)) -eq 0) "el colegio R no ve morosidad de Q"
Verifica ((N (Api GET "/ia/alertas" $null $b)) -eq 0) "el colegio R no ve alertas de Q"
Verifica ((N (Api GET "/ia/leads" $null $b).leads) -eq 0) "el colegio R no ve prospectos de Q"
Espera-Error 404 { Api GET "/ia/resumen/alumno/$al1" $null $b }
Espera-Error 404 { Api PATCH "/ia/alertas/$($al[0].id)" @{ estado = "REVISADA" } $b }

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 7 funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
