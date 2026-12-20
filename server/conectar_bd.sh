#!/bin/bash
# Conecta Sky-Mon con la base de datos SkyMon de tu SQL Server (usuario skymon) y lo comprueba.
# Uso: sudo bash sky-mon/server/conectar_bd.sh
# Solo pregunta UNA cosa: la contrasena del usuario skymon (la del CREATE LOGIN / ALTER LOGIN del SSMS).
if [ "$EUID" -ne 0 ]; then exec sudo bash "$0" "$@"; fi
mkdir -p /opt/skymon
python3 - <<'PY'
import getpass, os, sys
try:
    import pyodbc
except ImportError:
    sys.exit("Falta pyodbc: ejecuta primero bash sky-mon/server/install.sh")
drv = sorted(d for d in pyodbc.drivers() if "SQL Server" in d)
if not drv:
    sys.exit("No esta el driver ODBC de SQL Server: ejecuta primero bash sky-mon/server/install.sh")
p = getpass.getpass("Contraseña del usuario skymon (no se ve al escribir) y Enter: ")
conf = "DRIVER={%s};SERVER=localhost;Encrypt=yes;TrustServerCertificate=yes;DATABASE=SkyMon;UID=skymon;PWD={%s}" % (drv[-1], p.replace("}", "}}"))
try:
    c = pyodbc.connect(conf, timeout=8)
    n = c.cursor().execute("SELECT COUNT(*) FROM dbo.SkyMonUsers").fetchone()[0]
except Exception as e:
    msg = str(e)
    if "Login failed" in msg or "18456" in msg:
        sys.exit("ERROR: esa no es la contraseña de skymon. Cámbiala en el SSMS con  ALTER LOGIN skymon WITH PASSWORD = '...'  y vuelve a ejecutar esto.")
    if "timeout" in msg.lower():
        sys.exit("ERROR: no encuentro el SQL Server en este equipo (localhost). ¿Está encendido?  systemctl status mssql-server")
    sys.exit("ERROR: " + msg)
open("/opt/skymon/db.conf", "w").write(conf)
os.chmod("/opt/skymon/db.conf", 0o600)
print("Conexión OK: la tabla de cuentas tiene %d usuarios. Guardado en /opt/skymon/db.conf" % n)
PY
[ $? -eq 0 ] || exit 1
systemctl restart skymon
sleep 2
echo "Sky-Mon reiniciado. Ya puedes crear tu cuenta en la app."
