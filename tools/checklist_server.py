#!/usr/bin/env python3
"""Panel local de FreeLumenOS: lista de pruebas + capturas del proyector, en http://localhost:8765

  tools/checklist_server.py

- /                 docs/panel.html (pestañas Pruebas y Capturas)
- /state            GET/POST de las marcas de la lista -> docs/checklist-state.json (fuera de git)
- /api/shots        lista de capturas de shots/ (nombre, fecha, tamaño), la más nueva primero
- /shots/<archivo>  cada captura

Abierta desde el disco (file://) Chrome puede no guardar nada; servida desde aquí cada marca
se escribe al momento en el archivo, que es también donde Claude lee los resultados.
"""
import json
import webbrowser
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs"
SHOTS = ROOT / "shots"
STATE = DOCS / "checklist-state.json"
PORT = 8765
IMAGES = {".png", ".jpg", ".jpeg", ".webp"}


class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *a, **kw):
        super().__init__(*a, directory=str(DOCS), **kw)

    def _json(self, data):
        body = json.dumps(data, ensure_ascii=False).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        path = unquote(self.path.split("?")[0])
        if path in ("/", "/checklist.html"):
            self.send_response(302)
            self.send_header("Location", "/panel.html")
            self.end_headers()
            return
        if path == "/state":
            self._json(json.loads(STATE.read_text(encoding="utf-8")) if STATE.exists() else {})
            return
        if path == "/api/shots":
            files = [f for f in SHOTS.iterdir() if f.suffix.lower() in IMAGES and ".tmp." not in f.name and f.stat().st_size > 0]
            files.sort(key=lambda f: f.stat().st_mtime, reverse=True)
            self._json([{"name": f.name, "mtime": int(f.stat().st_mtime), "size": f.stat().st_size} for f in files])
            return
        if path.startswith("/shots/"):
            f = (SHOTS / path[len("/shots/"):]).resolve()
            if f.parent != SHOTS.resolve() or not f.is_file():
                self.send_error(404)
                return
            body = f.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "image/png" if f.suffix.lower() == ".png" else "image/jpeg")
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(body)
            return
        super().do_GET()

    def do_POST(self):
        if self.path != "/state":
            self.send_error(404)
            return
        data = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or b"{}")
        tmp = STATE.with_suffix(".tmp")
        tmp.write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
        tmp.replace(STATE)
        self.send_response(204)
        self.end_headers()

    def log_message(self, *a):
        pass


if __name__ == "__main__":
    server = ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    url = f"http://localhost:{PORT}/panel.html"
    print("panel on", url, "· state in", STATE)
    webbrowser.open(url)
    server.serve_forever()
