# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The host's HTTP server (standard library only): the pages, the vendored Elements, and a small JSON API that forwards to Drishti with the user's token.

  GET  /                         the gallery page            GET  /d/<name>                 a dashboard page
  GET  /api/status               {configured, ok, message}   GET  /api/catalogue            the Drishti catalogue (as the token's user)
  GET  /api/dashboards           the Sutras of the folder    GET  /api/dashboards/<name>    one Sutra's layout (with its controls)
  POST /api/dashboards/<name>/values/<control>   {controls?, date?}  the values a control lists: the server's own list (POST /api/v1/bi/sutra/values), as the token's user
  POST /api/dashboards/<name>/ask  {controls?, date?}        the answers of its panels (Drishti's LoweredHost; no copy is kept here)
  POST /api/mq                   a model query               answered by Drishti as the token's user
The token never reaches a page: the browser talks to this host, this host talks to Drishti. A write (POST) must come from this host's own pages (same origin)."""
from __future__ import annotations

import json
import mimetypes
import re
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

from . import VERSION, dashboards
from .client import DrishtiClient, DrishtiError
from .config import ROOT, Config

STATIC = ROOT / "static"
VENDOR = ROOT / "vendor"
MAX_BODY = 1 << 20
CSP = ("default-src 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-eval'; worker-src 'self' blob:; "
       "connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'")


def _page(cfg: Config, title: str, body: str, page: str = "", name: str = "") -> bytes:
    esc = lambda s: str(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;")  # noqa: E731
    return f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>{esc(title)} · {esc(cfg.product)}</title>
<link rel="stylesheet" href="/vendor/drishti-elements/3.9.0/drishti-elements.css"><link rel="stylesheet" href="/static/drishti_rupaka_host.css"></head>
<body data-page="{esc(page)}" data-name="{esc(name)}"><header class="rh-top"><a href="/" class="rh-brand">{esc(cfg.product)}</a><span id="rh-status" class="rh-status" role="status"></span></header>
<main class="rh-main">{body}</main><footer class="rh-foot">{esc(cfg.copyright)}</footer>
<script src="/vendor/drishti-elements/3.9.0/drishti-elements.js"></script><script src="/static/drishti_rupaka_host.js"></script></body></html>""".encode("utf-8")


def make_handler(cfg: Config, client: DrishtiClient):
    class Handler(BaseHTTPRequestHandler):
        server_version = "RupakaHost/" + VERSION
        protocol_version = "HTTP/1.1"

        def log_message(self, fmt, *args):      # one line a request on stderr (the log file); never a header, never a body
            sys.stderr.write("%s %s\n" % (self.address_string(), fmt % args))

        def _send(self, status: int, body: bytes, ctype: str, extra: dict | None = None):
            self.send_response(status)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Content-Security-Policy", CSP)
            for k, v in (extra or {}).items():
                self.send_header(k, v)
            self.end_headers()
            self.wfile.write(body)

        def _json(self, status: int, doc) -> None:
            self._send(status, json.dumps(doc).encode("utf-8"), "application/json")

        def _error(self, e: DrishtiError) -> None:
            self._json(e.status if 400 <= e.status < 600 else 502, {"error": str(e), "code": e.code, "status": e.status})

        def _file(self, root: Path, rel: str) -> None:
            p = (root / rel).resolve()
            if root.resolve() not in p.parents or not p.is_file():
                return self._json(404, {"error": "not found"})
            self._send(200, p.read_bytes(), (mimetypes.guess_type(p.name)[0] or "application/octet-stream") + ("; charset=utf-8" if p.suffix in (".js", ".css", ".html") else ""))

        def do_GET(self):
            path = urlsplit(self.path).path
            try:
                if path == "/":
                    return self._send(200, _page(cfg, "Dashboards", '<h1>Dashboards</h1><div id="rh-list" class="rh-cards"></div><h2>On Drishti</h2><div id="rh-catalogue"></div>', "home"), "text/html; charset=utf-8")
                m = re.fullmatch(r"/d/([a-z0-9][a-z0-9._-]*)", path)
                if m:
                    if dashboards.text(cfg.dashboards, m.group(1)) is None:
                        return self._send(404, _page(cfg, "Not found", "<h1>No such dashboard</h1><p><a href='/'>Back</a></p>"), "text/html; charset=utf-8")
                    return self._send(200, _page(cfg, m.group(1), '<h1 id="rh-title"></h1><div id="rh-controls"></div><div id="rh-board" class="rh-board"></div>', "dashboard", m.group(1)), "text/html; charset=utf-8")
                if path.startswith("/static/"):
                    return self._file(STATIC, path[8:])
                if path.startswith("/vendor/"):
                    return self._file(VENDOR, path[8:])
                if path == "/api/status":
                    return self._json(200, client.status())
                if path == "/api/catalogue":
                    items = client.catalogue().get("items", [])
                    return self._json(200, {"items": [{k: i.get(k) for k in ("id", "kind", "title", "description", "status")} for i in items]})
                if path == "/api/dashboards":
                    return self._json(200, {"dashboards": dashboards.summary(cfg.dashboards)})
                m = re.fullmatch(r"/api/dashboards/([a-z0-9][a-z0-9._-]*)", path)
                if m:
                    t = dashboards.text(cfg.dashboards, m.group(1))
                    return self._json(404, {"error": "no such dashboard"}) if t is None else self._json(200, dashboards.layout(t))
                return self._json(404, {"error": "not found"})
            except DrishtiError as e:
                return self._error(e)
            except Exception as e:      # noqa: BLE001 - a page is never given a stack trace
                sys.stderr.write(f"error {type(e).__name__}: {e}\n")
                return self._json(500, {"error": "the host could not answer"})

        def do_POST(self):
            path = urlsplit(self.path).path
            origin = self.headers.get("Origin")
            if origin and urlsplit(origin).netloc != self.headers.get("Host"):
                return self._json(403, {"error": "a write must come from this host's own pages"})
            if "application/json" not in (self.headers.get("Content-Type") or ""):
                return self._json(415, {"error": "send application/json"})
            try:
                n = int(self.headers.get("Content-Length") or 0)
                if n > MAX_BODY:
                    return self._json(413, {"error": "the body is too large"})
                body = json.loads(self.rfile.read(n).decode("utf-8") or "{}")
                if not isinstance(body, dict):
                    return self._json(400, {"error": "send a JSON object"})
                m = re.fullmatch(r"/api/dashboards/([a-z0-9][a-z0-9._-]*)/ask", path)
                if m:
                    t = dashboards.text(cfg.dashboards, m.group(1))
                    if t is None:
                        return self._json(404, {"error": "no such dashboard"})
                    return self._json(200, client.ask(t, body.get("panels"), body.get("controls"), body.get("date")))
                m = re.fullmatch(r"/api/dashboards/([a-z0-9][a-z0-9._-]*)/values/([A-Za-z0-9._-]{1,80})", path)
                if m:
                    t = dashboards.text(cfg.dashboards, m.group(1))
                    if t is None or not dashboards.has_field(t, m.group(2)):
                        return self._json(404, {"error": "no such control with a field"})
                    return self._json(200, {"control": m.group(2), "values": client.values(t, m.group(2), body.get("controls"), body.get("date"))})
                if path == "/api/mq":
                    return self._json(200, client.mq(body))
                return self._json(404, {"error": "not found"})
            except (ValueError, UnicodeDecodeError):
                return self._json(400, {"error": "the body is not JSON"})
            except DrishtiError as e:
                return self._error(e)
            except Exception as e:      # noqa: BLE001
                sys.stderr.write(f"error {type(e).__name__}: {e}\n")
                return self._json(500, {"error": "the host could not answer"})

    return Handler


def serve(cfg: Config) -> None:
    client = DrishtiClient(cfg)
    httpd = ThreadingHTTPServer((cfg.host, cfg.port), make_handler(cfg, client))
    sys.stderr.write(f"{cfg.product}: http://{cfg.host}:{cfg.port}/  reading {cfg.url}  dashboards {cfg.dashboards}\n")
    sys.stderr.flush()
    try:
        httpd.serve_forever()
    finally:
        httpd.server_close()
