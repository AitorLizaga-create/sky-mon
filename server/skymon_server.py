#!/usr/bin/env python3
"""
Servidor de salas de Sky-Mon para combates online con codigo de 6 digitos.
Solo hace de "buzon" entre los dos moviles: guarda la sala, el Digimon de cada uno y el resultado.
Sin dependencias: Python 3 de serie. HTTPS con el certificado de Let's Encrypt del dominio.

  POST /api/room              {pet}          -> {code}
  POST /api/join              {code, pet}    -> {host}
  GET  /api/room/<code>                      -> {guest, result}
  POST /api/result            {code, result} -> {ok}
  POST /api/accept            {code, role, accept} -> {ok}     (Jogress: los dos tienen que aceptar)
"""
import base64, hashlib, json, mimetypes, os, random, secrets, ssl, threading, time, urllib.parse, urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(os.environ.get("SKYMON_PORT", "8790"))
CERT = os.environ.get("SKYMON_CERT", "/etc/letsencrypt/live/skycueva.abrdns.com/fullchain.pem")
KEY = os.environ.get("SKYMON_KEY", "/etc/letsencrypt/live/skycueva.abrdns.com/privkey.pem")
HERE = os.path.dirname(os.path.abspath(__file__))
WEB = os.environ.get("SKYMON_WEB", os.path.join(HERE, "..", "web"))
ASSETS = os.environ.get("SKYMON_ASSETS", os.path.join(HERE, "..", "app", "src", "main", "assets"))
DATA = os.environ.get("SKYMON_DATA", HERE)
ROOM_TTL = 600          # una sala sin usar caduca a los 10 min
MAX_ROOMS = 500

rooms = {}
lock = threading.Lock()


def clean():
    now = time.time()
    for c in [c for c, r in rooms.items() if now - r["t"] > ROOM_TTL]:
        del rooms[c]


def pet_ok(p):
    if not isinstance(p, dict):
        return None
    try:
        return {k: int(p.get(k, 0)) for k in ("id", "level", "strength", "training", "sick")} | {"name": str(p.get("name", ""))[:24]}
    except (TypeError, ValueError):
        return None


# ---------------------------------------------------------------- Web Push (avisos al movil), sin librerias
# Curva P-256 para firmar con VAPID (ES256). Los avisos van sin contenido: el movil pregunta luego /api/push/pending.
P = 2**256 - 2**224 + 2**192 + 2**96 - 1
N = 0xFFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551
GX = 0x6B17D1F2E12C4247F8BCE6E563A440F277037D812DEB33A0F4A13945D898C296
GY = 0x4FE342E2FE1A7F9B8EE7EB4A7C0F9E162BCE33576B315ECECBB6406837BF51F5


def ec_add(a, b):
    if a is None: return b
    if b is None: return a
    if a[0] == b[0] and (a[1] + b[1]) % P == 0: return None
    if a == b: l = (3 * a[0] * a[0] - 3) * pow(2 * a[1], P - 2, P) % P
    else: l = (b[1] - a[1]) * pow(b[0] - a[0], P - 2, P) % P
    x = (l * l - a[0] - b[0]) % P
    return (x, (l * (a[0] - x) - a[1]) % P)


def ec_mul(k, pt=(GX, GY)):
    r = None
    while k:
        if k & 1: r = ec_add(r, pt)
        pt = ec_add(pt, pt); k >>= 1
    return r


b64u = lambda b: base64.urlsafe_b64encode(b).rstrip(b"=").decode()


def load_vapid():
    f = os.path.join(DATA, "vapid.json")
    try:
        d = int(json.load(open(f))["d"], 16)
    except Exception:
        d = secrets.randbelow(N - 1) + 1
        json.dump({"d": "%x" % d}, open(f, "w"))
        os.chmod(f, 0o600)
    x, y = ec_mul(d)
    return d, b"\x04" + x.to_bytes(32, "big") + y.to_bytes(32, "big")


VAPID_D, VAPID_PUB = load_vapid()


def vapid_jwt(endpoint):
    u = urllib.parse.urlparse(endpoint)
    head = b64u(json.dumps({"typ": "JWT", "alg": "ES256"}).encode())
    body = b64u(json.dumps({"aud": u.scheme + "://" + u.netloc, "exp": int(time.time()) + 12 * 3600, "sub": "mailto:skymon@skycueva.abrdns.com"}).encode())
    msg = (head + "." + body).encode()
    z = int.from_bytes(hashlib.sha256(msg).digest(), "big")
    while True:
        k = secrets.randbelow(N - 1) + 1
        r = ec_mul(k)[0] % N
        sig = pow(k, N - 2, N) * (z + r * VAPID_D) % N
        if r and sig: break
    return head + "." + body + "." + b64u(r.to_bytes(32, "big") + sig.to_bytes(32, "big"))


PUSH_FILE = os.path.join(DATA, "push.json")
try:
    subs = json.load(open(PUSH_FILE))
except Exception:
    subs = {}
push_lock = threading.Lock()


def push_save():
    tmp = PUSH_FILE + ".tmp"
    json.dump(subs, open(tmp, "w"))
    os.replace(tmp, PUSH_FILE)


