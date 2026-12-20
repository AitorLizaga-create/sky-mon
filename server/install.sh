#!/bin/bash
# Instala (o actualiza) Sky-Mon en el servidor: salas online + la version web + avisos al movil.
# Uso: bash sky-mon/server/install.sh    (desde la carpeta donde clonaste el repo)
# Para actualizar mas adelante: git -C sky-mon pull  (y si cambia el servidor: sudo systemctl restart skymon)
set -e
REPO="$(cd "$(dirname "$0")/.." && pwd)"
PORT="${SKYMON_PORT:-8790}"
sudo mkdir -p /opt/skymon

# cuentas en SQL Server: python3-pyodbc y el driver ODBC de Microsoft
sudo apt-get install -y python3-pyodbc unixodbc >/dev/null
if ! odbcinst -q -d 2>/dev/null | grep -q "SQL Server"; then
  if ! sudo ACCEPT_EULA=Y apt-get install -y msodbcsql18 >/dev/null 2>&1; then
    . /etc/os-release
    curl -fsSL https://packages.microsoft.com/keys/microsoft.asc | sudo gpg --dearmor --yes -o /usr/share/keyrings/microsoft-prod.gpg
    echo "deb [arch=amd64 signed-by=/usr/share/keyrings/microsoft-prod.gpg] https://packages.microsoft.com/ubuntu/$VERSION_ID/prod $VERSION_CODENAME main" | sudo tee /etc/apt/sources.list.d/mssql-release.list >/dev/null
    sudo apt-get update >/dev/null
    sudo ACCEPT_EULA=Y apt-get install -y msodbcsql18 >/dev/null
  fi
fi
if [ ! -f /opt/skymon/db.conf ]; then
  echo "== Configurar las cuentas (te pedira el usuario administrador de tu SQL Server) =="
  sudo python3 "$REPO/server/setup_db.py" || echo "Cuentas sin configurar: puedes repetirlo con  sudo python3 $REPO/server/setup_db.py"
fi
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
