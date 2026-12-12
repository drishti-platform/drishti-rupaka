# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""Unit tests of the standalone Rupaka host against a FAKE Drishti (a local HTTP server): the configuration, the client, the Sutra folder and the host's routes.
    python -m unittest discover -s standalone/tests -p 'test_*.py'      (from the repository root, with the Python you run Rupaka with; PyYAML is needed)"""
from __future__ import annotations

import json
import os
import sys
import tempfile
import threading
import unittest
import unittest.mock
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from rupaka_host import config as cfgmod, dashboards, server  # noqa: E402
from rupaka_host.client import DrishtiClient, DrishtiError  # noqa: E402

TOKEN = "drk_unittest_secret_value"
SUTRA = """rachana: 1.7
sutra: demo
version: 1
page: { title: Demo board }
model: trades@1
controls:
  - { id: desk, kind: multi-select, label: Desk, field: trade.DESK }
pages:
  - id: main
    title: Main
    panels:
      - { id: note, kind: markdown, title: Note, text: hello }
      - { id: by-desk, kind: table, title: By desk, at: { x: 0, "y": 0, w: 12, h: 4 }, wells: { columns: [trade.DESK, MTM] } }
"""


class FakeDrishti(BaseHTTPRequestHandler):
    seen: list = []
    mq_bodies: list = []
    value_bodies: list = []

    def log_message(self, *a):
        pass

    def _reply(self, status, doc):
        b = json.dumps(doc).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def _auth(self) -> bool:
        FakeDrishti.seen.append((self.command, self.path, self.headers.get("Authorization")))
        if self.headers.get("Authorization") != "Bearer " + TOKEN:
            self._reply(401, {"title": "unauthenticated", "code": "DRS-5010", "detail": "DRS-5010 missing bearer token"})
            return False
        return True

    def do_GET(self):
        if self._auth() and self.path == "/api/v1/bi/catalogue":
            self._reply(200, {"total": 2, "items": [{"id": "file:model:trades", "kind": "model", "title": "Trades", "status": "published", "secret": "x"}, {"id": "file:report:r", "kind": "report", "title": "R"}]})

    def do_POST(self):
        if not self._auth():
            return
        body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if self.path == "/api/v1/bi/sutra/ask":
            if "boom" in body["sutra"]:
                return self._reply(422, {"code": "DRS-4020", "detail": "the Sutra does not compile"})
            return self._reply(200, {"sutra": "demo", "panels": [{"id": "by-desk", "kind": "TABLE", "columns": [{"name": "trade.DESK"}, {"name": "MTM"}], "rows": [["A", 1.5], ["B", -2]], "marks": {}}], "echo": body})
        if self.path == "/api/v1/bi/sutra/values":
            FakeDrishti.value_bodies.append(body)
            return self._reply(200, {"control": body["control"], "values": ["A", "B"]})
        if self.path == "/api/v1/bi/mq":
            FakeDrishti.mq_bodies.append(body)
            return self._reply(200, {"rows": [["A", 1.5], ["B", 2], [None, 0]], "echo": body})
        self._reply(404, {"detail": "no"})


class Base(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.fake = HTTPServer(("127.0.0.1", 0), FakeDrishti)
        threading.Thread(target=cls.fake.serve_forever, daemon=True).start()
        cls.tmp = tempfile.TemporaryDirectory()
        root = Path(cls.tmp.name)
        (root / "config").mkdir()
        (root / "dashboards").mkdir()
        (root / "dashboards" / "demo.sutra.yaml").write_text(SUTRA, encoding="utf-8")
        (root / "config" / "rupaka.yaml").write_text(f"host: 127.0.0.1\nport: 0\ndrishti: {{ url: 'http://127.0.0.1:{cls.fake.server_port}', token_env: UNIT_TOKEN }}\n", encoding="utf-8")
        cls.root = root
        cls.env = {"UNIT_TOKEN": TOKEN}
        cls._patch = unittest.mock.patch.dict(os.environ, cls.env)       # the client reads the token from the process environment, as the host does
        cls._patch.start()

    @classmethod
    def tearDownClass(cls):
        cls._patch.stop()
        cls.fake.shutdown()
        cls.tmp.cleanup()

    def cfg(self, env=None):
        return cfgmod.load(self.root / "config" / "rupaka.yaml", env if env is not None else self.env)


class ConfigTest(Base):
    def test_paths_are_anchored_to_the_folder_that_holds_config_and_the_token_is_only_a_variable_name(self):
        c = self.cfg()
        self.assertEqual(c.dashboards, self.root / "dashboards")
        self.assertEqual(c.token_env, "UNIT_TOKEN")
        self.assertEqual(c.token(self.env), TOKEN)
        self.assertEqual(c.token({}), "")
        self.assertNotIn(TOKEN, repr(c))

    def test_environment_overrides_the_file(self):
        c = self.cfg({"RUPAKA_PORT": "18999", "RUPAKA_DRISHTI_URL": "https://drishti.example.com:18480/"})
        self.assertEqual((c.port, c.url), (18999, "https://drishti.example.com:18480"))

    def test_a_token_written_in_the_file_is_refused(self):
        p = self.root / "config" / "bad.yaml"
        p.write_text("drishti: { url: 'http://x:1', token: drk_abc }\n", encoding="utf-8")
        with self.assertRaises(cfgmod.ConfigError) as e:
            cfgmod.load(p, {})
        self.assertIn("drishti.token", str(e.exception))
        self.assertNotIn("drk_abc", str(e.exception))

    def test_a_missing_url_is_refused_in_words(self):
        p = self.root / "config" / "nourl.yaml"
        p.write_text("port: 1\n", encoding="utf-8")
        with self.assertRaises(cfgmod.ConfigError):
            cfgmod.load(p, {})


class ClientTest(Base):
    def test_every_call_carries_the_bearer_token_and_the_answer_is_the_servers(self):
        FakeDrishti.seen.clear()
        c = DrishtiClient(self.cfg())
        self.assertEqual(c.catalogue()["total"], 2)
        a = c.ask(SUTRA, ["by-desk"], {"desk": ["A"]}, "2026-12-11")
        self.assertEqual(a["panels"][0]["rows"], [["A", 1.5], ["B", -2]])
        self.assertEqual(a["echo"], {"sutra": SUTRA, "panels": ["by-desk"], "controls": {"desk": ["A"]}, "date": "2026-12-11"})
        self.assertEqual(c.mq({"mq": 1})["echo"], {"mq": 1})
        self.assertTrue(FakeDrishti.seen and all(h == "Bearer " + TOKEN for _, _, h in FakeDrishti.seen))
        self.assertEqual([p for _, p, _ in FakeDrishti.seen], ["/api/v1/bi/catalogue", "/api/v1/bi/sutra/ask", "/api/v1/bi/mq"])

    def test_no_token_is_said_in_words_and_nothing_is_sent(self):
        FakeDrishti.seen.clear()
        with unittest.mock.patch.dict(os.environ, {}, clear=True):
            c = DrishtiClient(self.cfg({}))
            with self.assertRaises(DrishtiError) as e:
                c.catalogue()
            self.assertIn("UNIT_TOKEN", str(e.exception))
            self.assertEqual(FakeDrishti.seen, [])
            self.assertFalse(c.status()["configured"])

    def test_a_refusal_keeps_the_servers_code_and_words(self):
        with unittest.mock.patch.dict(os.environ, {"UNIT_TOKEN": "wrong"}), self.assertRaises(DrishtiError) as e:
            DrishtiClient(self.cfg()).catalogue()
        self.assertEqual((e.exception.status, e.exception.code), (401, "DRS-5010"))
        with self.assertRaises(DrishtiError) as e:
            DrishtiClient(self.cfg()).ask("boom")
        self.assertEqual((e.exception.status, e.exception.code), (422, "DRS-4020"))

    def test_a_server_that_does_not_answer_is_never_silent(self):
        c = cfgmod.load(self.root / "config" / "rupaka.yaml", {"RUPAKA_DRISHTI_URL": "http://127.0.0.1:9"})
        s = DrishtiClient(c).status()
        self.assertTrue(s["configured"] and not s["ok"])
        self.assertIn("did not answer", s["message"])


class DashboardsTest(Base):
    def test_the_folder_lists_sutras_and_a_name_is_never_a_path(self):
        d = self.root / "dashboards"
        self.assertEqual(dashboards.names(d), ["demo"])
        self.assertIsNone(dashboards.text(d, "../config/rupaka"))
        self.assertIsNone(dashboards.text(d, "missing"))
        self.assertIn("sutra: demo", dashboards.text(d, "demo"))

    def test_the_layout_is_read_for_pages_panels_and_places_only(self):
        lay = dashboards.layout(SUTRA)
        self.assertEqual((lay["title"], lay["model"]), ("Demo board", "trades@1"))
        self.assertEqual([p["id"] for p in lay["pages"][0]["panels"]], ["note", "by-desk"])
        self.assertEqual(lay["pages"][0]["panels"][1]["at"]["w"], 12)
        self.assertEqual(lay["controls"][0], {"id": "desk", "label": "Desk", "kind": "multi-select", "field": "trade.DESK", "options": None, "default": None})
        self.assertTrue(dashboards.has_field(SUTRA, "desk"))
        self.assertFalse(dashboards.has_field(SUTRA, "nope"))
        fixed = dashboards.control({"id": "ccy", "kind": "dropdown", "options": ["USD", "EUR"], "default": "first"})
        self.assertEqual((fixed["options"], fixed["default"], fixed["label"]), (["USD", "EUR"], "first", "ccy"))


class ServerTest(Base):
    def setUp(self):
        cfg = self.cfg()
        self.httpd = server.ThreadingHTTPServer(("127.0.0.1", 0), server.make_handler(cfg, DrishtiClient(cfg)))
        threading.Thread(target=self.httpd.serve_forever, daemon=True).start()
        self.base = f"http://127.0.0.1:{self.httpd.server_port}"

    def tearDown(self):
        self.httpd.shutdown()
        self.httpd.server_close()

    def get(self, path):
        try:
            with urllib.request.urlopen(self.base + path) as r:
                return r.status, r.read(), r.headers
        except urllib.error.HTTPError as e:
            return e.code, e.read(), e.headers

    def post(self, path, doc, headers=None):
        req = urllib.request.Request(self.base + path, data=json.dumps(doc).encode(), method="POST", headers={"Content-Type": "application/json", **(headers or {})})
        try:
            with urllib.request.urlopen(req) as r:
                return r.status, json.loads(r.read())
        except urllib.error.HTTPError as e:
            return e.code, json.loads(e.read())

    def test_pages_and_the_catalogue_come_through_and_the_token_never_reaches_a_page(self):
        for path in ("/", "/d/demo", "/api/status", "/api/catalogue", "/api/dashboards", "/api/dashboards/demo"):
            status, body, headers = self.get(path)
            self.assertEqual(status, 200, path)
            self.assertNotIn(TOKEN.encode(), body)
            self.assertNotIn("Authorization", headers)
        items = json.loads(self.get("/api/catalogue")[1])["items"]
        self.assertEqual([i["id"] for i in items], ["file:model:trades", "file:report:r"])
        self.assertNotIn("secret", items[0])
        self.assertEqual(self.get("/d/missing")[0], 404)
        self.assertEqual(self.get("/static/../config/rupaka.yaml")[0], 404)
        self.assertEqual(self.get("/vendor/drishti-elements/3.9.0/drishti-elements.css")[0], 200)

    def test_a_dashboard_is_asked_of_drishti_with_its_own_sutra_text_and_nothing_is_kept_here(self):
        status, doc = self.post("/api/dashboards/demo/ask", {"controls": {"desk": ["A"]}})
        self.assertEqual(status, 200)
        self.assertEqual(doc["panels"][0]["rows"], [["A", 1.5], ["B", -2]])
        self.assertEqual(doc["echo"]["sutra"], SUTRA)
        self.assertEqual(doc["echo"]["controls"], {"desk": ["A"]})
        self.assertEqual(self.post("/api/dashboards/none/ask", {})[0], 404)

    def test_a_control_lists_its_values_as_drishti_answers_them_and_a_choice_goes_back_as_a_slot(self):
        FakeDrishti.value_bodies.clear()
        FakeDrishti.mq_bodies.clear()
        status, doc = self.post("/api/dashboards/demo/values/desk", {"controls": {"other": ["x"]}, "date": "2026-12-11"})
        self.assertEqual((status, doc), (200, {"control": "desk", "values": ["A", "B"]}))                       # the server's own list
        self.assertEqual(FakeDrishti.value_bodies[-1], {"sutra": SUTRA, "control": "desk", "controls": {"other": ["x"]}, "date": "2026-12-11"})
        self.assertEqual(FakeDrishti.mq_bodies, [], "the host writes no model query of its own")
        self.assertEqual(self.post("/api/dashboards/demo/values/missing", {})[0], 404)
        self.assertEqual(self.post("/api/dashboards/none/values/desk", {})[0], 404)
        status, doc = self.post("/api/dashboards/demo/ask", {"controls": {"desk": ["A", "B"]}, "date": "2026-12-11"})
        self.assertEqual((doc["echo"]["controls"], doc["echo"]["date"]), ({"desk": ["A", "B"]}, "2026-12-11"))

    def test_the_page_draws_its_controls_with_the_elements_inputs(self):
        js = (Path(__file__).resolve().parents[1] / "static" / "drishti_rupaka_host.js").read_text(encoding="utf-8")
        for needle in ("MultiSelect", "DatePicker", "'Select'", "/values/", "relist", "controls: state.controls"):
            self.assertIn(needle, js)

    def test_a_refusal_of_drishti_reaches_the_page_in_words(self):
        status, doc = self.post("/api/mq", {"mq": 1})
        self.assertEqual(status, 200)
        (self.root / "dashboards" / "boom.sutra.yaml").write_text("sutra: boom\n", encoding="utf-8")
        status, doc = self.post("/api/dashboards/boom/ask", {})
        self.assertEqual((status, doc["code"]), (422, "DRS-4020"))
        (self.root / "dashboards" / "boom.sutra.yaml").unlink()

    def test_a_write_must_be_same_origin_and_json(self):
        self.assertEqual(self.post("/api/mq", {"mq": 1}, {"Origin": "http://evil.example"})[0], 403)
        req = urllib.request.Request(self.base + "/api/mq", data=b"mq=1", method="POST", headers={"Content-Type": "text/plain"})
        with self.assertRaises(urllib.error.HTTPError) as e:
            urllib.request.urlopen(req)
        self.assertEqual(e.exception.code, 415)


if __name__ == "__main__":
    unittest.main()