def send_push(endpoint):
    req = urllib.request.Request(endpoint, data=b"", method="POST", headers={
        "TTL": "86400", "Urgency": "high", "Content-Length": "0",
        "Authorization": "vapid t=%s, k=%s" % (vapid_jwt(endpoint), b64u(VAPID_PUB))})
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            return r.status
    except urllib.error.HTTPError as e:
        return e.code
    except Exception:
        return 0


def push_loop():
    while True:
        time.sleep(5)
        now = time.time() * 1000
        due, changed = [], False
        with push_lock:
            for ep, s in list(subs.items()):
                ready = [e for e in s["events"] if e["at"] <= now]
                if ready and now - s.get("lastPush", 0) < 10 * 60 * 1000 and not any(k in e["title"] for e in ready for k in ("digievolucionar", "muerto", "te saluda")):
                    s["events"] = [e for e in s["events"] if e["at"] > now]       # demasiado seguido: se descarta, el aviso anterior sigue en pantalla
                    s["inbox"] = (s.get("inbox", []) + ready)[-10:]
                    changed = True
                    continue
                if ready:
                    s["lastPush"] = now
                    s["events"] = [e for e in s["events"] if e["at"] > now]
                    s["inbox"] = (s.get("inbox", []) + ready)[-10:]
                    due.append(ep)
            if due or changed: push_save()
        for ep in due:
            st = send_push(ep)
            if st in (404, 410):
                with push_lock:
                    subs.pop(ep, None); push_save()


def clean_events(evs):
    out = []
    for e in (evs if isinstance(evs, list) else [])[:30]:
        try:
            out.append({"at": float(e["at"]), "title": str(e["title"])[:80], "body": str(e.get("body", ""))[:160]})
        except (KeyError, TypeError, ValueError):
            pass
    return out


# ---------------------------------------------------------------- cuentas (nombre unico + contrasena) en SQL Server
# La conexion se lee de /opt/skymon/db.conf (lo crea setup_db.py en el propio servidor; la contrasena nunca va en el codigo).
try:
    import pyodbc
except ImportError:
    pyodbc = None
import hmac, re
NAME_RE = re.compile(r"^[A-Za-z0-9_\-]{3,16}$")
db_local = threading.local()


def db():
    if pyodbc is None:
        raise RuntimeError("Falta pyodbc en el servidor")
    c = getattr(db_local, "c", None)
    if c is None:
        conf = open(os.path.join(DATA, "db.conf")).read().strip()
        c = db_local.c = pyodbc.connect(conf, autocommit=True, timeout=8)
    return c


def db_exec(sql, *args, fetch=None):
    for attempt in (0, 1):
        try:
            cur = db().cursor()
            cur.execute(sql, *args)
            if fetch == "one": return cur.fetchone()
            if fetch == "all": return cur.fetchall()
            return None
        except Exception:
            db_local.c = None                 # conexion caida: se reintenta una vez
            if attempt: raise


def load_secret():
    f = os.path.join(DATA, "secret.key")
    try:
        return open(f, "rb").read()
    except OSError:
        k = secrets.token_bytes(32)
        open(f, "wb").write(k)
        os.chmod(f, 0o600)
        return k


SECRET = load_secret()


def make_token(name):
    exp = int(time.time()) + 180 * 86400
    msg = "%s|%d" % (name, exp)
    return b64u(msg.encode()) + "." + b64u(hmac.new(SECRET, msg.encode(), hashlib.sha256).digest())


def check_token(tok):
    try:
        a, b = tok.split(".")
        msg = base64.urlsafe_b64decode(a + "=" * (-len(a) % 4)).decode()
        if not hmac.compare_digest(b64u(hmac.new(SECRET, msg.encode(), hashlib.sha256).digest()), b): return None
        name, exp = msg.rsplit("|", 1)
        return name if int(exp) > time.time() else None
    except Exception:
        return None


def hash_pass(pw, salt):
    return hashlib.pbkdf2_hmac("sha256", pw.encode(), salt, 200000)


tries = {}                                  # intentos de login por IP (contra fuerza bruta)


def too_many(ip):
    now = time.time()
    t = [x for x in tries.get(ip, []) if now - x < 300]
    tries[ip] = t
    return len(t) >= 10


