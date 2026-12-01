#!/usr/bin/env bash
# Prepara un VPS Ubuntu 22.04/24.04 limpio: Docker, firewall, fail2ban, actualizaciones automaticas y memoria de apoyo.
# Uso (como root):  bash instalar_vps.sh
set -euo pipefail
[ "$(id -u)" -eq 0 ] || { echo "Ejecutar como root (sudo -i)"; exit 1; }

apt-get update -y
DEBIAN_FRONTEND=noninteractive apt-get install -y ca-certificates curl git ufw fail2ban unattended-upgrades gzip

if ! command -v docker >/dev/null; then
  curl -fsSL https://get.docker.com | sh
fi
systemctl enable --now docker

# Firewall: solo SSH, HTTP y HTTPS (MySQL y la API no se publican)
ufw default deny incoming
ufw default allow outgoing
ufw allow 22/tcp
ufw allow 80/tcp
ufw allow 443/tcp
ufw allow 443/udp
ufw --force enable

systemctl enable --now fail2ban
dpkg-reconfigure -f noninteractive unattended-upgrades || true
timedatectl set-timezone America/Lima

# Swap de 2 GB si el servidor tiene poca memoria y no hay swap
if [ "$(swapon --show | wc -l)" -eq 0 ]; then
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

echo
echo "Listo. Siguiente: clonar el proyecto, copiar .env.prod.example a .env, completarlo y ejecutar:"
echo "  docker compose -f docker-compose.prod.yml up -d --build"
echo "Recomendado: desactivar el ingreso SSH con clave de root (PermitRootLogin prohibit-password) y usar llaves SSH."
