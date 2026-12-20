#!/bin/bash
# Instala (o actualiza) Sky-Mon en el servidor: salas online + la version web + avisos al movil.
# Uso: bash sky-mon/server/install.sh    (desde la carpeta donde clonaste el repo)
# Para actualizar mas adelante: git -C sky-mon pull  (y si cambia el servidor: sudo systemctl restart skymon)
set -e
REPO="$(cd "$(dirname "$0")/.." && pwd)"
PORT="${SKYMON_PORT:-8790}"
sudo mkdir -p /opt/skymon
sudo tee /etc/systemd/system/skymon.service >/dev/null <<UNIT
[Unit]
Description=Sky-Mon (web, salas online y avisos)
After=network-online.target

[Service]
ExecStart=/usr/bin/python3 $REPO/server/skymon_server.py
Environment=SKYMON_PORT=$PORT
Environment=SKYMON_WEB=$REPO/web
Environment=SKYMON_ASSETS=$REPO/app/src/main/assets
Environment=SKYMON_DATA=/opt/skymon
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
UNIT
sudo systemctl daemon-reload
sudo systemctl enable --now skymon
sudo systemctl restart skymon
sleep 2
systemctl --no-pager status skymon | head -5
curl -sk "https://localhost:$PORT/api/ping" && echo "  <- si pone ok:true, funciona"
echo "Abre en el movil: https://skycueva.abrdns.com:$PORT"
