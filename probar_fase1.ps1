# Prueba de punta a punta de la Fase 1 (API arrancada con iniciar_api.bat).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase1.ps1 -SuperPassword "CLAVE_MOSTRADA_EN_CONSOLA"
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
  if ($body) { $p.Body = ($body | ConvertTo-Json -Depth 6) }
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
$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999

Write-Host "1) Login superadmin"
$sa = Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null
$t = $sa.accessToken
Write-Host "  ok, permisos: $($sa.user.permisos.Count)" -ForegroundColor Green

Write-Host "2) Crear dos colegios (empresa + sede + administrador)"
$e1 = Api POST "/empresas" @{ ruc = "20$suf" + "0001"; razonSocial = "Colegio Uno $suf"; adminUsername = "admin1_$suf"; adminEmail = "admin1_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Ana"; adminApellidos = "Uno" } $t
$e2 = Api POST "/empresas" @{ ruc = "20$suf" + "0002"; razonSocial = "Colegio Dos $suf"; adminUsername = "admin2_$suf"; adminEmail = "admin2_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Beto"; adminApellidos = "Dos" } $t
Write-Host "  ok, ids $($e1.id) y $($e2.id)" -ForegroundColor Green

Write-Host "3) Login como administrador del colegio 1"
$a1 = (Api POST "/auth/login" @{ username = "admin1_$suf"; password = "Clave12345" } $null).accessToken
$a2 = (Api POST "/auth/login" @{ username = "admin2_$suf"; password = "Clave12345" } $null).accessToken

Write-Host "4) Sucursales y usuarios del colegio 1"
$s = Api POST "/sucursales" @{ codigo = "NORTE"; nombre = "Sede Norte"; esPrincipal = $false } $a1
$u = Api POST "/usuarios" @{ username = "docente_$suf"; email = "docente_$suf@test.pe"; password = "Clave12345"; nombres = "Carla"; apellidos = "Docente"; roles = @("DOCENTE"); sucursalIds = @($s.id) } $a1
$lista = Api GET "/usuarios" $null $a1
Write-Host "  ok, usuarios del colegio 1: $($lista.Count) (esperado 2)" -ForegroundColor Green

Write-Host "5) Aislamiento entre colegios (deben fallar)"
Espera-Error 404 { Api GET "/usuarios/$($u.id)" $null $a2 }
Espera-Error 403 { Api GET "/empresas" $null $a1 }
Espera-Error 403 { Api POST "/usuarios" @{ username = "x$suf"; email = "x$suf@test.pe"; password = "Clave12345"; nombres = "X"; apellidos = "Y"; roles = @("SUPERADMIN") } $a1 }
Espera-Error 401 { Api GET "/usuarios" $null $null }

Write-Host "6) Auditoria del colegio 1"
$aud = Api GET "/auditoria?limite=10" $null $a1
Write-Host "  ok, registros: $($aud.Count)" -ForegroundColor Green

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 1 funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
