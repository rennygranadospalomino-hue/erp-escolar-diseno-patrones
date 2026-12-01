# Rendimiento y pruebas de carga

## Lo que ya hay
- Indices para los filtros mas usados (V15 y migraciones anteriores): matriculas por anio y estado, cuotas por vencimiento, pagos por fecha, asistencia por fecha, alumnos por estado, notas por curso y periodo.
- Todas las consultas filtran por `empresa_id` y usan parametros (el plan de ejecucion se puede reutilizar).
- `prueba_carga.ps1`: usuarios concurrentes repiten 8 consultas tipicas y reporta p50, p95 y errores. Fallan la prueba los errores de servidor o un p95 sobre el limite (800 ms por defecto).

## Como probar con datos realistas
1. Haz una **copia** de la base (`respaldar_bd.ps1`, restaurar en otra base y apuntar `MYSQL_DATABASE`), nunca pruebes sobre la de produccion en horario de clases.
2. Carga un colegio grande de prueba (por ejemplo 1500 alumnos, 12 meses de cuotas y pagos, un ano de asistencia). Los scripts `crear_demo*.ps1` sirven de base; para volumen usa un script que repita el alta.
3. `powershell -ExecutionPolicy Bypass -File .\prueba_carga.ps1 -Usuario <admin> -Clave <clave> -Concurrentes 20 -Repeticiones 50`
4. Para una consulta lenta: activa el log de consultas lentas de MySQL (`SET GLOBAL slow_query_log = 1; SET GLOBAL long_query_time = 0.5;`) y revisa con `EXPLAIN` si usa el indice esperado.

## Hacia JMeter / Gatling
Cuando se defina la carga objetivo del piloto (usuarios simultaneos en horas punta: inicio de matricula y dia de pago), el siguiente paso es un plan JMeter con: login una vez por usuario virtual, mezcla 70 % lecturas (alumnos, portal, deudas), 20 % escrituras (asistencia, notas, cobros) y 10 % reportes, con rampa de subida de 5 minutos. Los umbrales sugeridos: p95 < 800 ms en lecturas, < 1500 ms en escrituras, 0 errores 5xx.
Metricas a mirar en Grafana durante la prueba: latencia p95 (`http_server_requests`), conexiones activas de Hikari y uso de CPU/memoria de la JVM.
