#!/usr/bin/env bash
# Actualiza la aplicacion: respalda, trae el codigo, reconstruye y espera a que la API quede sana.
# Si falla, deja el codigo anterior anotado para volver (git checkout <commit> y repetir).
set -euo pipefail
cd "$(dirname "$0")/.."
C="docker compose -f docker-compose.prod.yml"
anterior=$(git rev-parse --short HEAD)
echo "Version actual: $anterior"
./deploy/respaldo.sh
git pull --ff-only
$C up -d --build
echo -n "Esperando a la API"
for i in $(seq 1 40); do
  estado=$($C ps --format '{{.Health}}' api 2>/dev/null | head -n1 || true)
  if [ "$estado" = "healthy" ]; then echo " ... sana"; docker image prune -f >/dev/null; echo "Actualizado a $(git rev-parse --short HEAD)"; exit 0; fi
  echo -n "."; sleep 5
done
echo
echo "La API no quedo sana. Revise:  $C logs --tail=100 api"
echo "Para volver:  git checkout $anterior && $C up -d --build   (las migraciones ya aplicadas no se revierten: restaure el respaldo si hace falta)"
exit 1
