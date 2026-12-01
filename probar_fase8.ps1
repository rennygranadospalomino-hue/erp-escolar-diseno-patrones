# Prueba de la Fase 8 (SaaS): planes y limites, modulos por plan, suscripciones, facturacion recurrente,
# suspension por impago, registro autoservicio, marca blanca/subdominio y panel de plataforma.
# Reinicie la API antes (aplica la migracion V14).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase8.ps1 -SuperPassword "TU_CLAVE"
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
$d0 = Get-Date
$fecha8 = $d0.AddDays(8).ToString("yyyy-MM-dd")
$fecha31 = $d0.AddDays(31).ToString("yyyy-MM-dd")

Write-Host "1) Planes y alta de colegios"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$planes = L (Api GET "/saas/planes" $null $t)
$basico = $planes | Where-Object { $_.codigo -eq "BASICO" }
$pro = $planes | Where-Object { $_.codigo -eq "PRO" }
Verifica ($planes.Count -ge 3 -and $basico -and $pro) "existen los planes Basico, Pro y Enterprise"
Verifica (($basico.funciones -notcontains "IA") -and ($pro.funciones -contains "IA")) "Basico no incluye IA y Pro si"
$sId = (Api POST "/empresas" @{ ruc = "20$suf" + "0091"; razonSocial = "Colegio S $suf"; adminUsername = "adminS_$suf"; adminEmail = "adminS_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Sara"; adminApellidos = "S"; planCodigo = "BASICO" } $t).id
$tId = (Api POST "/empresas" @{ ruc = "20$suf" + "0092"; razonSocial = "Colegio T $suf"; adminUsername = "adminT_$suf"; adminEmail = "adminT_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Tito"; adminApellidos = "T" } $t).id
$s = (Api POST "/auth/login" @{ username = "adminS_$suf"; password = "Clave12345" } $null).accessToken
$a = (Api POST "/auth/login" @{ username = "adminT_$suf"; password = "Clave12345" } $null).accessToken
$ms = Api GET "/suscripcion/mi" $null $s
Verifica ($ms.plan -eq "BASICO" -and $ms.estado -eq "TRIAL" -and -not $ms.bloqueada) "el colegio S inicia en prueba con plan Basico"
Verifica ($ms.limites.alumnos -eq 300 -and $ms.limites.sedes -eq 1 -and $ms.uso.usuarios -eq 1 -and $ms.uso.alumnos -eq 0) "limites 300/1/15 y uso inicial (1 usuario)"
$mt = Api GET "/suscripcion/mi" $null $a
Verifica ($mt.plan -eq "PRO" -and $mt.estado -eq "TRIAL") "sin indicar plan, el colegio T inicia en prueba con plan Pro"

Write-Host "2) Modulos segun el plan"
$null = Api POST "/academico/plantilla-peru" $null $s
$null = Api GET "/finanzas/conceptos" $null $s
Ok "Basico accede a academico y finanzas"
Espera-Error 402 { Api GET "/ia/morosidad" $null $s }
Espera-Error 402 { Api GET "/crm/leads" $null $s }
Espera-Error 402 { Api GET "/rrhh/empleados" $null $s }
Espera-Error 402 { Api GET "/comunicaciones/comunicados" $null $s }
$null = Api GET "/ia/morosidad" $null $a
$null = Api GET "/crm/leads" $null $a
Ok "Pro accede a todos los modulos"

