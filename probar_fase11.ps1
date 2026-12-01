# Prueba de la Fase 11: facturacion electronica SUNAT con SUNAT SIMULADO (no sale a internet).
# La API debe estar iniciada con FACTURACION_SIMULADO=true (en iniciar_api.bat o:  $env:FACTURACION_SIMULADO="true"  antes de arrancar).
# Cubre: configuracion y activacion, boleta, factura, rechazo, error de envio y reintento, anulacion con nota de credito,
# bloqueo de anular un cobro con comprobante vigente, emision automatica, permisos y aislamiento entre colegios.
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase11.ps1 -SuperPassword "TU_CLAVE"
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

function SubeCredenciales($token, $usuario, $clave) {
  $cli = New-Object System.Net.Http.HttpClient
  $cli.DefaultRequestHeaders.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", $token)
  $mp = New-Object System.Net.Http.MultipartFormDataContent
  $mp.Add((New-Object System.Net.Http.StringContent($usuario)), "usuarioSol")
  $mp.Add((New-Object System.Net.Http.StringContent($clave)), "claveSol")
  $resp = $cli.PostAsync("$Base/facturacion/credenciales", $mp).Result
  $txt = $resp.Content.ReadAsStringAsync().Result
  if (-not $resp.IsSuccessStatusCode) { throw "HTTP $([int]$resp.StatusCode): $txt" }
  $txt
}
function Cobra($token, $alumnoId, $cuotaId, $monto) {
  Api POST "/cobranza/pagos" @{ alumnoId = $alumnoId; medio = "YAPE"; referencia = "T$(Get-Random)"; items = @(@{ cuotaId = $cuotaId; monto = $monto }) } $token
}

$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999
$claveSol = "ClaveSolSecreta$suf"

Write-Host "1) Colegios de prueba y datos base"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "00111"; razonSocial = "Colegio F $suf"; adminUsername = "adminF_$suf"; adminEmail = "adminF_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Fela"; adminApellidos = "F"; planCodigo = "PRO" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "00222"; razonSocial = "Colegio G $suf"; adminUsername = "adminG_$suf"; adminEmail = "adminG_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Gina"; adminApellidos = "G"; planCodigo = "PRO" } $t
$a = (Api POST "/auth/login" @{ username = "adminF_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminG_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/academico/plantilla-peru" $null $a
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$suc = (L (Api GET "/sucursales" $null $a))[0]
$g1 = (L (Api GET "/academico/grados" $null $a) | Where-Object { $_.nivel -eq "Primaria" })[0]
$sec = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 30; turno = "MANANA" } $a
$al = NuevoAlumno $a "Lucia"
$apId = NuevoApoderado $a "Marta" $al $suf
$null = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al; seccionId = $sec.id } $a
$cPen = Api POST "/finanzas/conceptos" @{ codigo = "PEN"; nombre = "Pension"; tipo = "PENSION"; montoDefecto = 300 } $a
$null = Api POST "/finanzas/cuotas/generar" @{ anioEscolarId = $anio.id; conceptoId = $cPen.id; cantidad = 6; primerVencimiento = "2027-04-30" } $a
$cuotas = L (Api GET "/finanzas/cuotas?alumnoId=$al" $null $a)
Verifica ($cuotas.Count -eq 6) "6 cuotas de pension generadas"
$q = @($cuotas | Sort-Object id)

Write-Host "2) Configuracion y activacion"
$cfg = Api GET "/facturacion/config" $null $a
Verifica ($cfg.simulado -eq $true) "la API corre con FACTURACION_SIMULADO=true"
if ($cfg.simulado -ne $true) { Write-Host "Reinicie la API con FACTURACION_SIMULADO=true y repita." -ForegroundColor Red; exit 1 }
Verifica ($cfg.config.activo -eq $false -and $cfg.config.ambiente -eq "BETA" -and $cfg.config.afectacion -eq "EXONERADO") "por defecto: inactiva, BETA, exonerado"
$p1 = Cobra $a $al $q[0].id 300
Espera-Error 409 { Api POST "/facturacion/emitir" @{ pagoId = $p1.pago.id; tipo = "BOLETA" } $a }
Espera-Error 400 { Api PUT "/facturacion/config" @{ activo = $true } $a }
Espera-Error 400 { Api PUT "/facturacion/config" @{ serieBoleta = "X001" } $a }
Espera-Error 400 { Api PUT "/facturacion/config" @{ ambiente = "PRODUCCION" } $a }
$null = SubeCredenciales $a "MODDATOS" $claveSol
$null = Api PUT "/facturacion/config" @{ ubigeo = "150101"; departamento = "LIMA"; provincia = "LIMA"; distrito = "LIMA"; direccionFiscal = "AV. PRUEBA 123" } $a
$pr = Api POST "/facturacion/probar" $null $a
Verifica ($pr.ok -eq $true) "la prueba de configuracion pasa ($($pr.detalle))"
$cfg2 = Api PUT "/facturacion/config" @{ activo = $true } $a
Verifica ($cfg2.activo -eq $true) "facturacion activada"
$txtCfg = (Invoke-WebRequest -UseBasicParsing -Uri "$Base/facturacion/config" -Headers @{ Authorization = "Bearer $a" }).Content
Verifica (-not $txtCfg.Contains($claveSol) -and $txtCfg.Contains('"tieneClaveSol":true')) "la clave SOL nunca se devuelve por la API"

