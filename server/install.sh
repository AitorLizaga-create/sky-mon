#!/bin/bash
# Instala el servidor de salas de Sky-Mon como servicio (se arranca solo al encender el servidor).
set -e
sudo mkdir -p /opt/skymon
sudo cp "$(dirname "$0")/skymon_server.py" /opt/skymon/
sudo tee /etc/systemd/system/skymon.service >/dev/null <<'UNIT'
[Unit]
Description=Sky-Mon salas de combate online
After=network-online.target

[Service]
ExecStart=/usr/bin/python3 /opt/skymon/skymon_server.py
Environment=SKYMON_PORT=8790
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
UNIT
sudo systemctl daemon-reload
sudo systemctl enable --now skymon
sudo systemctl restart skymon
sleep 1
systemctl --no-pager status skymon | head -5
curl -sk https://localhost:8790/api/ping && echo "  <- si pone ok:true, funciona"
