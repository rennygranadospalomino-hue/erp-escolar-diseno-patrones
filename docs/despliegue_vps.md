# Despliegue en un VPS (producción)

Arquitectura: un solo servidor con Docker. **Caddy** recibe el tráfico (80/443) y obtiene los certificados HTTPS solo; la **API** (con la interfaz web incluida) y **MySQL 8.4** quedan en la red interna de Docker, sin puertos publicados.

## 0. Qué necesitas decidir antes
| Decisión | Recomendación para el piloto |
|---|---|
| Servidor | VPS Ubuntu 24.04, 2 vCPU, 4 GB RAM, 40 GB SSD (DigitalOcean, Hetzner, Contabo, AWS Lightsail, etc.). Un colegio piloto de hasta ~1 500 alumnos cabe sin problema. |
| Región | La más cercana a Perú (São Paulo o Miami) para menor latencia. |
| Dominio | Uno propio (por ejemplo `tuerp.com`). Cada colegio usará `colegio.tuerp.com`. |
| Base de datos | MySQL en el mismo servidor (incluido). Para más escala o menos mantenimiento: MySQL administrado (RDS/Cloud SQL) y quitar el servicio `db` del compose. |
| Copia externa | Un destino fuera del servidor (S3/Backblaze/Google Drive vía `rclone`). **Sin copia externa no hay respaldo real.** |

## 1. DNS
En el panel de tu dominio crea dos registros que apunten a la IP del VPS:
- `A   tuerp.com        → IP_DEL_VPS`
- `A   *.tuerp.com      → IP_DEL_VPS` (comodín: cubre `colegio.tuerp.com`)

Espera a que propague (`nslookup colegio.tuerp.com`). No hace falta certificado comodín: Caddy emite uno por subdominio, **solo si la API confirma** que el dominio, `www` o el subdominio pertenece a un colegio existente (endpoint `/api/v1/public/tls-permitido`). Así nadie puede agotar tus límites de Let's Encrypt inventando subdominios.

## 2. Preparar el servidor
```bash
ssh root@IP_DEL_VPS
git clone <URL_DE_TU_REPOSITORIO> /opt/premium_erp_colegio   # o subir la carpeta con scp/rsync
cd /opt/premium_erp_colegio
bash deploy/instalar_vps.sh      # Docker, firewall (22/80/443), fail2ban, actualizaciones automáticas, zona horaria, swap
```
Después: usa llaves SSH y desactiva la clave de root (`PermitRootLogin prohibit-password`).

## 3. Configurar y arrancar
```bash
cp .env.prod.example .env
nano .env        # completar TODO. Claves con:  openssl rand -base64 36
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml logs -f api   # esperar "Started ..."
```
La primera construcción tarda varios minutos (descarga Maven y dependencias). Flyway crea todas las tablas solo.

Comprobar: `https://tuerp.com` debe cargar la pantalla de ingreso con candado. Entra como `superadmin` con `SEED_ADMIN_PASSWORD` y **cámbiala de inmediato**.

## 4. Crear el colegio piloto
1. Superadmin → **Colegios** → crear (RUC, razón social, administrador, plan).
2. Superadmin → **Plataforma** → activar el plan contratado (o dejar la prueba de 30 días).
3. Plan **Enterprise**: en el colegio, **Mi plan** → definir subdominio (`micolegio`) → ya responde en `https://micolegio.tuerp.com`.
4. Entregar al administrador del colegio su usuario y clave temporal.

## 5. Respaldos automáticos
```bash
crontab -e
30 2 * * * cd /opt/premium_erp_colegio && RCLONE_DESTINO=mibucket:erp-respaldos ./deploy/respaldo.sh >> respaldos/respaldo.log 2>&1
```
Configura `rclone` una vez (`rclone config`). Prueba la restauración **antes** del go-live en un servidor aparte (`./deploy/restaurar.sh archivo.sql.gz`, ver `docs/recuperacion_desastres.md`).

## 6. Actualizar a una versión nueva
```bash
cd /opt/premium_erp_colegio && ./deploy/actualizar.sh
```
Respalda, trae el código, reconstruye y espera a que la API esté sana. Hazlo fuera del horario de clases (la API se reinicia ~1-2 minutos).

## 7. Monitoreo
- Salud: `https://tuerp.com/actuator/health` (público, solo dice UP/DOWN).
- Métricas: `docker compose -f docker-compose.prod.yml --profile monitoreo up -d` y entrar a Grafana por túnel SSH: `ssh -L 3000:127.0.0.1:3000 root@IP` → http://localhost:3000.
- Alerta externa gratuita: UptimeRobot/BetterStack consultando `/actuator/health` cada minuto con aviso a tu correo/WhatsApp.

## 8. Seguridad mínima antes de abrir al público
- [ ] `REGISTRO_PUBLICO=false` (el alta de colegios la haces tú hasta verificar correo y RUC).
- [ ] Claves del `.env` largas y guardadas en un gestor de contraseñas; `.env` fuera de Git.
- [ ] Firewall activo (`ufw status`): solo 22, 80, 443.
- [ ] Copia externa probada y restauración verificada.
- [ ] Contrato/política de privacidad y aviso de tratamiento de datos de menores (Ley 29733) con el colegio.

## Problemas frecuentes
| Síntoma | Causa probable |
|---|---|
| El navegador dice "conexión no segura" en un subdominio | El colegio aún no tiene ese subdominio configurado en **Mi plan**, o el DNS no apunta al VPS. Ver `docker compose logs caddy`. |
| `api` reinicia en bucle | Falta una variable del `.env` (JWT_SECRET de menos de 32 caracteres, etc.). `docker compose logs api`. |
| Error 502 | La API aún arranca (esperar ~90 s) o se cayó: `docker compose ps`. |
| Límite de intentos de login (429) | Detrás de Caddy se usa la IP real del cliente; si ves 429 masivos, revisa que `FORWARD_HEADERS=framework` esté activo. |
