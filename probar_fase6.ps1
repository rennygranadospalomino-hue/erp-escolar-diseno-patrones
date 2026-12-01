# Prueba de la Fase 6: comunicados, agenda, mensajeria, notificaciones y portal de apoderados/alumnos.
# Reinicie la API antes (aplica la migracion V12).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase6.ps1 -SuperPassword "TU_CLAVE"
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
function NuevoAlumno($token, $nombre) {
  $dni = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
  (Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = $dni; nombres = $nombre; apellidoPaterno = "Portal"; fechaNacimiento = "2018-04-04"; sexo = "F" } $token).id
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
# En PowerShell 5.1 una lista vacia o de un solo elemento llega de forma distinta: estas funciones la normalizan.
function L($x) { $r = @(); foreach ($i in $x) { $r += $i }; ,$r }
function N($x) { $n = 0; foreach ($i in $x) { if ($i -is [array]) { $n += $i.Count } else { $n++ } }; $n }
function Titulos($lista) { @($lista | ForEach-Object { $_.titulo }) }
$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999
$hoy = (Get-Date).ToString("yyyy-MM-dd")
$vencido = (Get-Date).AddDays(-10).ToString("yyyy-MM-dd")

Write-Host "1) Preparar colegios, estructura, alumnos, apoderados y usuarios"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0071"; razonSocial = "Colegio O $suf"; adminUsername = "adminO_$suf"; adminEmail = "adminO_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Olga"; adminApellidos = "O" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0072"; razonSocial = "Colegio P $suf"; adminUsername = "adminP_$suf"; adminEmail = "adminP_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Pepe"; adminApellidos = "P" } $t
$a = (Api POST "/auth/login" @{ username = "adminO_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminP_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/academico/plantilla-peru" $null $a
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$suc = (Api GET "/sucursales" $null $a)[0]
$g1 = (Api GET "/academico/grados" $null $a | Where-Object { $_.nivel -eq "Primaria" })[0]
$secA = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 30; turno = "MANANA" } $a
$secB = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "B"; capacidad = 30; turno = "MANANA" } $a
$mat = Api POST "/academico/cursos" @{ codigo = "MAT"; nombre = "Matematica" } $a
$p1 = Api POST "/academico/periodos" @{ anioEscolarId = $anio.id; nombre = "Bimestre 1"; orden = 1; fechaInicio = "2027-03-15"; fechaFin = "2027-05-15" } $a
$asM = Api POST "/academico/asignaciones" @{ seccionId = $secA.id; cursoId = $mat.id } $a
$null = Api POST "/academico/horarios" @{ asignacionId = $asM.id; diaSemana = 1; horaInicio = "08:00"; horaFin = "08:45"; aula = "101" } $a
$al1 = NuevoAlumno $a "Uno"; $al2 = NuevoAlumno $a "Dos"
$m1 = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al1; seccionId = $secA.id } $a
$m2 = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al2; seccionId = $secB.id } $a
$ap1 = NuevoApoderado $a "Ana" $al1 $suf
$ap2 = NuevoApoderado $a "Beatriz" $al2 $suf
$null = Api PUT "/notas" @{ asignacionId = $asM.id; periodoId = $p1.id; registros = @(@{ matriculaId = $m1.id; nota = 15 }) } $a
$null = Api PUT "/asistencia" @{ seccionId = $secA.id; fecha = $hoy; registros = @(@{ matriculaId = $m1.id; estado = "TARDANZA"; observacion = "Trafico" }) } $a
$cPen = Api POST "/finanzas/conceptos" @{ codigo = "PEN"; nombre = "Pension"; tipo = "PENSION"; montoDefecto = 300 } $a
$null = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio.id; conceptoId = $cPen.id; cantidad = 1; primerVencimiento = $vencido } $a
$pa = NuevoUsuario $a "papa" "APODERADO" $suf
$pb = NuevoUsuario $a "mama" "APODERADO" $suf
$pal = NuevoUsuario $a "alum" "ALUMNO" $suf
$sec = NuevoUsuario $a "sec" "SECRETARIA" $suf
$doc = NuevoUsuario $a "doc" "DOCENTE" $suf
Ok "colegio O listo con 2 alumnos, 2 apoderados y usuarios de portal"

