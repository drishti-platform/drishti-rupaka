# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The canvas's start page (/bi/studio) in Chromium over a stub of the item and model APIs (no server): the person's drafts of every writable workspace are listed in Elements'
NavList, the new-report form (Title, Model or dataset, Workspace) posts a report item whose body is the starter Sutra, and the page then goes to /bi/studio/<new item>.

    uv run --with playwright==1.64.0 python tools/studio_start_check.py --rachana RACHANA     (RACHANA: a checkout, for the pinned Elements pack under js/vendor)

Exit 0 when every step passed, 1 otherwise."""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent
PLUGIN = ROOT / "console-plugin/rupaka/static"
PIN = re.search(r'STUDIO_ELEMENTS = "([^"]+)"', (ROOT / "console-plugin/rupaka/routes/pages_routes.py").read_text(encoding="utf-8")).group(1)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--rachana", required=True)
    elements = Path(ap.parse_args().rachana) / "js/vendor/drishti-elements" / PIN
    if not elements.exists():
        print(f"studio_start_check: the Elements pack {PIN} is not under {elements}")
        return 1
    posts, fails = [], []
    text = lambda p: p.read_text(encoding="utf-8")  # noqa: E731

    def handler(route, req):
        path = req.url.split("://", 1)[1]
        path = path[path.index("/"):].split("?")[0]
        ok = lambda d, s=200: route.fulfill(status=s, content_type="application/json", body=json.dumps(d))  # noqa: E731
        files = {"/e.css": ("text/css", elements / "drishti-elements.css"), "/s.css": ("text/css", PLUGIN / "css/drishti_rupaka-studio-start.css"), "/e.js": ("text/javascript", elements / "drishti-elements.js"),
                 "/host.js": ("text/javascript", PLUGIN / "js/drishti_rupaka-studio-host.js"), "/home.js": ("text/javascript", PLUGIN / "js/drishti_rupaka-studio-home.js")}
        if path == "/":
            return route.fulfill(content_type="text/html; charset=utf-8", body='<!doctype html><link rel=stylesheet href="/e.css"><link rel=stylesheet href="/s.css"><script src="/e.js"></script>'
                                 '<script src="/host.js"></script><script src="/home.js" defer></script><div id=studio-start class="rs rss"></div>')
        if path in files:
            return route.fulfill(content_type=files[path][0] + "; charset=utf-8", body=text(files[path][1]))
        if path == "/bi/api/workspaces":
            return ok([{"id": "p", "name": "Me", "personal": True, "role": "admin"}, {"id": "w2", "name": "Risk", "role": "member"}, {"id": "s", "name": "Shipped", "shipped": True, "role": "admin"}])
        if path.startswith("/bi/api/workspaces/") and path.endswith("/items") and req.method == "GET":
            return ok([{"id": "r/" + path.split("/")[4], "kind": "report", "title": "Draft in " + path.split("/")[4], "status": "draft"}])
        if path == "/bi/model-api/datasets":
            return ok({"models": [{"name": "trades", "title": "Trades", "query": "trades@1"}], "items": [], "packs": []})
        if req.method == "POST" and path.endswith("/items"):
            posts.append((path, json.loads(req.post_data)))
            return ok({"id": "new/1"}, 201)
        if path.startswith("/bi/studio/"):
            posts.append(("goto", path))
            return route.fulfill(content_type="text/html", body="canvas")
        return ok({}, 404)

    def step(name, cond, note=""):
        print(f"{name}: {'ok' if cond else 'FAIL'} {note}")
        if not cond:
            fails.append(name)

    with sync_playwright() as p:
        b = p.chromium.launch()
        pg = b.new_page()
        errs: list[str] = []
        pg.on("pageerror", lambda e: errs.append(str(e)))
        pg.on("console", lambda m: errs.append(m.text) if m.type in ("error", "warning") else None)
        pg.route("**/*", handler)
        pg.goto("http://stub.invalid/")
        pg.wait_for_function("document.querySelector('[data-rs=start-drafts]') && document.querySelector('[data-rs=start-drafts]').textContent.includes('Draft in w2')", timeout=15000)
        drafts = pg.inner_text("[data-rs=start-drafts]")
        step("the drafts of every writable workspace are listed, the shipped folder's are not", "Draft in me" in drafts and "Draft in w2" in drafts and "Draft in s" not in drafts, drafts.replace("\n", " | "))
        step("the new-report form asks title, model or dataset and workspace", all(w in pg.inner_text("[data-rs=start-new]") for w in ("Title", "Model or dataset", "Workspace")))
        pg.fill("[data-rs=start-new] input:not([type=hidden])", "Sales by region")
        pg.get_by_text("Pick one").first.click()
        pg.get_by_text("Trades (trades@1)").first.click()
        pg.get_by_role("button", name="Start designing").click()
        pg.wait_for_function("document.body.textContent.trim() === 'canvas'", timeout=10000)
        item = [x for x in posts if x[0].endswith("/items")]
        step("Start designing posts a report item with the starter Sutra in the chosen workspace", len(item) == 1 and item[0][0] == "/bi/api/workspaces/me/items" and item[0][1]["kind"] == "report"
             and item[0][1]["body"] == 'rachana: 1.7\nsutra: sales-by-region\nversion: 1\nmodel: "trades@1"\npage:\n  title: "Sales by region"\npanels: []\n', str(item))
        step("and opens the new item in the canvas", ("goto", "/bi/studio/new/1") in posts, str(posts[-1]))
        step("no console error", not errs, "; ".join(errs[:3]))
        b.close()
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
