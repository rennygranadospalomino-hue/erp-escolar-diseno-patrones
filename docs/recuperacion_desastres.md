# Respaldos y recuperacion ante desastres

## Objetivos propuestos (ajustalos con el colegio)
- **RPO (perdida maxima de datos): 24 horas** con un respaldo nocturno. Si en la epoca de matriculas y cobranza no es aceptable, programa un segundo respaldo al mediodia o activa el log binario de MySQL para restaurar hasta un minuto exacto.
- **RTO (tiempo maximo para volver a operar): 4 horas** con el procedimiento de abajo.

## Respaldo automatico (Windows / Laragon)
1. Crea un usuario MySQL solo para respaldos (no uses root en la tarea programada):
   ```sql
   CREATE USER 'respaldo'@'localhost' IDENTIFIED BY 'CLAVE_LARGA';
   GRANT SELECT, LOCK TABLES, SHOW VIEW, EVENT, TRIGGER, PROCESS ON *.* TO 'respaldo'@'localhost';
   ```
2. Prueba a mano: `powershell -ExecutionPolicy Bypass -File .\respaldar_bd.ps1 -Usuario respaldo -Password CLAVE_LARGA`
   (genera `respaldos\premium_erp_colegio_AAAAMMDD_HHMMSS.sql.gz`, verifica que el volcado termino bien y conserva los 14 mas recientes).
3. Programalo cada noche (la clave va en una variable de entorno del sistema, no en la tarea):
   ```
   setx /M MYSQL_PWD "CLAVE_LARGA"
   schtasks /Create /SC DAILY /ST 02:30 /TN "ERP Colegio respaldo" /TR "powershell -NoProfile -ExecutionPolicy Bypass -File C:\APLICACIONES PREMIUM\premium_erp_colegio\respaldar_bd.ps1 -Usuario respaldo -CopiarA D:\NubeSincronizada"
   ```
   `-CopiarA` deja una copia en otra ubicacion (disco externo, carpeta sincronizada con la nube). **Un respaldo en el mismo disco no protege de un fallo del disco, un robo o un ransomware**: manten siempre una copia fuera del equipo.
4. Los archivos contienen datos personales de menores: protege la carpeta con permisos y cifra la copia externa.

## Prueba de restauracion (mensual)
`powershell -ExecutionPolicy Bypass -File .\probar_restauracion.ps1 -Usuario respaldo -Password CLAVE_LARGA`
Restaura el ultimo respaldo en una base temporal, verifica tablas y version del esquema y la elimina. Debe decir `TODO OK`. Anota la fecha y el resultado.

## Procedimiento de recuperacion
1. Detener la API.
2. Si la base esta danada: `mysql -u root -p -e "DROP DATABASE premium_erp_colegio; CREATE DATABASE premium_erp_colegio CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"`.
3. Descomprimir el respaldo elegido (7-Zip o `gzip -d`) y restaurar: `mysql -u root -p --default-character-set=utf8mb4 premium_erp_colegio < archivo.sql`.
4. Iniciar la API (Flyway no re-aplica lo ya aplicado) y entrar con un usuario para comprobar. Revisar `Auditoria` para ver el ultimo movimiento restaurado e informar al colegio que lo posterior a esa hora debe volver a registrarse.
5. Si se perdio el servidor completo: instalar JDK/MySQL (o `docker compose up -d --build`), restaurar el respaldo y definir de nuevo `JWT_SECRET` y las demas variables (`.env.example`). Si el `JWT_SECRET` cambia, todas las sesiones se cierran: es normal.

## Docker
Con `docker-compose.yml`, el respaldo equivalente es:
`docker compose exec db sh -c 'mysqldump --single-transaction --routines --triggers --events -uroot -p"$MYSQL_ROOT_PASSWORD" premium_erp_colegio' | gzip > respaldo.sql.gz`

## Que se respalda y que no
- Se respalda **toda la base** (incluidos los archivos de reportes programados, que se guardan en la base).
- **No** se respaldan: `.env` y el `JWT_SECRET` (guardalos en un gestor de contrasenas), la configuracion del proxy/HTTPS y los logs.