Write-Host "2) Dar acceso al portal (vincular usuario con apoderado / alumno)"
Espera-Error 400 { Api POST "/portal/vincular" @{ usuarioId = $sec.user.id; apoderadoId = $ap1 } $a }
Espera-Error 400 { Api POST "/portal/vincular" @{ usuarioId = $pa.user.id } $a }
Espera-Error 400 { Api POST "/portal/vincular" @{ usuarioId = $pa.user.id; apoderadoId = $ap1; alumnoId = $al1 } $a }
Espera-Error 403 { Api POST "/portal/vincular" @{ usuarioId = $pa.user.id; apoderadoId = $ap1 } $pa.accessToken }
$null = Api POST "/portal/vincular" @{ usuarioId = $pa.user.id; apoderadoId = $ap1 } $a
Espera-Error 409 { Api POST "/portal/vincular" @{ usuarioId = $pb.user.id; apoderadoId = $ap1 } $a }
Espera-Error 409 { Api POST "/portal/vincular" @{ usuarioId = $pa.user.id; apoderadoId = $ap2 } $a }
$null = Api POST "/portal/vincular" @{ usuarioId = $pb.user.id; apoderadoId = $ap2 } $a
$null = Api POST "/portal/vincular" @{ usuarioId = $pal.user.id; alumnoId = $al1 } $a
Ok "apoderados y alumno vinculados"

Write-Host "3) Portal de apoderados y alumnos"
$hj = L (Api GET "/portal/hijos" $null $pa.accessToken)
Verifica ($hj.Count -eq 1 -and $hj[0].alumnoId -eq $al1 -and $hj[0].seccion -eq "A") "el apoderado A ve solo a su hijo ($($hj.Count))"
$nt = L (Api GET "/portal/hijos/$al1/notas" $null $pa.accessToken)
Verifica ($nt.Count -eq 1 -and [decimal]$nt[0].nota -eq 15 -and $nt[0].curso -eq "Matematica") "notas: Matematica 15"
$as = Api GET "/portal/hijos/$al1/asistencia" $null $pa.accessToken
Verifica ($as.resumen.TARDANZA -eq 1 -and @($as.detalle).Count -eq 1) "asistencia: 1 tardanza"
$de = Api GET "/portal/hijos/$al1/deudas" $null $pa.accessToken
Verifica ([decimal]$de.totalPendiente -eq 300 -and [decimal]$de.totalVencido -eq 300) "deudas: 300 pendientes y vencidos"
$pg = L (Api GET "/portal/hijos/$al1/pagos" $null $pa.accessToken)
Verifica ($pg.Count -eq 0) "aun no hay pagos"
$hr = L (Api GET "/portal/hijos/$al1/horario" $null $pa.accessToken)
Verifica ($hr.Count -eq 1) "horario: 1 clase"
Espera-Error 404 { Api GET "/portal/hijos/$al2/notas" $null $pa.accessToken }
Espera-Error 404 { Api GET "/portal/hijos/$al1/deudas" $null $pb.accessToken }
Espera-Error 404 { Api GET "/portal/hijos/$al2/asistencia" $null $pal.accessToken }
$hjal = L (Api GET "/portal/hijos" $null $pal.accessToken)
Verifica ($hjal.Count -eq 1 -and $hjal[0].alumnoId -eq $al1) "el alumno ve solo su propia ficha"
Espera-Error 403 { Api GET "/portal/hijos" $null $sec.accessToken }
Espera-Error 403 { Api GET "/alumnos" $null $pa.accessToken }
Espera-Error 403 { Api GET "/finanzas/morosidad" $null $pa.accessToken }

