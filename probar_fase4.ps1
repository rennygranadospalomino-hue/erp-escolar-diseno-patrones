# Prueba de la Fase 4 (CRM y admision). La API debe estar arrancada.
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase4.ps1 -SuperPassword "MiClaveNueva123"
param(
  [string]$Base = "http://127.0.0.1:5090/api/v1",
  [string]$SuperUser = "superadmin",
  [string]$SuperPassword = "MiClaveNueva123"
)
$ErrorActionPreference = "Stop"
$script:ok = 0; $script:fallos = 0
function Api($method, $path, $body, $token) {
  $h = @{}
  if ($token) { $h["Authorization"] = "Bearer $token" }
  $p = @{ Method = $method; Uri = "$Base$path"; Headers = $h; ContentType = "application/json; charset=utf-8" }
  if ($body) { $p.Body = [System.Text.Encoding]::UTF8.GetBytes(($body | ConvertTo-Json -Depth 8)) }
  try { $r = Invoke-RestMethod @p; $r }
  catch { if ($_.ErrorDetails) { Write-Host "  [servidor: $method $path -> $($_.ErrorDetails.Message)]" -ForegroundColor Yellow }; throw }
}
function Check($nombre, [bool]$cond) {
  if ($cond) { $script:ok++; Write-Host "  OK  $nombre" -ForegroundColor Green }
  else { $script:fallos++; Write-Host "  FALLA  $nombre" -ForegroundColor Red }
}
function Falla($nombre, [scriptblock]$bloque) {
  $dio = $false
  try { $null = & $bloque } catch { $dio = $true }
  Check $nombre $dio
}

$sa = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$suf = Get-Random -Minimum 100000 -Maximum 999999
Write-Host "Creando empresa de prueba..."
$null = Api POST "/empresas" @{ ruc = "20$suf" + "041"; razonSocial = "Colegio CRM $suf"; adminUsername = "crm_$suf"; adminEmail = "crm_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Ana"; adminApellidos = "Crm" } $sa
$t = (Api POST "/auth/login" @{ username = "crm_$suf"; password = "Clave12345" } $null).accessToken
$null = Api POST "/academico/plantilla-peru" $null $t
$grados = @(Api GET "/academico/grados" $null $t)

Write-Host "Prospectos"
$l = Api POST "/crm/leads" @{ apoderadoNombres = "Rosa"; apoderadoApellidos = "Quispe Mamani"; telefono = "987654321"; alumnoNombres = "Mateo"; alumnoApellidos = "Quispe Rojas"; gradoId = $grados[0].id; canal = "WEB" } $t
Check "lead creado con codigo" ($l.id -gt 0)
Falla "sin telefono ni correo se rechaza" { Api POST "/crm/leads" @{ apoderadoNombres = "X"; alumnoNombres = "Y"; canal = "WEB" } $t }
$null = Api PATCH "/crm/leads/$($l.id)/etapa?valor=VISITA" @{} $t
$null = Api POST "/crm/leads/$($l.id)/interacciones" @{ tipo = "LLAMADA"; detalle = "Primer contacto" } $t
$null = Api POST "/crm/leads/$($l.id)/tareas" @{ titulo = "Agendar visita"; vence = (Get-Date).AddDays(1).ToString("yyyy-MM-dd") } $t
$d = Api GET "/crm/leads/$($l.id)" $null $t
Check "etapa VISITA" ($d.lead.etapa -eq "VISITA")
Check "2 interacciones (nota de etapa + llamada) y 1 tarea" (@($d.interacciones).Count -eq 2 -and @($d.tareas).Count -eq 1)
$tp = @(Api GET "/crm/tareas?mias=true" $null $t)
Check "tarea pendiente listada" ($tp.Count -ge 1)
$null = Api PATCH "/crm/tareas/$($tp[0].id)?hecha=true" @{} $t
Check "tarea completada" (@(Api GET "/crm/tareas?mias=true" $null $t).Count -eq 0)

Write-Host "Perder y reabrir"
$l2 = Api POST "/crm/leads" @{ apoderadoNombres = "Luis"; telefono = "987000111"; alumnoNombres = "Ana"; canal = "REFERIDO" } $t
$null = Api POST "/crm/leads/$($l2.id)/perder" @{ motivo = "Otro colegio" } $t
Check "perdido" ((Api GET "/crm/leads/$($l2.id)" $null $t).lead.estado -eq "PERDIDO")
$null = Api POST "/crm/leads/$($l2.id)/reabrir" @{} $t
Check "reabierto" ((Api GET "/crm/leads/$($l2.id)" $null $t).lead.estado -eq "ABIERTO")

Write-Host "Conversion a alumno y matricula"
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $t
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $t
$suc = @(Api GET "/sucursales" $null $t)[0]
$sec = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $grados[0].id; nombre = "A"; capacidad = 10; turno = "MANANA" } $t
$conv = @{ alumnoTipoDoc = "DNI"; alumnoNroDoc = "7$suf" + "1"; alumnoApellidoPaterno = "Quispe"; alumnoApellidoMaterno = "Rojas"; fechaNacimiento = "2019-05-05"; sexo = "M"; apoderadoTipoDoc = "DNI"; apoderadoNroDoc = "4$suf" + "2"; apoderadoApellidoPaterno = "Quispe"; apoderadoApellidoMaterno = "Mamani"; parentesco = "MADRE"; anioEscolarId = $anio.id; seccionId = $sec.id }
$r = Api POST "/crm/leads/$($l.id)/convertir" $conv $t
Check "alumno creado" ($r.alumnoId -gt 0)
Check "matricula creada" ($r.matriculaId -gt 0)
Check "lead GANADO" ((Api GET "/crm/leads/$($l.id)" $null $t).lead.estado -eq "GANADO")
Falla "no se convierte dos veces" { Api POST "/crm/leads/$($l.id)/convertir" $conv $t }

Write-Host "Resumen"
$res = Api GET "/crm/resumen" $null $t
Check "resumen: 1 ganado" ($res.ganados -eq 1)
Check "resumen: conversion > 0" ($res.conversion -gt 0)
Check "embudo con 5 etapas" (@($res.embudo).Count -eq 5)

Write-Host ""
if ($script:fallos -eq 0) { Write-Host "TODO OK - Fase 4 ($($script:ok) comprobaciones)" -ForegroundColor Green }
else { Write-Host "$($script:fallos) FALLAS, $($script:ok) OK" -ForegroundColor Red }
