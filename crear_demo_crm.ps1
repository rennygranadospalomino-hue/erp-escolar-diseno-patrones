# Carga prospectos de DEMOSTRACION para ver la pantalla de Admision. La API debe estar arrancada.
# Uso:  powershell -ExecutionPolicy Bypass -File .\crear_demo_crm.ps1
param(
  [string]$Base = "http://127.0.0.1:5090/api/v1",
  [string]$Usuario = "admin.demo",
  [string]$Clave = "Demo12345"
)
$ErrorActionPreference = "Stop"

function Api($method, $path, $body, $token) {
  $h = @{}
  if ($token) { $h["Authorization"] = "Bearer $token" }
  $p = @{ Method = $method; Uri = "$Base$path"; Headers = $h; ContentType = "application/json; charset=utf-8" }
  if ($body) { $p.Body = [System.Text.Encoding]::UTF8.GetBytes(($body | ConvertTo-Json -Depth 8)) }
  try { $r = Invoke-RestMethod @p; $r }
  catch { if ($_.ErrorDetails) { Write-Host "  [servidor: $method $path -> $($_.ErrorDetails.Message)]" -ForegroundColor Yellow }; throw }
}

$t = (Api POST "/auth/login" @{ username = $Usuario; password = $Clave } $null).accessToken
$existentes = @(Api GET "/crm/leads" $null $t)
if ($existentes.Count -gt 0) { Write-Host "Ya existen prospectos; no se vuelve a cargar." -ForegroundColor Yellow; exit 0 }
$grados = @(Api GET "/academico/grados" $null $t)

$datos = @(
  @("Rosa","Quispe Mamani","987111001","Mateo","Quispe Rojas","WEB",0),
  @("Carlos","Huaman Diaz","987111002","Valeria","Huaman Soto","FACEBOOK",1),
  @("Lucia","Torres Vega","987111003","Santiago","Torres Lara","REFERIDO",2),
  @("Mario","Salas Ortiz","987111004","Camila","Salas Paredes","WHATSAPP",3),
  @("Elena","Rivas Cruz","987111005","Diego","Rivas Medina","INSTAGRAM",4),
  @("Jorge","Paredes Luna","987111006","Sofia","Paredes Gil","LLAMADA",5),
  @("Ana","Castro Rios","987111007","Adrian","Castro Vera","VISITA_DIRECTA",6),
  @("Pedro","Mendoza Cano","987111008","Luciana","Mendoza Ruiz","WEB",7)
)
$etapas = @("NUEVO","NUEVO","CONTACTADO","CONTACTADO","VISITA","ENTREVISTA","VACANTE","CONTACTADO")
$i = 0; $ids = @()
foreach ($d in $datos) {
  $g = $grados[$i % $grados.Count]
  $r = Api POST "/crm/leads" @{ apoderadoNombres = $d[0]; apoderadoApellidos = $d[1]; telefono = $d[2]; alumnoNombres = $d[3]; alumnoApellidos = $d[4]; gradoId = $g.id; canal = $d[5] } $t
  $ids += $r.id
  if ($etapas[$i] -ne "NUEVO") { $null = Api PATCH "/crm/leads/$($r.id)/etapa?valor=$($etapas[$i])" @{} $t }
  $i++
}
$null = Api POST "/crm/leads/$($ids[2])/interacciones" @{ tipo = "LLAMADA"; detalle = "Pidio informacion de pensiones y horarios" } $t
$null = Api POST "/crm/leads/$($ids[4])/interacciones" @{ tipo = "VISITA"; detalle = "Visito el colegio con su esposo" } $t
$null = Api POST "/crm/leads/$($ids[1])/tareas" @{ titulo = "Llamar para agendar visita"; vence = (Get-Date).AddDays(2).ToString("yyyy-MM-dd") } $t
$null = Api POST "/crm/leads/$($ids[3])/tareas" @{ titulo = "Enviar brochure por WhatsApp"; vence = (Get-Date).AddDays(-1).ToString("yyyy-MM-dd") } $t
$null = Api POST "/crm/leads/$($ids[7])/perder" @{ motivo = "Eligio un colegio mas cercano a su casa" } $t
Write-Host "Prospectos de demostracion creados. Abra la pantalla Admision." -ForegroundColor Green
