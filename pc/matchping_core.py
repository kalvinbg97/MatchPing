"""Servidor local de MatchPing: recibe órdenes del móvil y le envía avisos (SSE)."""

import json
import queue
import secrets
import socket
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse


def local_ip() -> str:
    """IP del PC en la red local (no envia ningun paquete)."""
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        try:
            return socket.gethostbyname(socket.gethostname())
        except Exception:
            return "127.0.0.1"


class Hub:
    def __init__(self, code: str, port: int, on_command, log, on_show=None, on_connect=None):
        self.code = str(code)
        self.port = int(port)
        self.on_command = on_command   # funcion(cmd) -> bool
        self.on_show = on_show         # otra copia de MatchPing pide mostrar la ventana
        self.on_connect = on_connect   # funcion() -> lista de eventos para el móvil que acaba de conectarse
        self.log = log
        self._clients = []
        self._lock = threading.Lock()
        self._httpd = None

    def client_count(self) -> int:
        with self._lock:
            return len(self._clients)

    def broadcast(self, event: dict) -> int:
        data = json.dumps(event, ensure_ascii=False)
        with self._lock:
            for q in self._clients:
                q.put(data)
            return len(self._clients)

    def start(self) -> None:
        hub = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def _authorized(self) -> bool:
                query = parse_qs(urlparse(self.path).query)
                code = self.headers.get("X-Code") or (query.get("code") or [""])[0]
                return secrets.compare_digest(code.encode(), hub.code.encode())

            def _json(self, status: int, obj: dict) -> None:
                body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
                self.send_response(status)
                self.send_header("Content-Type", "application/json; charset=utf-8")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def do_GET(self):
                path = urlparse(self.path).path
                if path == "/mostrar" and self.client_address[0] == "127.0.0.1":
                    if hub.on_show:
                        hub.on_show()
                    return self._json(200, {"ok": True})
                if not self._authorized():
                    return self._json(401, {"ok": False, "error": "codigo"})
                if path == "/ping":
                    return self._json(200, {"ok": True, "name": socket.gethostname()})
                if path == "/events":
                    return self._stream()
                return self._json(404, {"ok": False})

            def do_POST(self):
                if not self._authorized():
                    return self._json(401, {"ok": False, "error": "codigo"})
                if urlparse(self.path).path != "/cmd":
                    return self._json(404, {"ok": False})
                length = int(self.headers.get("Content-Length") or 0)
                cmd = self.rfile.read(length).decode("utf-8", "ignore").strip().lower()
                res = hub.on_command(cmd)
                if isinstance(res, dict):
                    return self._json(200, res)
                ok = bool(res)
                return self._json(200 if ok else 400, {"ok": ok})

            def _stream(self):
                q = queue.Queue()
                with hub._lock:
                    hub._clients.append(q)
                hub.log(f"Móvil conectado ({self.client_address[0]})")
                try:
                    self.send_response(200)
                    self.send_header("Content-Type", "text/event-stream")
                    self.send_header("Cache-Control", "no-cache")
                    self.end_headers()
                    hola = json.dumps({"type": "hola", "name": socket.gethostname()}, ensure_ascii=False)
                    self.wfile.write(("data: " + hola + "\n\n").encode("utf-8"))
                    # Estado actual (por ejemplo, si ya está buscando partida) para el móvil recién conectado
                    try:
                        extra = hub.on_connect() if hub.on_connect else []
                    except Exception:
                        extra = []
                    for ev in extra:
                        self.wfile.write(("data: " + json.dumps(ev, ensure_ascii=False) + "\n\n").encode("utf-8"))
                    self.wfile.flush()
                    while True:
                        try:
                            data = q.get(timeout=10)
                            self.wfile.write(("data: " + data + "\n\n").encode("utf-8"))
                        except queue.Empty:
                            self.wfile.write(b": ping\n\n")   # mantiene viva la conexion
                        self.wfile.flush()
                except Exception:
                    pass
                finally:
                    with hub._lock:
                        if q in hub._clients:
                            hub._clients.remove(q)
                    hub.log(f"Móvil desconectado ({self.client_address[0]})")

        ThreadingHTTPServer.daemon_threads = True
        self._httpd = ThreadingHTTPServer(("0.0.0.0", self.port), Handler)
        threading.Thread(target=self._httpd.serve_forever, daemon=True).start()