Write-Host "3) Boleta aceptada"
$c1 = Api POST "/facturacion/emitir" @{ pagoId = $p1.pago.id; tipo = "BOLETA" } $a
Verifica ($c1.estado -eq "ACEPTADO" -and $c1.serie -eq "B001" -and $c1.numero -eq 1 -and $c1.tipoCodigo -eq "03") "boleta B001-1 aceptada"
Verifica ($c1.clienteTipoDoc -eq "1" -and $c1.clienteNombre -like "*MARTA*") "el cliente por defecto es el apoderado responsable de pago ($($c1.clienteNombre))"
$d1 = Api GET "/facturacion/comprobantes/$($c1.id)" $null $a
Verifica ($d1.tieneCdr -eq $true -and $d1.tieneXml -eq $true -and $d1.hash -and $d1.qrSvg.StartsWith("<svg") -and $d1.leyenda -like "SON: TRESCIENTOS*") "tiene XML, CDR, hash, QR y monto en letras"
$xml = (Invoke-WebRequest -UseBasicParsing -Uri "$Base/facturacion/comprobantes/$($c1.id)/xml" -Headers @{ Authorization = "Bearer $a" }).Content
if ($xml -is [byte[]]) { $xml = [Text.Encoding]::UTF8.GetString($xml) }
Verifica ($xml.Contains("<cbc:ID>B001-1</cbc:ID>") -and $xml.Contains("9997")) "el XML descargado es la boleta B001-1 exonerada"
Espera-Error 409 { Api POST "/facturacion/emitir" @{ pagoId = $p1.pago.id; tipo = "BOLETA" } $a }

Write-Host "4) Factura"
$p2 = Cobra $a $al $q[1].id 300
Espera-Error 400 { Api POST "/facturacion/emitir" @{ pagoId = $p2.pago.id; tipo = "FACTURA" } $a }
$f1 = Api POST "/facturacion/emitir" @{ pagoId = $p2.pago.id; tipo = "FACTURA"; cliente = @{ tipoDoc = "RUC"; nroDoc = "20100070970"; nombre = "Empresa Cliente SAC"; direccion = "Av. Cliente 1" } } $a
Verifica ($f1.estado -eq "ACEPTADO" -and $f1.serie -eq "F001" -and $f1.numero -eq 1 -and $f1.clienteTipoDoc -eq "6") "factura F001-1 aceptada"

Write-Host "5) Rechazo y reemision"
$p3 = Cobra $a $al $q[2].id 300
$r1 = Api POST "/facturacion/emitir" @{ pagoId = $p3.pago.id; tipo = "BOLETA"; cliente = @{ tipoDoc = "DNI"; nroDoc = "12345678"; nombre = "SIMULAR RECHAZO" } } $a
Verifica ($r1.estado -eq "RECHAZADO" -and $r1.codigoSunat -eq "2335") "SUNAT simulado rechaza el comprobante (codigo $($r1.codigoSunat))"
$r2 = Api POST "/facturacion/emitir" @{ pagoId = $p3.pago.id; tipo = "BOLETA"; cliente = @{ tipoDoc = "DNI"; nroDoc = "12345678"; nombre = "Pedro Cliente" } } $a
Verifica ($r2.estado -eq "ACEPTADO") "el cobro rechazado se puede volver a emitir con datos correctos"

