#!/usr/bin/env python3
"""Serve docs/checklist.html on http://localhost:8765 and save every tick to a file.

  tools/checklist_server.py

Opened from disk (file://) Chrome may refuse the page's storage and the ticks are lost on
reload. Served from here, each change is written at once to docs/checklist-state.json
(git-ignored), which is also how Claude reads the results.
"""
import json
import webbrowser
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

DOCS = Path(__file__).resolve().parent.parent / "docs"
STATE = DOCS / "checklist-state.json"
PORT = 8765


class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *a, **kw):
        super().__init__(*a, directory=str(DOCS), **kw)

    def do_GET(self):
        if self.path == "/state":
            body = STATE.read_bytes() if STATE.exists() else b"{}"
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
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
    url = f"http://localhost:{PORT}/checklist.html"
    print("checklist on", url, "· state in", STATE)
    webbrowser.open(url)
    server.serve_forever()