Write-Host "3) Limites del plan (se bajan temporalmente los de Basico para probarlos)"
Espera-Error 402 { Api POST "/sucursales" @{ codigo = "SEDE2"; nombre = "Segunda sede"; esPrincipal = $false } $s }
$null = Api POST "/sucursales" @{ codigo = "SEDE2"; nombre = "Segunda sede"; esPrincipal = $false } $a
Ok "Pro permite varias sedes; Basico (1 sede) no"
$null = Api PUT "/saas/planes/$($basico.id)" @{ nombre = $basico.nombre; descripcion = $basico.descripcion; precioMensual = $basico.precioMensual; maxAlumnos = 2; maxSedes = 1; maxUsuarios = 2; funciones = @($basico.funciones) } $t
$null = NuevoAlumno $s "Uno"; $null = NuevoAlumno $s "Dos"
Espera-Error 402 { NuevoAlumno $s "Tres" }
$null = Api POST "/usuarios" @{ username = "sec1_$suf"; email = "sec1_$suf@test.pe"; password = "Clave12345"; nombres = "Sec"; apellidos = "Uno"; roles = @("SECRETARIA") } $s
Espera-Error 402 { Api POST "/usuarios" @{ username = "sec2_$suf"; email = "sec2_$suf@test.pe"; password = "Clave12345"; nombres = "Sec"; apellidos = "Dos"; roles = @("SECRETARIA") } $s }
$null = Api POST "/usuarios" @{ username = "fam_$suf"; email = "fam_$suf@test.pe"; password = "Clave12345"; nombres = "Fam"; apellidos = "Ilia"; roles = @("APODERADO") } $s
Ok "limite de alumnos y de usuarios del personal; las cuentas de familias no cuentan"
$ms = Api GET "/suscripcion/mi" $null $s
Verifica ($ms.uso.alumnos -eq 2 -and $ms.uso.usuarios -eq 2) "el uso se muestra en Mi plan"
foreach ($i in 1..3) { $null = NuevoAlumno $a "T$i" }
Espera-Error 409 { Api POST "/saas/colegios/$tId/plan" @{ planCodigo = "BASICO"; ciclo = "MENSUAL" } $t }
Ok "no se puede bajar a un plan cuyos limites el colegio ya supera"
Espera-Error 400 { Api PUT "/saas/planes/$($basico.id)" @{ nombre = "X"; precioMensual = 1; maxAlumnos = 0; funciones = @("ACADEMICO") } $t }
Espera-Error 400 { Api PUT "/saas/planes/$($basico.id)" @{ nombre = "X"; precioMensual = 1; funciones = @("MAGIA") } $t }
$null = Api PUT "/saas/planes/$($basico.id)" @{ nombre = $basico.nombre; descripcion = $basico.descripcion; precioMensual = $basico.precioMensual; maxAlumnos = $basico.maxAlumnos; maxSedes = $basico.maxSedes; maxUsuarios = $basico.maxUsuarios; funciones = @($basico.funciones) } $t
$b2 = (L (Api GET "/saas/planes" $null $t)) | Where-Object { $_.codigo -eq "BASICO" }
Verifica ($b2.maxAlumnos -eq 300 -and $b2.maxUsuarios -eq 15) "limites de Basico restaurados"

Write-Host "4) Activar un plan y facturar"
$r = Api POST "/saas/colegios/$sId/plan" @{ planCodigo = "PRO"; ciclo = "MENSUAL" } $t
Verifica ($r.estado -eq "ACTIVA" -and $r.facturasGeneradas -eq 1 -and [decimal]$r.precio -eq [decimal]$pro.precioMensual) "S pasa a Pro: activa, 1 factura de $($r.precio)"
$f = L (Api GET "/suscripcion/facturas" $null $s)
Verifica ($f.Count -eq 1 -and $f[0].estado -eq "PENDIENTE" -and $f[0].empresaId -eq $sId) "el colegio ve su factura pendiente (y solo la suya)"
$null = Api GET "/ia/morosidad" $null $s
Ok "al pasar a Pro obtiene el modulo de IA"
Espera-Error 400 { Api POST "/saas/facturas/$($f[0].id)/pagar" @{ medio = "NADA" } $t }

Write-Host "5) Suspension por impago y reactivacion con el pago"
$p = Api POST "/saas/procesar?fecha=$fecha8" $null $t
Verifica ($p.suspendidas -ge 1) "el proceso suspende por impago ($($p.suspendidas))"
Espera-Error 402 { Api GET "/alumnos" $null $s }
Espera-Error 402 { Api GET "/finanzas/conceptos" $null $s }
$ms = Api GET "/suscripcion/mi" $null $s
Verifica ($ms.bloqueada -and $ms.estado -eq "SUSPENDIDA" -and $ms.mensaje -like "*suspendido*") "Mi plan sigue accesible y explica la suspension"
$f = L (Api GET "/suscripcion/facturas" $null $s)
Verifica ($f.Count -eq 1) "las facturas siguen visibles para regularizar"
$pg = Api POST "/saas/facturas/$($f[0].id)/pagar" @{ medio = "TRANSFERENCIA"; referencia = "OP-$suf" } $t
Verifica ($pg.estado -eq "PAGADA" -and $pg.reactivada) "al registrar el pago se reactiva el servicio"
$null = Api GET "/alumnos" $null $s
Ok "S vuelve a operar"
Espera-Error 409 { Api POST "/saas/facturas/$($f[0].id)/pagar" @{ medio = "EFECTIVO" } $t }