Write-Host "4) Comunicados y audiencias"
$todos = Api POST "/comunicaciones/comunicados" @{ titulo = "Reunion general"; cuerpo = "Se convoca a todos."; audiencia = "TODOS"; porCorreo = $true; publicar = $true } $a
Verifica ($todos.notificaciones -eq 5) "comunicado a TODOS: $($todos.notificaciones) correos en cola (esperado 5: 2 apoderados + admin, secretaria y docente)"
$cA = Api POST "/comunicaciones/comunicados" @{ titulo = "Solo seccion A"; cuerpo = "Paseo de la seccion A"; audiencia = "SECCION"; seccionId = $secA.id; porCorreo = $true; publicar = $true } $a
Verifica ($cA.notificaciones -eq 1) "comunicado a la seccion A: $($cA.notificaciones) correo en cola (esperado 1)"
$bor = Api POST "/comunicaciones/comunicados" @{ titulo = "Borrador interno"; cuerpo = "Aun no publicar"; audiencia = "APODERADOS" } $a
Verifica ($bor.notificaciones -eq 0) "el borrador no genera notificaciones"
$lpa = Titulos (Api GET "/comunicaciones/comunicados" $null $pa.accessToken)
$lpb = Titulos (Api GET "/comunicaciones/comunicados" $null $pb.accessToken)
Verifica (($lpa -contains "Reunion general") -and ($lpa -contains "Solo seccion A") -and -not ($lpa -contains "Borrador interno")) "el apoderado A ve el general y el de su seccion, no el borrador"
Verifica (($lpb -contains "Reunion general") -and -not ($lpb -contains "Solo seccion A")) "el apoderado B no ve el de la seccion A"
$ladm = L (Api GET "/comunicaciones/comunicados" $null $a)
Verifica ($ladm.Count -eq 3) "el administrador ve los 3 (borrador incluido)"
Espera-Error 409 { Api POST "/comunicaciones/comunicados/$($todos.id)/publicar" $null $a }
$null = Api POST "/comunicaciones/comunicados/$($cA.id)/leido" $null $pa.accessToken
$mi = (Api GET "/comunicaciones/comunicados" $null $pa.accessToken | Where-Object { $_.titulo -eq "Solo seccion A" })
Verifica ($mi.leido -eq $true) "queda marcado como leido"
$adm = (Api GET "/comunicaciones/comunicados" $null $a | Where-Object { $_.titulo -eq "Solo seccion A" })
Verifica ($adm.lecturas -eq 1) "el administrador ve 1 lectura"
Espera-Error 404 { Api POST "/comunicaciones/comunicados/$($cA.id)/leido" $null $pb.accessToken }
Espera-Error 403 { Api POST "/comunicaciones/comunicados" @{ titulo = "Intruso"; cuerpo = "x"; audiencia = "TODOS" } $pa.accessToken }
Espera-Error 400 { Api POST "/comunicaciones/comunicados" @{ titulo = "X"; cuerpo = "x"; audiencia = "MARCIANOS" } $a }
Espera-Error 400 { Api POST "/comunicaciones/comunicados" @{ titulo = "X"; cuerpo = "x"; audiencia = "SECCION" } $a }
Espera-Error 400 { Api POST "/comunicaciones/comunicados" @{ titulo = "X"; cuerpo = "x"; audiencia = "SECCION"; seccionId = 999999 } $a }
Espera-Error 409 { Api DELETE "/comunicaciones/comunicados/$($cA.id)" $null $a }
$null = Api DELETE "/comunicaciones/comunicados/$($bor.id)" $null $a
Ok "se elimino el borrador"
$null = Api POST "/comunicaciones/comunicados/$($cA.id)/archivar" $null $a
$lpa = Titulos (Api GET "/comunicaciones/comunicados" $null $pa.accessToken)
Verifica (-not ($lpa -contains "Solo seccion A")) "un comunicado archivado deja de verse en el portal"

Write-Host "5) Agenda"
$f5 = (Get-Date).AddDays(5).ToString("yyyy-MM-dd")
$null = Api POST "/comunicaciones/agenda" @{ titulo = "Dia del logro"; fechaInicio = $f5; hora = "09:00"; lugar = "Patio"; audiencia = "TODOS" } $a
$null = Api POST "/comunicaciones/agenda" @{ titulo = "Paseo seccion B"; fechaInicio = $f5; audiencia = "SECCION"; seccionId = $secB.id } $a
Espera-Error 400 { Api POST "/comunicaciones/agenda" @{ titulo = "Mal"; fechaInicio = $f5; fechaFin = $hoy } $a }
Espera-Error 403 { Api POST "/comunicaciones/agenda" @{ titulo = "Intruso"; fechaInicio = $f5 } $pa.accessToken }
$ea = Titulos (Api GET "/comunicaciones/agenda" $null $pa.accessToken)
$eb = Titulos (Api GET "/comunicaciones/agenda" $null $pb.accessToken)
Verifica (($ea -contains "Dia del logro") -and -not ($ea -contains "Paseo seccion B")) "el apoderado A ve el evento general y no el de la seccion B"
Verifica (($eb -contains "Dia del logro") -and ($eb -contains "Paseo seccion B")) "el apoderado B ve ambos eventos"

