#!/usr/bin/env python3
"""
Prepara las cuentas de Sky-Mon en tu SQL Server (ejecutalo en el servidor: sudo python3 setup_db.py).
Te pide un usuario administrador del SQL Server (p. ej. sa) y su contrasena SIN mostrarla.
Crea la base de datos SkyMon, un usuario propio "skymon" con una contrasena aleatoria y la tabla de cuentas.
La conexion se guarda en /opt/skymon/db.conf (solo la puede leer root). Tu contrasena de administrador no se guarda.
"""
import getpass, os, secrets, string, sys
try:
    import pyodbc
except ImportError:
    sys.exit("Falta pyodbc: sudo apt install python3-pyodbc")

DATA = os.environ.get("SKYMON_DATA", "/opt/skymon")
drivers = [d for d in pyodbc.drivers() if "SQL Server" in d]
if not drivers:
    sys.exit("No encuentro el driver ODBC de SQL Server (msodbcsql18). Vuelve a ejecutar install.sh.")
DRIVER = sorted(drivers)[-1]
print("Driver:", DRIVER)
server = input("Servidor SQL [localhost]: ").strip() or "localhost"
admin = input("Usuario administrador [sa]: ").strip() or "sa"
pw = getpass.getpass("Contraseña de %s (no se ve al escribir): " % admin)
base = "DRIVER={%s};SERVER=%s;Encrypt=yes;TrustServerCertificate=yes;" % (DRIVER, server)
try:
    c = pyodbc.connect(base + "UID=%s;PWD={%s}" % (admin, pw.replace("}", "}}")), autocommit=True, timeout=10)
except Exception as e:
    sys.exit("No puedo conectar: %s" % e)
cur = c.cursor()
alphabet = string.ascii_letters + string.digits
app_pw = "".join(secrets.choice(alphabet) for _ in range(20)) + "Aa1!"
cur.execute("IF DB_ID('SkyMon') IS NULL CREATE DATABASE SkyMon")
cur.execute("IF SUSER_ID('skymon') IS NULL CREATE LOGIN skymon WITH PASSWORD = '%s', DEFAULT_DATABASE = SkyMon" % app_pw)
cur.execute("ALTER LOGIN skymon WITH PASSWORD = '%s'" % app_pw)
cur.execute("USE SkyMon")
cur.execute("IF USER_ID('skymon') IS NULL CREATE USER skymon FOR LOGIN skymon")
cur.execute("""IF OBJECT_ID('dbo.SkyMonUsers') IS NULL CREATE TABLE dbo.SkyMonUsers (
    Name NVARCHAR(16) NOT NULL PRIMARY KEY,      -- nombre unico (sin distinguir mayusculas)
    PassHash VARBINARY(32) NOT NULL,             -- PBKDF2-SHA256, nunca la contrasena
    Salt VARBINARY(16) NOT NULL,
    Data NVARCHAR(MAX) NULL,                     -- la partida guardada (JSON)
    Created DATETIME2 NOT NULL,
    Updated DATETIME2 NULL)""")
cur.execute("GRANT SELECT, INSERT, UPDATE ON dbo.SkyMonUsers TO skymon")
os.makedirs(DATA, exist_ok=True)
f = os.path.join(DATA, "db.conf")
with open(f, "w") as fh:
    fh.write(base + "DATABASE=SkyMon;UID=skymon;PWD=%s" % app_pw)
os.chmod(f, 0o600)
print("Listo: base de datos SkyMon y usuario skymon creados. Conexion guardada en", f)
print("Reinicia el servicio: sudo systemctl restart skymon")
