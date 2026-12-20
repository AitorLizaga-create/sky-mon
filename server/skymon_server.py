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
import json, os, random, ssl, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(os.environ.get("SKYMON_PORT", "8790"))
CERT = os.environ.get("SKYMON_CERT", "/etc/letsencrypt/live/skycueva.abrdns.com/fullchain.pem")
KEY = os.environ.get("SKYMON_KEY", "/etc/letsencrypt/live/skycueva.abrdns.com/privkey.pem")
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
        n = min(int(self.headers.get("Content-Length") or 0), 4096)
        try:
            return json.loads(self.rfile.read(n) or b"{}")
        except ValueError:
            return {}

    def do_GET(self):
        if self.path == "/api/ping":
            return self.send(200, {"ok": True})
        if self.path.startswith("/api/room/"):
            code = self.path.rsplit("/", 1)[-1]
            with lock:
                clean()
                r = rooms.get(code)
                if not r:
                    return self.send(404, {"error": "Esa sala no existe o ha caducado"})
                return self.send(200, {"mode": r["mode"], "host": r["host"], "guest": r["guest"], "result": r["result"], "accept": r["accept"]})
        self.send(404, {"error": "no"})

    def do_POST(self):
        b = self.body()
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


def main():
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