Write-Host "6) Cobro recurrente y prueba vencida"
$uId = (Api POST "/empresas" @{ ruc = "20$suf" + "0093"; razonSocial = "Colegio U $suf"; adminUsername = "adminU_$suf"; adminEmail = "adminU_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Ursula"; adminApellidos = "U"; planCodigo = "BASICO" } $t).id
$u = (Api POST "/auth/login" @{ username = "adminU_$suf"; password = "Clave12345" } $null).accessToken
$p = Api POST "/saas/procesar?fecha=$fecha31" $null $t
Verifica ($p.facturasGeneradas -ge 1) "se genera la factura del segundo periodo ($($p.facturasGeneradas))"
$f = L (Api GET "/suscripcion/facturas" $null $s)
Verifica ($f.Count -eq 2) "S tiene 2 facturas (periodos distintos)"
$p2 = Api POST "/saas/procesar?fecha=$fecha31" $null $t
Verifica ($p2.facturasGeneradas -eq 0) "repetir el proceso no duplica facturas"
$ms = Api GET "/suscripcion/mi" $null $s
Verifica (-not $ms.bloqueada) "S no se suspende: su segunda factura aun esta dentro del plazo"
Espera-Error 402 { Api GET "/alumnos" $null $u }
Espera-Error 402 { Api GET "/alumnos" $null $a }
$mu = Api GET "/suscripcion/mi" $null $u
Verifica ($mu.bloqueada -and $mu.mensaje -like "*prueba*") "las pruebas vencidas (U y T) quedan bloqueadas: $($mu.mensaje)"
Espera-Error 409 { Api POST "/saas/colegios/$uId/reactivar" $null $t }
$e = Api POST "/saas/colegios/$tId/extender-prueba?dias=30" $null $t
Verifica ($e.finPrueba) "se extiende la prueba de T hasta $($e.finPrueba)"
$null = Api GET "/alumnos" $null $a
Ok "T vuelve a operar"
Espera-Error 400 { Api POST "/saas/colegios/$tId/extender-prueba?dias=500" $null $t }
$r = Api POST "/saas/colegios/$uId/plan" @{ planCodigo = "BASICO"; ciclo = "ANUAL" } $t
Verifica ([decimal]$r.precio -eq [decimal]$basico.precioMensual * 10) "plan anual = 10 meses ($($r.precio))"
$null = Api GET "/alumnos" $null $u
Ok "U activo tras elegir plan"

Write-Host "7) Suspension manual, cancelacion y permisos"
Espera-Error 400 { Api POST "/saas/colegios/$sId/suspender" @{ motivo = "" } $t }
$null = Api POST "/saas/colegios/$sId/suspender" @{ motivo = "Acuerdo comercial" } $t
Espera-Error 402 { Api GET "/alumnos" $null $s }
$null = Api POST "/saas/colegios/$sId/reactivar" $null $t
$null = Api GET "/alumnos" $null $s
Ok "suspension manual y reactivacion"
$null = Api POST "/saas/colegios/$uId/cancelar" @{ motivo = "Baja solicitada" } $t
Espera-Error 402 { Api GET "/alumnos" $null $u }
Espera-Error 409 { Api POST "/saas/colegios/$uId/reactivar" $null $t }
Espera-Error 403 { Api GET "/saas/resumen" $null $s }
Espera-Error 403 { Api POST "/saas/procesar" $null $s }
Espera-Error 403 { Api POST "/saas/colegios/$sId/suspender" @{ motivo = "x" } $s }
$null = Api POST "/usuarios" @{ username = "secx_$suf"; email = "secx_$suf@test.pe"; password = "Clave12345"; nombres = "Sec"; apellidos = "X"; roles = @("SECRETARIA") } $s
$sx = (Api POST "/auth/login" @{ username = "secx_$suf"; password = "Clave12345" } $null).accessToken
Espera-Error 403 { Api GET "/suscripcion/facturas" $null $sx }
$mx = Api GET "/suscripcion/mi" $null $sx
Verifica ($mx.plan -eq "PRO" -and -not $mx.uso) "el personal ve el plan pero no el uso ni las facturas"
$res = Api GET "/saas/resumen" $null $t
Verifica ($res.colegios -ge 3 -and $res.porEstado.ACTIVA -ge 1 -and [decimal]$res.ingresoMensualRecurrente -gt 0) "el panel de plataforma muestra metricas: $($res.colegios) colegios, MRR $($res.ingresoMensualRecurrente)"
$col = L (Api GET "/saas/colegios" $null $t)
$cs = $col | Where-Object { $_.empresaId -eq $sId }
Verifica ($cs.planCodigo -eq "PRO" -and $cs.alumnos -eq 2) "la lista de colegios trae plan y uso"
$fp = L (Api GET "/saas/facturas?estado=PENDIENTE" $null $t)
Verifica ((@($fp | Where-Object { $_.estado -ne "PENDIENTE" })).Count -eq 0 -and $fp.Count -ge 1) "el panel lista las facturas pendientes"

