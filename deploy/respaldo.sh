#!/usr/bin/env bash
# Respaldo diario de MySQL (docker). Cron sugerido (02:30):
#   30 2 * * * cd /opt/premium_erp_colegio && ./deploy/respaldo.sh >> respaldos/respaldo.log 2>&1
# Variables opcionales: RETENER=14 (dias), RCLONE_DESTINO=remoto:carpeta (copia externa con rclone).
set -euo pipefail
cd "$(dirname "$0")/.."
set -a; . ./.env; set +a
RETENER="${RETENER:-14}"
mkdir -p respaldos
f="respaldos/premium_erp_colegio_$(date +%Y%m%d_%H%M%S).sql.gz"
docker compose -f docker-compose.prod.yml exec -T db sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump --single-transaction --routines --triggers --events -uroot premium_erp_colegio' | gzip > "$f"
# Un volcado completo termina con "Dump completed"
if ! gzip -dc "$f" | tail -n 3 | grep -q "Dump completed"; then rm -f "$f"; echo "ERROR: respaldo incompleto"; exit 1; fi
chmod 600 "$f"
echo "$(date -Is) respaldo ok: $f ($(du -h "$f" | cut -f1))"
find respaldos -name 'premium_erp_colegio_*.sql.gz' -mtime +"$RETENER" -delete
if [ -n "${RCLONE_DESTINO:-}" ]; then rclone copy "$f" "$RCLONE_DESTINO" && echo "copia externa ok"; fi