Write-Host "6) Error de envio, reintento y cancelacion"
$p4 = Cobra $a $al $q[3].id 300
$e1 = Api POST "/facturacion/emitir" @{ pagoId = $p4.pago.id; tipo = "BOLETA"; cliente = @{ tipoDoc = "DNI"; nroDoc = "12345678"; nombre = "SIMULAR ERROR" } } $a
Verifica ($e1.estado -eq "ERROR_ENVIO" -and $e1.intentos -eq 1) "un resultado incierto en BETA queda en ERROR_ENVIO"
$e2 = Api POST "/facturacion/comprobantes/$($e1.id)/enviar" $null $a
Verifica ($e2.estado -eq "ERROR_ENVIO" -and $e2.intentos -eq 2) "el reintento manual cuenta el intento"
Espera-Error 409 { Api POST "/facturacion/comprobantes/$($c1.id)/enviar" $null $a }
$e3 = Api POST "/facturacion/comprobantes/$($e1.id)/anular" @{ motivo = "Cliente pidio otro documento" } $a
Verifica ($e3.estado -eq "CANCELADO") "un comprobante nunca aceptado se cancela internamente"

Write-Host "7) Anulacion con nota de credito"
Espera-Error 409 { Api POST "/cobranza/pagos/$($p2.pago.id)/anular" @{ motivo = "Intento anular con factura vigente" } $a }
$nc = Api POST "/facturacion/comprobantes/$($c1.id)/anular" @{ motivo = "Error en el monto" } $a
Verifica ($nc.tipoCodigo -eq "07" -and $nc.estado -eq "ACEPTADO" -and $nc.serie -eq "BC01" -and $nc.afectadoId -eq $c1.id) "nota de credito BC01-1 aceptada que referencia la boleta"
$o1 = Api GET "/facturacion/comprobantes/$($c1.id)" $null $a
Verifica ($o1.comprobante.estado -eq "ANULADO") "la boleta original quedo ANULADA"
Espera-Error 409 { Api POST "/facturacion/comprobantes/$($c1.id)/anular" @{ motivo = "Otra vez" } $a }
$null = Api POST "/cobranza/pagos/$($p1.pago.id)/anular" @{ motivo = "Pago equivocado" } $a
Ok "con la boleta anulada ya se puede anular el cobro"

Write-Host "8) Listados y resumen"
$lista = L (Api GET "/facturacion/comprobantes?limite=50" $null $a)
Verifica ($lista.Count -ge 6) "el listado trae los comprobantes ($($lista.Count))"
$ace = L (Api GET "/facturacion/comprobantes?estado=ACEPTADO" $null $a)
Verifica (($ace | Where-Object { $_.estado -ne "ACEPTADO" }).Count -eq 0 -and $ace.Count -ge 3) "el filtro por estado funciona"
$res = Api GET "/facturacion/resumen" $null $a
Verifica ($res.porEstado.PSObject.Properties.Name -contains "ACEPTADO") "el resumen cuenta por estado"
$pend = L (Api GET "/facturacion/pendientes" $null $a)
Ok "cobros sin comprobante: $($pend.Count)"

Write-Host "9) Emision automatica al cobrar"
$null = Api PUT "/facturacion/config" @{ emitirAutomatico = $true } $a
$p5 = Cobra $a $al $q[4].id 300
Start-Sleep -Seconds 4
$d5 = Api GET "/facturacion/pago/$($p5.pago.id)" $null $a
$cs5 = L $d5.comprobantes
Verifica ($cs5.Count -eq 1 -and $cs5[0].estado -eq "ACEPTADO") "el cobro genero su boleta automaticamente ($($cs5[0].serie)-$($cs5[0].numero))"

Write-Host "10) Permisos y aislamiento"
$doc = NuevoUsuario $a "docf" "DOCENTE" $suf
Espera-Error 403 { Api GET "/facturacion/config" $null $doc.accessToken }
$tes = NuevoUsuario $a "tesf" "TESORERIA" $suf
$null = Api GET "/facturacion/comprobantes" $null $tes.accessToken
Espera-Error 403 { Api PUT "/facturacion/config" @{ activo = $false } $tes.accessToken }
Ok "docente sin acceso; tesoreria ve y emite pero no configura"
Espera-Error 404 { Api GET "/facturacion/comprobantes/$($c1.id)" $null $b }
$lb = L (Api GET "/facturacion/comprobantes" $null $b)
Verifica ($lb.Count -eq 0) "el otro colegio no ve estos comprobantes"
$cfgB = Api GET "/facturacion/config" $null $b
Verifica ($cfgB.config.activo -eq $false) "el otro colegio tiene su propia configuracion (inactiva)"

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 11" -ForegroundColor Green } else { Write-Host "$($script:fallas) FALLAS - Fase 11" -ForegroundColor Red; exit 1 }