Write-Host "8) Registro autoservicio"
$ruc = "20" + [string](Get-Random -Minimum 100000000 -Maximum 999999999)
$reg = @{ ruc = $ruc; razonSocial = "Colegio Autoservicio $suf"; email = "auto_$suf@test.pe"; adminUsername = "auto_$suf"; adminPassword = "Clave12345"; adminNombres = "Aurora"; adminApellidos = "Auto"; aceptaTerminos = $true }
Espera-Error 400 { Api POST "/public/registro" @{ ruc = "123"; razonSocial = "X"; email = "x@test.pe"; adminUsername = "xx"; adminPassword = "Clave12345"; adminNombres = "X"; adminApellidos = "X"; aceptaTerminos = $true } $null }
Espera-Error 400 { Api POST "/public/registro" @{ ruc = $ruc; razonSocial = "X"; email = "x@test.pe"; adminUsername = "xxx"; adminPassword = "Clave12345"; adminNombres = "X"; adminApellidos = "X"; aceptaTerminos = $false } $null }
$mal = $reg.Clone(); $mal.planCodigo = "ENTERPRISE"
Espera-Error 400 { Api POST "/public/registro" $mal $null }
$pl = L (Api GET "/public/planes" $null $null)
Verifica ($pl.Count -ge 3) "el catalogo de planes es publico"
$ok = Api POST "/public/registro" $reg $null
Verifica ($ok.empresaId -and $ok.plan -eq "PRO" -and $ok.pruebaHasta) "colegio registrado sin sesion: prueba hasta $($ok.pruebaHasta)"
Espera-Error 409 { Api POST "/public/registro" $reg $null }
$n = (Api POST "/auth/login" @{ username = "auto_$suf"; password = "Clave12345" } $null).accessToken
$niv = L (Api GET "/academico/niveles" $null $n)
Verifica ($niv.Count -eq 3) "el colegio nuevo ya trae niveles y grados del Peru"
$mn = Api GET "/suscripcion/mi" $null $n
Verifica ($mn.estado -eq "TRIAL" -and $mn.plan -eq "PRO") "queda en prueba con plan Pro"

Write-Host "9) Marca blanca y subdominio"
Espera-Error 402 { Api PUT "/suscripcion/marca" @{ subdominio = "cole$suf" } $s }
Espera-Error 402 { Api PUT "/suscripcion/marca" @{ colorPrimario = "#aa0000" } $s }
$r = Api POST "/saas/colegios/$tId/plan" @{ planCodigo = "ENTERPRISE"; ciclo = "MENSUAL" } $t
Verifica ($r.estado -eq "ACTIVA") "T pasa a Enterprise"
Espera-Error 400 { Api PUT "/suscripcion/marca" @{ colorPrimario = "rojo" } $a }
Espera-Error 400 { Api PUT "/suscripcion/marca" @{ subdominio = "admin" } $a }
Espera-Error 400 { Api PUT "/suscripcion/marca" @{ logoUrl = "javascript:alert(1)" } $a }
$null = Api PUT "/suscripcion/marca" @{ subdominio = "cole$suf"; colorPrimario = "#aa0000"; nombreApp = "Colegio T $suf"; logoUrl = "https://ejemplo.pe/logo.png" } $a
$mp = Api GET "/public/marca?subdominio=cole$suf" $null $null
Verifica ($mp.encontrada -and $mp.colorPrimario -eq "#aa0000" -and $mp.nombreApp -eq "Colegio T $suf") "la pantalla de ingreso puede personalizarse por subdominio"
Espera-Error 409 { Api PUT "/saas/colegios/$sId/marca" @{ subdominio = "cole$suf" } $t }
$mx2 = Api GET "/public/marca?subdominio=noexiste$suf" $null $null
Verifica (-not $mx2.encontrada) "un subdominio desconocido no devuelve datos"
$null = Api PUT "/saas/colegios/$sId/marca" @{ subdominio = "sede$suf" } $t
$ms2 = Api GET "/public/marca?subdominio=sede$suf" $null $null
Verifica ($ms2.encontrada -and -not $ms2.colorPrimario) "sin marca blanca solo se expone el nombre del colegio"

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 8 funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