class H(BaseHTTPRequestHandler):
    server_version = "SkyMon/1"

    def log_message(self, *a):
        pass

    def send(self, code, obj):
        body = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def body(self):
        n = min(int(self.headers.get("Content-Length") or 0), 262144)
        try:
            return json.loads(self.rfile.read(n) or b"{}")
        except ValueError:
            return {}

    def static(self):
        path = urllib.parse.urlparse(self.path).path
        if path == "/": path = "/index.html"
        base = ASSETS if path.startswith("/assets/") else WEB
        rel = path[len("/assets/"):] if base == ASSETS else path.lstrip("/")
        full = os.path.realpath(os.path.join(base, urllib.parse.unquote(rel)))
        if not full.startswith(os.path.realpath(base) + os.sep) or not os.path.isfile(full):
            return self.send(404, {"error": "no"})
        data = open(full, "rb").read()
        ctype = "application/manifest+json" if full.endswith(".webmanifest") else (mimetypes.guess_type(full)[0] or "application/octet-stream")
        if ctype.startswith("text/") or ctype.endswith("javascript") or ctype.endswith("json"): ctype += "; charset=utf-8"
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "public, max-age=604800" if "/sprites/" in path or "/bg/" in path or "/items/" in path else "no-cache")
        if path.endswith("sw.js"): self.send_header("Service-Worker-Allowed", "/")
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if not self.path.startswith("/api/"):
            return self.static()
        if self.path == "/api/push/key":
            return self.send(200, {"key": b64u(VAPID_PUB)})
        if self.path.startswith("/api/push/pending"):
            ep = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query).get("ep", [""])[0]
            with push_lock:
                s = subs.get(ep)
                evs = s.pop("inbox", []) if s else []
                if s: push_save()
            return self.send(200, {"events": evs})
        if self.path.startswith("/api/social/"):
            try:
                return self.social("GET", {})
            except Exception as e:
                print("Error social:", repr(e), flush=True)
                return self.send(503, {"error": "La base de datos no responde"})
        if self.path == "/api/account/data":
            try:
                return self.account({})
            except Exception as e:
                print("Error de base de datos:", repr(e), flush=True)
                return self.send(503, {"error": "La base de datos no responde"})
        if self.path == "/api/ping":
            return self.send(200, {"ok": True})
        if self.path.startswith("/api/room/"):
            code = self.path.rsplit("/", 1)[-1]
            with lock:
                clean()
                r = rooms.get(code)
                if not r:
                    return self.send(404, {"error": "Esa sala no existe o ha caducado"})
                return self.send(200, {"mode": r["mode"], "host": r["host"], "guest": r["guest"], "result": r["result"], "accept": r["accept"], "declined": r.get("declined", False)})
        self.send(404, {"error": "no"})

    def do_POST(self):
        b = self.body()
        if self.path.startswith("/api/push/"):
            return self.push_post(b)
        if self.path.startswith("/api/social/"):
            try:
                return self.social("POST", b)
            except Exception as e:
                print("Error social:", repr(e), flush=True)
                return self.send(503, {"error": "La base de datos no responde"})
        if self.path.startswith("/api/account/"):
            try:
                return self.account(b)
            except Exception as e:
                print("Error de base de datos:", repr(e), flush=True)      # se ve con: journalctl -u skymon
                return self.send(503, {"error": "La base de datos no responde"})
        with lock:
            clean()
            if self.path == "/api/room":
                pet = pet_ok(b.get("pet"))
                if not pet:
                    return self.send(400, {"error": "Datos raros"})
                if len(rooms) >= MAX_ROOMS:
                    return self.send(503, {"error": "Servidor lleno, prueba luego"})
                code = f"{random.SystemRandom().randrange(1000000):06d}"
                while code in rooms:
                    code = f"{random.SystemRandom().randrange(1000000):06d}"
                mode = "jogress" if b.get("mode") == "jogress" else "battle"
                rooms[code] = {"t": time.time(), "mode": mode, "host": pet, "guest": None, "result": None, "accept": {}}
                return self.send(200, {"code": code})
            if self.path == "/api/join":
                r = rooms.get(str(b.get("code", "")))
                pet = pet_ok(b.get("pet"))
                if not r:
                    return self.send(404, {"error": "Código no válido o caducado"})
                if r["guest"]:
                    return self.send(409, {"error": "Esa sala ya está llena"})
                if not pet:
                    return self.send(400, {"error": "Datos raros"})
                r["guest"] = pet
                r["t"] = time.time()
                return self.send(200, {"host": r["host"], "mode": r["mode"]})
            if self.path == "/api/room/decline":
                r = rooms.get(str(b.get("code", "")))
                if r: r["declined"] = True; r["t"] = time.time()
                return self.send(200, {"ok": True})
            if self.path == "/api/result":
                r = rooms.get(str(b.get("code", "")))
                res = b.get("result")
                if not r or not r["guest"] or not isinstance(res, dict):
                    return self.send(400, {"error": "No se puede"})
                r["result"] = {"hostWins": bool(res.get("hostWins")), "seed": int(res.get("seed", 0)) & 0x7FFFFFFF}
                r["t"] = time.time()
                return self.send(200, {"ok": True})
            if self.path == "/api/accept":
                r = rooms.get(str(b.get("code", "")))
                role = b.get("role")
                if not r or not r["guest"] or role not in ("host", "guest"):
                    return self.send(400, {"error": "No se puede"})
                r["accept"][role] = bool(b.get("accept"))
                r["t"] = time.time()
                return self.send(200, {"ok": True})
        self.send(404, {"error": "no"})


    def account(self, b):
        if pyodbc is None or not os.path.exists(os.path.join(DATA, "db.conf")):
            return self.send(503, {"error": "Las cuentas aún no están configuradas en el servidor"})
        ip = self.client_address[0]
        if self.path in ("/api/account/register", "/api/account/login"):
            name, pw = str(b.get("name", "")).strip(), str(b.get("pass", ""))
            if not NAME_RE.match(name):
                return self.send(400, {"error": "Nombre: de 3 a 16 letras, números, _ o -"})
            if len(pw) < 6 or len(pw) > 128:
                return self.send(400, {"error": "La contraseña tiene que tener al menos 6 caracteres"})
            if too_many(ip):
                return self.send(429, {"error": "Demasiados intentos, espera 5 minutos"})
            row = db_exec("SELECT Name, PassHash, Salt, Data, Updated FROM dbo.SkyMonUsers WHERE Name = ?", name, fetch="one")
            if self.path.endswith("register"):
                if row:
                    return self.send(409, {"error": "Ese nombre ya está cogido"})
                salt = secrets.token_bytes(16)
                db_exec("INSERT INTO dbo.SkyMonUsers (Name, PassHash, Salt, Data, Created, Updated) VALUES (?, ?, ?, NULL, SYSUTCDATETIME(), NULL)",
                        name, hash_pass(pw, salt), salt)
                return self.send(200, {"token": make_token(name), "name": name, "data": None})
            if not row or not hmac.compare_digest(bytes(row[1]), hash_pass(pw, bytes(row[2]))):
                tries.setdefault(ip, []).append(time.time())
                return self.send(401, {"error": "Nombre o contraseña incorrectos"})
            return self.send(200, {"token": make_token(row[0]), "name": row[0], "data": json.loads(row[3]) if row[3] else None,
                                   "updated": row[4].isoformat() if row[4] else None})
        name = check_token((self.headers.get("Authorization") or "").replace("Bearer ", "").strip())
        if not name:
            return self.send(401, {"error": "Vuelve a iniciar sesión"})
        if self.path == "/api/account/data":
            row = db_exec("SELECT Data, Updated FROM dbo.SkyMonUsers WHERE Name = ?", name, fetch="one")
            if not row:
                return self.send(401, {"error": "Esa cuenta ya no existe"})
            return self.send(200, {"name": name, "data": json.loads(row[0]) if row[0] else None, "updated": row[1].isoformat() if row[1] else None})
        if self.path == "/api/account/save":
            data = json.dumps(b.get("data"))
            if len(data) > 200000:
                return self.send(413, {"error": "Partida demasiado grande"})
            db_exec("UPDATE dbo.SkyMonUsers SET Data = ?, Updated = SYSUTCDATETIME() WHERE Name = ?", data, name)
            return self.send(200, {"ok": True})
        if self.path == "/api/account/password":
            old, new = str(b.get("old", "")), str(b.get("new", ""))
            row = db_exec("SELECT PassHash, Salt FROM dbo.SkyMonUsers WHERE Name = ?", name, fetch="one")
            if not row or not hmac.compare_digest(bytes(row[0]), hash_pass(old, bytes(row[1]))):
                return self.send(401, {"error": "La contraseña actual no es correcta"})
            if len(new) < 6:
                return self.send(400, {"error": "La contraseña nueva tiene que tener al menos 6 caracteres"})
            salt = secrets.token_bytes(16)
            db_exec("UPDATE dbo.SkyMonUsers SET PassHash = ?, Salt = ? WHERE Name = ?", hash_pass(new, salt), salt, name)
            return self.send(200, {"ok": True})
        return self.send(404, {"error": "no"})

    # ------------------------------------------------------------ social: perfil, ranking, amigos, grupos, chat y mundillo
    def social(self, method, b):
        if pyodbc is None or not os.path.exists(os.path.join(DATA, "db.conf")):
            return self.send(503, {"error": "Las cuentas aún no están configuradas en el servidor"})
        me = check_token((self.headers.get("Authorization") or "").replace("Bearer ", "").strip())
        if not me:
            return self.send(401, {"error": "Vuelve a iniciar sesión"})
        u = urllib.parse.urlparse(self.path)
        path, q = u.path, urllib.parse.parse_qs(u.query)
        iso = lambda d: d.isoformat() if d else None

        def prof(row):
            return {"name": row[0], "level": row[1], "title": row[2], "points": row[3], "wins": row[4], "digi": row[5], "digiLevel": row[6]}

        def member(gid):
            return db_exec("SELECT 1 FROM dbo.SkyMonGroupMembers WHERE GroupId = ? AND Name = ?", gid, me, fetch="one") is not None

        if path == "/api/social/profile" and method == "POST":
            # logros + estadisticas extra de la tarjeta de perfil (en la misma columna, como JSON)
            ach = json.dumps({"ach": b.get("achievements") or [], "stats": b.get("stats") or {}})[:4000]
            vals = (int(b.get("level", 0)), str(b.get("title") or "")[:40], ach, int(b.get("points", 0)), int(b.get("wins", 0)),
                    int(b.get("coins", 0)), b.get("digi"), b.get("digiLevel"))
            # regalos de monedas puestos a mano en la base de datos (columna Gift): se entregan una vez
            gift = 0
            try:
                g = db_exec("SELECT Gift FROM dbo.SkyMonProfile WHERE Name = ?", me, fetch="one")
                gift = int(g[0]) if g and g[0] else 0
            except Exception:
                gift = 0
            vals = vals[:5] + (vals[5] + gift,) + vals[6:]
            if db_exec("SELECT 1 FROM dbo.SkyMonProfile WHERE Name = ?", me, fetch="one"):
                db_exec("UPDATE dbo.SkyMonProfile SET AccountLevel=?, Title=?, Achievements=?, ArcadePoints=?, ArcadeWins=?, Coins=?, DigiId=?, DigiLevel=?, Updated=SYSUTCDATETIME() WHERE Name=?", *vals, me)
                if gift:
                    db_exec("UPDATE dbo.SkyMonProfile SET Gift = 0 WHERE Name = ?", me)
            else:
                db_exec("INSERT INTO dbo.SkyMonProfile (Name, AccountLevel, Title, Achievements, ArcadePoints, ArcadeWins, Coins, DigiId, DigiLevel, Updated) VALUES (?,?,?,?,?,?,?,?,?,SYSUTCDATETIME())", me, *vals)
            return self.send(200, {"ok": True, "gift": gift})
        if path == "/api/social/top":
            rows = db_exec("SELECT TOP 50 Name, AccountLevel, Title, ArcadePoints, ArcadeWins, DigiId, DigiLevel FROM dbo.SkyMonProfile ORDER BY ArcadePoints DESC, AccountLevel DESC", fetch="all")
            pos = db_exec("SELECT COUNT(*) + 1 FROM dbo.SkyMonProfile WHERE ArcadePoints > (SELECT ISNULL(MAX(ArcadePoints), 0) FROM dbo.SkyMonProfile WHERE Name = ?)", me, fetch="one")
            return self.send(200, {"top": [prof(r) for r in rows], "me": pos[0] if pos else None})
        if path == "/api/social/user":
            name = q.get("name", [""])[0]
            r = db_exec("""SELECT p.Name, p.AccountLevel, p.Title, p.ArcadePoints, p.ArcadeWins,
                                  CASE WHEN ISJSON(u.Data) = 1 AND JSON_VALUE(u.Data, '$.pet.id') IS NOT NULL
                                       THEN CASE WHEN JSON_VALUE(u.Data, '$.pet.dead') = '0' THEN NULLIF(TRY_CAST(JSON_VALUE(u.Data, '$.pet.id') AS INT), -1) END
                                       ELSE p.DigiId END,
                                  COALESCE(CASE WHEN ISJSON(u.Data) = 1 THEN TRY_CAST(JSON_VALUE(u.Data, '$.pet.level') AS INT) END, p.DigiLevel),
                                  p.Achievements
                           FROM dbo.SkyMonProfile p LEFT JOIN dbo.SkyMonUsers u ON u.Name = p.Name WHERE p.Name = ?""", name, fetch="one")
            if not r: return self.send(404, {"error": "Ese jugador no existe o aún no ha jugado"})
            p = prof(r)
            try:
                raw = json.loads(r[7] or "[]")
            except Exception:
                raw = []
            if isinstance(raw, dict):
                p["achievements"] = raw.get("ach") or []; p["stats"] = raw.get("stats") or {}
            else:
                p["achievements"] = raw
            p.pop("coins", None)
            return self.send(200, p)
        # ---- foto de perfil (JPEG pequeno en base64)
        if path == "/api/social/avatar" and method == "POST":
            img = str(b.get("img", ""))
            if len(img) > 60000: return self.send(413, {"error": "Foto demasiado grande"})
            if not db_exec("SELECT 1 FROM dbo.SkyMonProfile WHERE Name = ?", me, fetch="one"):
                db_exec("INSERT INTO dbo.SkyMonProfile (Name, Updated) VALUES (?, SYSUTCDATETIME())", me)
            try:
                db_exec("UPDATE dbo.SkyMonProfile SET Avatar = ? WHERE Name = ?", img or None, me)
            except Exception:
                return self.send(503, {"error": "Falta la columna Avatar en la base de datos"})
            return self.send(200, {"ok": True})
        if path == "/api/social/avatar":
            try:
                r = db_exec("SELECT Avatar FROM dbo.SkyMonProfile WHERE Name = ?", q.get("name", [""])[0], fetch="one")
            except Exception:
                r = None
            return self.send(200, {"img": r[0] if r and r[0] else None})
        # ---- retos pendientes para mi (de mis grupos, de los ultimos 3 minutos)
        if path == "/api/social/challenges":
            since = int(q.get("since", ["0"])[0])
            rows = db_exec("""SELECT TOP 5 m.Id, m.Sender, m.Body, m.GroupId FROM dbo.SkyMonMessages m
                              WHERE m.Kind = 1 AND m.Target = ? AND m.Id > ? AND m.Created > DATEADD(minute, -3, SYSUTCDATETIME())
                              ORDER BY m.Id""", me, since, fetch="all")
            return self.send(200, {"challenges": [{"id": r[0], "from": r[1], "code": r[2], "group": r[3]} for r in rows]})
        # ---- avisos para el movil con la app cerrada: menciones (@nombre) en mis guilds y retos para mi
        if path == "/api/social/alerts":
            since = int(q.get("since", ["0"])[0])
            top = db_exec("SELECT ISNULL(MAX(Id), 0) FROM dbo.SkyMonMessages", fetch="one")[0]
            if since <= 0:                                        # la primera vez solo dice por donde va (sin avisar de lo viejo)
                return self.send(200, {"alerts": [], "last": top})
            rows = db_exec("""SELECT TOP 10 m.Id, m.Kind, m.Sender, m.Body, m.GroupId, g.Name FROM dbo.SkyMonMessages m
                              JOIN dbo.SkyMonGroupMembers gm ON gm.GroupId = m.GroupId AND gm.Name = ?
                              JOIN dbo.SkyMonGroups g ON g.Id = m.GroupId
                              WHERE m.Id > ? AND m.Sender <> ? AND m.Created > DATEADD(hour, -12, SYSUTCDATETIME())
                                AND ((m.Kind = 1 AND m.Target = ? AND m.Created > DATEADD(minute, -10, SYSUTCDATETIME()))
                                     OR (m.Kind = 0 AND m.Body LIKE ?))
                              ORDER BY m.Id""", me, since, me, me, "%@" + me.replace("[", "[[]").replace("%", "[%]").replace("_", "[_]") + "%", fetch="all")
            out = []
            for r in rows:
                body = r[3] or ""
                if r[1] == 0 and not re.search(r"@" + re.escape(me) + r"(?![A-Za-z0-9_\-])", body, re.I):
                    continue                                      # "@Ana" no avisa a "Anabel"
                out.append({"id": r[0], "kind": r[1], "from": r[2], "body": body, "group": r[4], "groupName": r[5]})
            return self.send(200, {"alerts": out, "last": max([since] + [r[0] for r in rows])})
        # ---- amigos
        if path == "/api/social/friends":
            rows = db_exec("""SELECT f.A, f.B, f.Accepted, p.AccountLevel, p.Title, p.ArcadePoints, CASE WHEN ISJSON(u.Data) = 1 AND JSON_VALUE(u.Data, '$.pet.id') IS NOT NULL
                                         THEN CASE WHEN JSON_VALUE(u.Data, '$.pet.dead') = '0' THEN NULLIF(TRY_CAST(JSON_VALUE(u.Data, '$.pet.id') AS INT), -1) END
                                         ELSE p.DigiId END, COALESCE(CASE WHEN ISJSON(u.Data) = 1 THEN TRY_CAST(JSON_VALUE(u.Data, '$.pet.level') AS INT) END, p.DigiLevel),
                                     CASE WHEN ISJSON(u.Data) = 1 THEN TRY_CAST(JSON_VALUE(u.Data, '$.pet.areaCur') AS INT) END
                              FROM dbo.SkyMonFriends f LEFT JOIN dbo.SkyMonProfile p ON p.Name = CASE WHEN f.A = ? THEN f.B ELSE f.A END
                              LEFT JOIN dbo.SkyMonUsers u ON u.Name = CASE WHEN f.A = ? THEN f.B ELSE f.A END
                              WHERE f.A = ? OR f.B = ?""", me, me, me, me, fetch="all")
            out = {"friends": [], "incoming": [], "outgoing": []}
            for a, bb, acc, lvl, title, pts, digi, dl, area in rows:
                other = bb if a.lower() == me.lower() else a
                item = {"name": other, "level": lvl or 0, "title": title, "points": pts or 0, "digi": digi, "digiLevel": dl}
                if acc: item["area"] = area                           # zona del mapa por la que va (solo a amigos aceptados)
                out["friends" if acc else ("outgoing" if a.lower() == me.lower() else "incoming")].append(item)
            return self.send(200, out)
        if path == "/api/social/friend/add" and method == "POST":
            name = str(b.get("name", "")).strip()
            row = db_exec("SELECT Name FROM dbo.SkyMonUsers WHERE Name = ?", name, fetch="one")
            if not row: return self.send(404, {"error": "No hay nadie con ese nombre"})
            name = row[0]
            if name.lower() == me.lower(): return self.send(400, {"error": "No puedes añadirte a ti mismo"})
            rev = db_exec("SELECT Accepted FROM dbo.SkyMonFriends WHERE A = ? AND B = ?", name, me, fetch="one")
            if rev:                                                   # el ya te lo habia pedido: amigos directamente
                db_exec("UPDATE dbo.SkyMonFriends SET Accepted = 1 WHERE A = ? AND B = ?", name, me)
                return self.send(200, {"ok": True, "accepted": True})
            if db_exec("SELECT 1 FROM dbo.SkyMonFriends WHERE A = ? AND B = ?", me, name, fetch="one"):
                return self.send(409, {"error": "Ya se lo has pedido"})
            db_exec("INSERT INTO dbo.SkyMonFriends (A, B, Accepted, Created) VALUES (?, ?, 0, SYSUTCDATETIME())", me, name)
            return self.send(200, {"ok": True, "accepted": False})
        if path == "/api/social/friend/answer" and method == "POST":
            name = str(b.get("name", ""))
            if b.get("accept"):
                db_exec("UPDATE dbo.SkyMonFriends SET Accepted = 1 WHERE A = ? AND B = ?", name, me)
            else:
                db_exec("DELETE FROM dbo.SkyMonFriends WHERE (A = ? AND B = ?) OR (A = ? AND B = ?)", name, me, me, name)
            return self.send(200, {"ok": True})
        # ---- grupos
        if path == "/api/social/groups":
            rows = db_exec("""SELECT g.Id, g.Name, g.Owner, (SELECT COUNT(*) FROM dbo.SkyMonGroupMembers m2 WHERE m2.GroupId = g.Id),
                                     (SELECT ISNULL(MAX(x.Id), 0) FROM dbo.SkyMonMessages x WHERE x.GroupId = g.Id AND x.Sender <> ?)
                              FROM dbo.SkyMonGroups g JOIN dbo.SkyMonGroupMembers m ON m.GroupId = g.Id WHERE m.Name = ?""", me, me, fetch="all")
            return self.send(200, {"groups": [{"id": r[0], "name": r[1], "owner": r[2], "members": r[3], "last": r[4]} for r in rows]})
        if path == "/api/social/group/create" and method == "POST":
            name = str(b.get("name", "")).strip()[:24]
            if len(name) < 3: return self.send(400, {"error": "El nombre del guild necesita al menos 3 letras"})
            coins = db_exec("SELECT Coins FROM dbo.SkyMonProfile WHERE Name = ?", me, fetch="one")
            if not coins or coins[0] < 200: return self.send(402, {"error": "Necesitas 200 monedas"})
            if db_exec("SELECT 1 FROM dbo.SkyMonGroups WHERE Name = ?", name, fetch="one"): return self.send(409, {"error": "Ya hay un guild con ese nombre"})
            db_exec("INSERT INTO dbo.SkyMonGroups (Name, Owner, Created) VALUES (?, ?, SYSUTCDATETIME())", name, me)
            gid = db_exec("SELECT Id FROM dbo.SkyMonGroups WHERE Name = ?", name, fetch="one")[0]
            db_exec("INSERT INTO dbo.SkyMonGroupMembers (GroupId, Name) VALUES (?, ?)", gid, me)
            db_exec("UPDATE dbo.SkyMonProfile SET Coins = Coins - 200 WHERE Name = ?", me)
            return self.send(200, {"ok": True, "id": gid})
        if path == "/api/social/group/add" and method == "POST":
            gid, name = int(b.get("group", 0)), str(b.get("name", ""))
            if not member(gid): return self.send(403, {"error": "No estás en ese guild"})
            fr = db_exec("SELECT 1 FROM dbo.SkyMonFriends WHERE Accepted = 1 AND ((A = ? AND B = ?) OR (A = ? AND B = ?))", me, name, name, me, fetch="one")
            if not fr: return self.send(400, {"error": "Solo puedes meter a tus amigos"})
            if not db_exec("SELECT 1 FROM dbo.SkyMonGroupMembers WHERE GroupId = ? AND Name = ?", gid, name, fetch="one"):
                db_exec("INSERT INTO dbo.SkyMonGroupMembers (GroupId, Name) VALUES (?, ?)", gid, name)
                db_exec("INSERT INTO dbo.SkyMonMessages (GroupId, Sender, Kind, Body, Created) VALUES (?, ?, 0, ?, SYSUTCDATETIME())", gid, me, "ha añadido a " + name + " al guild")
            return self.send(200, {"ok": True})
        if path == "/api/social/group/request" and method == "POST":
            g = db_exec("SELECT Id, Name FROM dbo.SkyMonGroups WHERE Name = ?", str(b.get("name", "")).strip(), fetch="one")
            if not g: return self.send(404, {"error": "No hay ningún guild con ese nombre"})
            if member(g[0]): return self.send(409, {"error": "Ya estás en ese guild"})
            if db_exec("SELECT 1 FROM dbo.SkyMonMessages WHERE GroupId = ? AND Kind = 3 AND Sender = ? AND Created > DATEADD(hour, -24, SYSUTCDATETIME())", g[0], me, fetch="one"):
                return self.send(409, {"error": "Ya lo has pedido, espera a que te acepten"})
            db_exec("INSERT INTO dbo.SkyMonMessages (GroupId, Sender, Kind, Body, Created) VALUES (?, ?, 3, 'join', SYSUTCDATETIME())", g[0], me)
            return self.send(200, {"ok": True})
        if path == "/api/social/group/accept" and method == "POST":
            gid, name = int(b.get("group", 0)), str(b.get("name", ""))
            if not member(gid): return self.send(403, {"error": "No estás en ese guild"})
            if not db_exec("SELECT 1 FROM dbo.SkyMonMessages WHERE GroupId = ? AND Kind = 3 AND Sender = ?", gid, name, fetch="one"):
                return self.send(400, {"error": "Esa persona no lo ha pedido"})
            if not db_exec("SELECT 1 FROM dbo.SkyMonGroupMembers WHERE GroupId = ? AND Name = ?", gid, name, fetch="one"):
                db_exec("INSERT INTO dbo.SkyMonGroupMembers (GroupId, Name) VALUES (?, ?)", gid, name)
                db_exec("INSERT INTO dbo.SkyMonMessages (GroupId, Sender, Kind, Body, Created) VALUES (?, ?, 0, ?, SYSUTCDATETIME())", gid, me, "ha aceptado a " + name + " en el guild")
            return self.send(200, {"ok": True})
        if path == "/api/social/group/leave" and method == "POST":
            gid = int(b.get("group", 0))
            db_exec("DELETE FROM dbo.SkyMonGroupMembers WHERE GroupId = ? AND Name = ?", gid, me)
            left = db_exec("SELECT COUNT(*) FROM dbo.SkyMonGroupMembers WHERE GroupId = ?", gid, fetch="one")[0]
            if not left:
                db_exec("DELETE FROM dbo.SkyMonMessages WHERE GroupId = ?", gid)
                db_exec("DELETE FROM dbo.SkyMonGroups WHERE Id = ?", gid)
            return self.send(200, {"ok": True})
        if path == "/api/social/group":
            gid, since = int(q.get("id", ["0"])[0]), int(q.get("since", ["0"])[0])
            if not member(gid): return self.send(403, {"error": "No estás en ese guild"})
            g = db_exec("SELECT Name, Owner FROM dbo.SkyMonGroups WHERE Id = ?", gid, fetch="one")
            # el Digimon sale de la partida guardada (se sube a los pocos segundos de cada cambio); si no hay, del perfil
            mem = db_exec("""SELECT m.Name, p.AccountLevel, p.Title, p.ArcadePoints, p.ArcadeWins,
                                    CASE WHEN ISJSON(u.Data) = 1 AND JSON_VALUE(u.Data, '$.pet.id') IS NOT NULL
                                         THEN CASE WHEN JSON_VALUE(u.Data, '$.pet.dead') = '0' THEN NULLIF(TRY_CAST(JSON_VALUE(u.Data, '$.pet.id') AS INT), -1) END
                                         ELSE p.DigiId END, COALESCE(CASE WHEN ISJSON(u.Data) = 1 THEN TRY_CAST(JSON_VALUE(u.Data, '$.pet.level') AS INT) END, p.DigiLevel)
                             FROM dbo.SkyMonGroupMembers m LEFT JOIN dbo.SkyMonProfile p ON p.Name = m.Name
                             LEFT JOIN dbo.SkyMonUsers u ON u.Name = m.Name WHERE m.GroupId = ?""", gid, fetch="all")
            msgs = db_exec("""SELECT TOP 80 Id, Sender, Kind, Target, Body, Created FROM dbo.SkyMonMessages
                              WHERE GroupId = ? AND Id > ? ORDER BY Id DESC""", gid, since, fetch="all")
            return self.send(200, {"name": g[0], "owner": g[1], "members": [prof(r) for r in mem],
                                   "messages": [{"id": r[0], "from": r[1], "kind": r[2], "to": r[3], "body": r[4], "at": iso(r[5])} for r in reversed(msgs)]})
        if path == "/api/social/group/send" and method == "POST":
            gid, kind = int(b.get("group", 0)), int(b.get("kind", 0))
            body = str(b.get("body", "")).strip()[:300]
            if not member(gid): return self.send(403, {"error": "No estás en ese guild"})
            if kind not in (0, 1, 2) or not body: return self.send(400, {"error": "Mensaje vacío"})
            db_exec("INSERT INTO dbo.SkyMonMessages (GroupId, Sender, Kind, Target, Body, Created) VALUES (?, ?, ?, ?, ?, SYSUTCDATETIME())",
                    gid, me, kind, (str(b.get("to")) if b.get("to") else None), body)
            return self.send(200, {"ok": True})
        return self.send(404, {"error": "no"})

    def push_post(self, b):
        with push_lock:
            if self.path == "/api/push/subscribe":
                sub = b.get("sub") or {}
                ep = str(sub.get("endpoint", ""))
                if not ep.startswith("https://") or len(ep) > 600:
                    return self.send(400, {"error": "Suscripción rara"})
                if ep not in subs and len(subs) >= 2000:
                    return self.send(503, {"error": "Servidor lleno"})
                subs.setdefault(ep, {"events": [], "inbox": []})
                push_save()
                return self.send(200, {"ok": True})
            ep = str(b.get("endpoint", ""))
            s = subs.get(ep)
            if not s:
                return self.send(404, {"error": "Vuelve a activar los avisos"})
            if self.path == "/api/push/schedule":
                s["events"] = clean_events(b.get("events"))
            elif self.path == "/api/push/test":
                s["events"].append({"at": time.time() * 1000, "title": "Sky-Mon te saluda", "body": "Si ves esto, los avisos funcionan"})
            else:
                return self.send(404, {"error": "no"})
            push_save()
        return self.send(200, {"ok": True})


def main():
    threading.Thread(target=push_loop, daemon=True).start()
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), H)
    if os.path.exists(CERT) and os.path.exists(KEY):
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ctx.load_cert_chain(CERT, KEY)
        srv.socket = ctx.wrap_socket(srv.socket, server_side=True)
        print(f"Sky-Mon: https en el puerto {PORT}")
    else:
        print(f"Sky-Mon: SIN certificado, http en el puerto {PORT}")
    srv.serve_forever()


if __name__ == "__main__":
    main()
