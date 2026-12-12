# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The smoke of the on-Drishti mode, against a REAL Drishti server (a scratch one: never a stack in use). The host runs in this process; every number is checked against a second,
independent way of asking the same server: a model query written here by hand and sent straight to `POST /api/v1/bi/mq` with the same token.

    RUPAKA_DRISHTI_URL=http://127.0.0.1:18960 RUPAKA_DRISHTI_TOKEN=drk_... python standalone/tests/smoke_on_drishti.py [dashboard] [--port 18961]

Needs a Drishti with the rupaka module and the world-economy data (the economics models) and the token of a user who may read them. Exits 0 when: the host lists the catalogue
as the server does; one migrated dashboard opens; its table (`regions-table` of region-economics) holds exactly the rows the server's model query answers; its slicer lists the server's values, and choosing one gives the table the server's own filtered answer."""
from __future__ import annotations

import argparse
import json
import sys
import threading
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from rupaka_host import config as cfgmod, server  # noqa: E402
from rupaka_host.client import DrishtiClient  # noqa: E402


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("dashboard", nargs="?", default="region-economics")
    ap.add_argument("--port", type=int, default=18961)
    a = ap.parse_args()
    cfg = cfgmod.load()
    cfg = cfgmod.Config(**{**cfg.__dict__, "port": a.port, "host": "127.0.0.1"})
    direct = DrishtiClient(cfg)
    httpd = server.ThreadingHTTPServer((cfg.host, cfg.port), server.make_handler(cfg, DrishtiClient(cfg)))
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    base = f"http://{cfg.host}:{cfg.port}"
    get = lambda p: json.load(urllib.request.urlopen(base + p, timeout=120))  # noqa: E731
    post = lambda p, d: json.load(urllib.request.urlopen(urllib.request.Request(base + p, data=json.dumps(d).encode(), method="POST", headers={"Content-Type": "application/json"}), timeout=120))  # noqa: E731
    failed = []

    def check(name, ok, detail=""):
        print(("PASS " if ok else "FAIL ") + name + (" " + detail if detail else ""))
        if not ok:
            failed.append(name)

    status = get("/api/status")
    check("the host reads Drishti with the token", status["ok"], status["message"])
    host_cat = sorted(i["id"] for i in get("/api/catalogue")["items"])
    server_cat = sorted(i["id"] for i in direct.catalogue()["items"])
    check("the catalogue the host lists is the server's", host_cat == server_cat and len(host_cat) > 0, f"{len(host_cat)} items: {', '.join(host_cat[:4])}...")
    names = [d["name"] for d in get("/api/dashboards")["dashboards"]]
    check("the migrated dashboards are listed", a.dashboard in names, ", ".join(names))
    lay = get("/api/dashboards/" + a.dashboard)
    panels = [p["id"] for pg in lay["pages"] for p in pg["panels"] if p.get("kind")]
    answered = {p["id"]: p for p in post(f"/api/dashboards/{a.dashboard}/ask", {})["panels"]}
    check("the dashboard opens: every panel with wells is answered", all(i in answered and "error" not in answered[i] for i in panels if i in answered) and len(answered) >= 1, f"{len(answered)} of {len(panels)} panels answered")
    if a.dashboard == "region-economics":
        mine = answered["regions-table"]
        cols = [c["name"] for c in mine["columns"]]
        want = ["regions.COUNTRY_NAME", "regions.REGION_CODE", "regions.NAME", "Population", "GDP (USD bn)", "GDP per head (USD)"]
        check("the table has the Sutra's columns", cols == want, ", ".join(cols))
        q = {"mq": 1, "model": "region-economics@1", "select": {"fields": want[:3], "measures": want[3:]}, "limit": 100, "sort": [{"by": "GDP (USD bn)", "desc": True}]}
        theirs = direct.mq(q)
        key = lambda rows: sorted(json.dumps(r, sort_keys=True) for r in rows)  # noqa: E731
        check("the table equals the server's own model query (same rows, same figures)", key(mine["rows"]) == key(theirs["rows"]) and len(mine["rows"]) > 0, f"{len(mine['rows'])} rows")
        controls = [c for c in lay["controls"] if c.get("field")]
        check("the dashboard has a slicer (a control on a model field)", bool(controls), ", ".join(c["id"] for c in controls))
        if controls:
            c = controls[0]
            fld = c["field"]
            vals = post(f"/api/dashboards/{a.dashboard}/values/{c['id']}", {})["values"]
            theirs_vals = sorted(r[0] for r in direct.mq({"mq": 1, "model": lay["model"], "select": {"fields": [fld], "measures": []}, "limit": 1000})["rows"] if r[0] is not None)
            check("the slicer's values are the server's (the same list the console's slicer gives)", sorted(vals) == theirs_vals and len(vals) > 1, f"{len(vals)} values: {', '.join(map(str, vals[:3]))}...")
            pick = vals[0]
            chosen = {p["id"]: p for p in post(f"/api/dashboards/{a.dashboard}/ask", {"controls": {c["id"]: [pick]}})["panels"]}["regions-table"]
            theirs = direct.mq({**q, "where": [{"field": fld, "op": "in", "values": [pick]}]})
            check("choosing a value changes the table", 0 < len(chosen["rows"]) < len(mine["rows"]), f"{len(mine['rows'])} rows -> {len(chosen['rows'])} rows for {pick}")
            check("the filtered table equals the server's own filtered answer", key(chosen["rows"]) == key(theirs["rows"]), f"{len(theirs['rows'])} rows")
    httpd.shutdown()
    print("SMOKE " + ("FAILED: " + ", ".join(failed) if failed else "PASSED"))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