Write-Host "6) Mensajeria interna"
$cts = L (Api GET "/comunicaciones/mensajes/contactos" $null $pa.accessToken)
Verifica (@($cts | Where-Object { $_.id -eq $pb.user.id }).Count -eq 0 -and @($cts | Where-Object { $_.id -eq $sec.user.id }).Count -eq 1) "un apoderado solo puede escribir al personal (no a otros apoderados)"
Espera-Error 400 { Api POST "/comunicaciones/mensajes" @{ aUsuarioId = $pb.user.id; asunto = "Hola"; cuerpo = "x" } $pa.accessToken }
Espera-Error 400 { Api POST "/comunicaciones/mensajes" @{ aUsuarioId = $pa.user.id; asunto = "Yo"; cuerpo = "x" } $pa.accessToken }
$msg = Api POST "/comunicaciones/mensajes" @{ aUsuarioId = $sec.user.id; asunto = "Consulta de pension"; cuerpo = "Quisiera confirmar la fecha de pago." } $pa.accessToken
$nl = Api GET "/comunicaciones/mensajes/no-leidos" $null $sec.accessToken
Verifica ($nl.noLeidos -eq 1) "la secretaria tiene 1 mensaje sin leer"
Espera-Error 404 { Api GET "/comunicaciones/mensajes/$($msg.id)" $null $pb.accessToken }
$leido = Api GET "/comunicaciones/mensajes/$($msg.id)" $null $sec.accessToken
$nl = Api GET "/comunicaciones/mensajes/no-leidos" $null $sec.accessToken
Verifica ($nl.noLeidos -eq 0 -and $leido.de -ne $null) "al abrirlo queda leido"
$null = Api POST "/comunicaciones/mensajes" @{ aUsuarioId = $pa.user.id; asunto = "Re: Consulta"; cuerpo = "Vence el 5." } $sec.accessToken
$rec = L (Api GET "/comunicaciones/mensajes?tipo=recibidos" $null $pa.accessToken)
$enviados = L (Api GET "/comunicaciones/mensajes?tipo=enviados" $null $pa.accessToken)
Verifica ($rec.Count -eq 1 -and $enviados.Count -eq 1) "bandejas: 1 recibido y 1 enviado"
$null = Api DELETE "/comunicaciones/mensajes/$($msg.id)" $null $pa.accessToken
$enviados = L (Api GET "/comunicaciones/mensajes?tipo=enviados" $null $pa.accessToken)
$recS = L (Api GET "/comunicaciones/mensajes?tipo=recibidos" $null $sec.accessToken)
Verifica ($enviados.Count -eq 0 -and $recS.Count -eq 1) "eliminar solo lo oculta para quien lo elimina"

Write-Host "7) Cola de notificaciones y recordatorios de cobranza"
Espera-Error 403 { Api GET "/comunicaciones/notificaciones" $null $doc.accessToken }
Espera-Error 403 { Api POST "/comunicaciones/notificaciones/procesar" $null $pa.accessToken }
$r = Api GET "/comunicaciones/notificaciones/resumen" $null $a
Verifica ($r.PENDIENTE -eq 6) "pendientes en cola: $($r.PENDIENTE) (esperado 6)"
$rc = Api POST "/comunicaciones/notificaciones/recordatorios-cobranza?canal=EMAIL" $null $a
Verifica ($rc.encoladas -eq 2) "recordatorios de cuota vencida: $($rc.encoladas) (esperado 2)"
$rc = Api POST "/comunicaciones/notificaciones/recordatorios-cobranza?canal=EMAIL" $null $a
Verifica ($rc.encoladas -eq 0) "repetir no duplica los recordatorios"
Espera-Error 400 { Api POST "/comunicaciones/notificaciones/recordatorios-cobranza?canal=PALOMA" $null $a }
$rw = Api POST "/comunicaciones/notificaciones/recordatorios-cobranza?canal=WHATSAPP" $null $a
Verifica ($rw.encoladas -eq 2) "recordatorios por WhatsApp: $($rw.encoladas) (esperado 2)"
$pr = Api POST "/comunicaciones/notificaciones/procesar" $null $a
Verifica ($pr.procesadas -eq 10 -and $pr.enviadas -eq 10 -and $pr.modo -eq "SIMULADO") "cola procesada en modo $($pr.modo): $($pr.enviadas) de $($pr.procesadas)"
$r = Api GET "/comunicaciones/notificaciones/resumen" $null $a
Verifica ($r.PENDIENTE -eq 0 -and $r.ENVIADA -eq 10) "no quedan pendientes ($($r.ENVIADA) enviadas)"

Write-Host "8) Aislamiento entre colegios"
Verifica ((N (Api GET "/comunicaciones/comunicados" $null $b)) -eq 0) "el colegio P no ve comunicados de O"
Verifica ((N (Api GET "/comunicaciones/notificaciones" $null $b)) -eq 0) "el colegio P no ve notificaciones de O"
Verifica ((N (Api GET "/comunicaciones/agenda" $null $b)) -eq 0) "el colegio P no ve la agenda de O"
$pp = NuevoUsuario $b "padrep" "APODERADO" $suf
Espera-Error 400 { Api POST "/portal/vincular" @{ usuarioId = $pp.user.id; apoderadoId = $ap1 } $b }
Espera-Error 400 { Api POST "/comunicaciones/comunicados" @{ titulo = "X"; cuerpo = "x"; audiencia = "SECCION"; seccionId = $secA.id } $b }
Espera-Error 404 { Api GET "/portal/hijos/$al1/notas" $null $pp.accessToken }

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 6 funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
