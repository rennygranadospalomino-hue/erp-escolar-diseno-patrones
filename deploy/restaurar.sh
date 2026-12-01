#!/usr/bin/env bash
# Restaura un respaldo en la base de produccion (DETIENE la API y REEMPLAZA los datos actuales).
# Uso:  ./deploy/restaurar.sh respaldos/premium_erp_colegio_AAAAMMDD_HHMMSS.sql.gz
set -euo pipefail
cd "$(dirname "$0")/.."
[ $# -eq 1 ] && [ -f "$1" ] || { echo "Uso: $0 archivo.sql.gz"; exit 1; }
read -r -p "Esto REEMPLAZA la base actual con $1. Escriba RESTAURAR para continuar: " ok
[ "$ok" = "RESTAURAR" ] || { echo "Cancelado"; exit 1; }
C="docker compose -f docker-compose.prod.yml"
./deploy/respaldo.sh || echo "(no se pudo respaldar el estado actual; continuando por decision del operador)"
$C stop api
$C exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -e "DROP DATABASE premium_erp_colegio; CREATE DATABASE premium_erp_colegio CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; GRANT ALL ON premium_erp_colegio.* TO \"erp\"@\"%\";"'
gzip -dc "$1" | $C exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --default-character-set=utf8mb4 premium_erp_colegio'
$C start api
echo "Restaurado. Verifique el ingreso y la auditoria para saber hasta que momento llegan los datos."
