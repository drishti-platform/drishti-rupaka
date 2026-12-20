# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""One headless browser flow of the canvas over a REAL server and console (the framework's own report stack, with this module's .dmod on the server and its console part as a plugin):

    python tools/studio_flow_check.py --framework FW --rachana RACHANA --modules-home DIR [--keep]

A shipped report is copied to the person's workspace (the designer's "Copy and design"), opened in the canvas (/bi/studio/<item>: the old YAML is converted as a LOAD and a
banner says so), previewed with the real data (the server asked each panel as the person: no panel but the ones the canvas cannot draw says an error), edited in the Advanced
text, saved (a NEW item: the old report is never rewritten) and reopened: the same bytes, no banner, no console error. Needs the framework built (`build jar`), this module packed
into a modules folder (the IT's `tests/it/target/modules-home`), Playwright and its Chromium (`uv run --with playwright==1.64.0 python tools/studio_flow_check.py ...`).
Ports 18590 (server) and 17590 (console). Exit 0 when every step passed, 1 otherwise."""
from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import studio_assets  # noqa: E402


def access_steps(browser, helpers, base: str, item: str, text: str) -> list[tuple[str, bool, str]]:
    """Another person, with no right on the report of the first one's own workspace: the canvas neither shows it nor writes it."""
    page = helpers.sign_in(browser, "rita")
    read = page.evaluate("async (id) => { const r = await fetch('/bi/api/items/' + id, {credentials: 'same-origin'}); return {status: r.status, text: await r.text()}; }", item)
    out = [("another person cannot read the report the canvas would open", read["status"] in (403, 404) and "edited in the canvas" not in read["text"], read["status"])]
    page.goto(f"{base}/bi/studio/{item}")
    page.wait_for_load_state("networkidle")
    shown = page.evaluate("() => (window.__studio && window.__studio.writer ? window.__studio.writer.text : '') + document.documentElement.outerHTML")
    out.append(("the canvas shows that person nothing of it", "edited in the canvas" not in shown, page.evaluate("() => document.body.innerText.slice(0, 160)")))
    for how, path, body in (("PUT", item, {"body": "# taken over\n" + text, "message": "Saved from the canvas"}), ("POST", item + "/publish", {})):       # the canvas's own calls (studio-host.js)
        said = page.evaluate("""async ([m, p, body]) => { const r = await fetch('/bi/api/items/' + p, {method: m, credentials: 'same-origin', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)});
            return {status: r.status, text: await r.text()}; }""", [how, path, body])
        out.append((f"that person's {how} of the report is refused", said["status"] in (403, 404) and "edited in the canvas" not in said["text"], (said["status"], said["text"][:120])))
    page.context.close()
    owner = helpers.sign_in(browser, "wes")
    now = owner.evaluate("async (id) => (await (await fetch('/bi/api/items/' + id, {credentials: 'same-origin'})).json()).body", item)
    out.append(("the report is as its owner saved it", now == text, ""))
    owner.context.close()
    return out


def steps(browser, stack_mod, report_stack) -> list[tuple[str, bool, str]]:
    out: list[tuple[str, bool, str]] = []
    ok = lambda name, cond, note="": out.append((name, bool(cond), str(note)))     # noqa: E731
    helpers = __import__("rupaka_report_helpers")
    page = helpers.sign_in(browser, "wes")
    errs = page.errors
    page.on("console", lambda m: errs.append(m.text) if m.type == "error" else None)
    page.on("console", lambda m: print(f"[browser {m.type}] {m.text[:300]}", flush=True) if m.type in ("error", "warning") else None)
    page.on("response", lambda r: print(f"[browser {r.status}] {r.url[:200]}", flush=True) if r.status >= 400 else None)
    base = report_stack.CONSOLE_URL
    shipped = page.evaluate("async () => (await (await fetch('/bi/api/items/file:report:test-trades-overview', {credentials: 'same-origin'})).json())")
    old_body = shipped["body"]
    made = page.evaluate("""async (body) => { const r = await fetch('/bi/api/workspaces/me/items', {method: 'POST', credentials: 'same-origin', headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({kind: 'report', title: 'Canvas flow', body})}); return await r.json(); }""", old_body)
    old_id = made["id"]
    old_body = page.evaluate("async (id) => (await (await fetch('/bi/api/items/' + id, {credentials: 'same-origin'})).json()).body", old_id)   # as stored (the title line may be rewritten)
    ok("the old report is copied to the person's workspace (Copy and design)", bool(old_id) and "rachana" in old_body, old_id)
    page.goto(f"{base}/bi/studio/{old_id}")
    try:
        page.wait_for_selector("#studio[data-ready=yes]", timeout=60000)
    except Exception:                                                      # say what the page shows before failing
        print("[page]", page.evaluate("() => document.getElementById('studio') ? document.getElementById('studio').outerHTML.slice(0, 600) : document.body.innerText.slice(0, 600)"), flush=True)
        raise
    page.wait_for_function("() => Number(document.getElementById('studio').dataset.painted || 0) >= 1", timeout=60000)
    note = page.locator("[data-rs=migrated-note]")
    ok("opening an old report says it was converted and writes nothing", note.is_visible() and "NEW item" in note.inner_text())
    panels = page.evaluate("() => window.__studio.vmView.viewModel.panels.map(p => ({id: p.id, kind: p.kind, error: p.error || null, srcLine: p.srcLine || 0}))")
    ok("the preview painted the server's panels with their source lines", len(panels) > 0 and all(p["srcLine"] > 0 for p in panels), panels)
    drawn = [p for p in panels if not p["error"]]
    ok("at least one panel is drawn from real data (the others say why in words)", len(drawn) > 0, panels)
    ok("the Fields tree is the model as the person sees it", page.evaluate("() => document.querySelector('[data-rs=fields]').textContent.length") > 20)
    first = page.evaluate("() => { const s = window.__studio; const id = s.vmView.viewModel.panels[0].id; s.vmView.dispatchEvent(new Event('x')); return id; }")
    page.evaluate("(id) => { const el = window.__studio.vmView.shadowRoot ? window.__studio.vmView.shadowRoot.querySelector('[data-panel=\"' + id + '\"]') : null; if (el) el.click(); }", first)
    sel = page.evaluate("() => window.__studio.state.selected")
    ok("a click on a panel selects the item that made it (the source-line key)", sel and re.match(r"^(pages\[\d+\]\.)?panels\[\d+\]$", sel), sel)
    page.click("[data-rs=advanced]")
    text0 = page.evaluate("() => window.__studio.writer.text")
    page.evaluate("() => { const cm = window.__studio.editor.cm; cm.replaceRange('# edited in the canvas\\n', {line: 0, ch: 0}); }")
    page.wait_for_function("() => window.__studio.writer.dirty", timeout=10000)
    text1 = page.evaluate("() => window.__studio.writer.text")
    ok("typing in Advanced is one command on the writer", text1 == "# edited in the canvas\n" + text0 and page.evaluate("() => window.__studio.writer.canUndo()"))
    page.wait_for_function("() => window.__studio.state.problems !== undefined", timeout=10000)
    page.click("[data-rs=save]")
    page.wait_for_function("(old) => window.__studio.state.path !== old && !window.__studio.writer.dirty", arg=old_id, timeout=30000)
    new_id = page.evaluate("() => window.__studio.state.path")
    stored = page.evaluate("async (id) => (await (await fetch('/bi/api/items/' + id, {credentials: 'same-origin'})).json())", new_id)
    ok("save wrote a NEW item whose body is the text, byte for byte", new_id != old_id and stored["body"] == text1, new_id)
    after = page.evaluate("async (id) => (await (await fetch('/bi/api/items/' + id, {credentials: 'same-origin'})).json())", old_id)
    ok("the old report is untouched", after["body"] == old_body)
    page.goto(f"{base}/bi/studio/{new_id}")
    page.wait_for_selector("#studio[data-ready=yes]", timeout=60000)
    page.wait_for_function("() => Number(document.getElementById('studio').dataset.painted || 0) >= 1", timeout=60000)
    ok("reopening the saved item gives the identical bytes and no banner", page.evaluate("() => window.__studio.writer.text") == text1 and not page.locator("[data-rs=migrated-note]").is_visible())
    # S4: a structural command on the real server: the copy is painted by the server, the undo gives the bytes back
    where = page.evaluate("() => { const d = window.__studio.writer.parse.doc || {}; return Array.isArray(d.panels) ? 'panels' : Array.isArray(((d.pages || [])[0] || {}).panels) ? 'pages[0].panels' : ''; }")
    if where:
        count = f"() => (window.__studio.writer.parse.doc.{where.replace('pages[0]', 'pages[0]')}).length"
        n0 = page.evaluate(count)
        painted0 = int(page.evaluate("() => document.getElementById('studio').dataset.painted || 0"))
        page.evaluate("(w) => window.__studio.writer.setSelection([w + '[0]'])", where)
        page.evaluate("() => window.__studio.acts.duplicate()")
        page.wait_for_function("([f, n]) => eval('(' + f + ')()') === n + 1", arg=[count, n0], timeout=10000)
        page.wait_for_function("(n) => Number(document.getElementById('studio').dataset.painted || 0) > n", arg=painted0, timeout=60000)
        ok("Duplicate is one command, selects the copy and the server paints the new page", page.evaluate("() => window.__studio.writer.selection[0]") == where + "[1]", where)
        page.evaluate("() => window.__studio.writer.undo()")
        ok("Undo gives the bytes back", page.evaluate("() => window.__studio.writer.text") == text1)
    # C2: the saved item, opened from the report page, says in words that it is a Sutra for the canvas, never a parser error
    page.goto(f"{base}/bi/r/{new_id}")
    try:
        page.wait_for_function("() => document.body.innerText.toLowerCase().includes('canvas')", timeout=30000)
    except Exception:
        pass                                                               # the step below says what the page shows
    words = page.evaluate("() => document.body.innerText")
    ok("the report page on a saved Sutra names the canvas and shows no parser error", "canvas" in words.lower() and "unknown key" not in words.lower(), words[:200])
    out += access_steps(browser, helpers, base, new_id, text1)
    ok("no console error on the way", not [e for e in errs if "favicon" not in e], errs[:3])
    return out


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--framework", required=True, help="the framework checkout (built: lib/drishti-server-*-exec.jar)")
    ap.add_argument("--rachana", required=True, help="a drishti-rachana checkout holding the Studio bundle and the Elements pack the page names")
    ap.add_argument("--modules-home", required=True, help="a modules folder with the stock .dmod packages and rupaka (tests/it/target/modules-home after `app.py it`)")
    ap.add_argument("--elements-dist", help="an Elements dist folder whose css files complete the pack (see studio_assets.py)")
    a = ap.parse_args()
    fw = Path(a.framework).expanduser().resolve()
    for p in (fw / "drishti-console" / "tests", fw / "tools", fw / "drishti-console"):
        sys.path.insert(0, str(p))
    if studio_assets.place(Path(a.rachana).expanduser(), ROOT / "console-plugin/rupaka/static/studio", Path(a.elements_dist).expanduser() if a.elements_dist else None):
        return 1
    os.environ["APP_TEST_RUPAKA"] = str(ROOT)
    import rupaka_assets
    import testenv
    tmp = Path(tempfile.mkdtemp(prefix="studio-flow-", dir=os.environ.get("TMPDIR")))
    testenv.scrub()                                                       # the harness's one environment: every DRISHTI_* is then ours
    os.environ["DRISHTI_CONSOLE__PLUGINS__DIRS"] = rupaka_assets.plugin_dirs(tmp / "plugins") or ""
    import rupaka_report_stack as rs
    rs.SERVER_PORT, rs.CONSOLE_PORT = 18590, 17590
    rs.PACKS = [rs.lane_profile.FIXTURE_PACK]                              # the modules folder holds rupaka and no stock pack: the fixture's own pack is the data
    rs.PACKS_ENV = ",".join(rs.PACKS)

    class Stack(rs.OwnReportStack):
        def start(self):
            self.server_args = [f"--drishti.modules.home={Path(a.modules_home).expanduser().resolve()}"]
            return super().start()

    stack = Stack(tmp)
    results: list[tuple[str, bool, str]] = []
    try:
        stack.start()
        from playwright.sync_api import sync_playwright
        with sync_playwright() as p:
            browser = p.chromium.launch()
            results = steps(browser, sys.modules[__name__], rs)
            browser.close()
    finally:
        stack.close()
    bad = 0
    for name, passed, note in results:
        print(f"{name}: {'ok' if passed else 'FAIL'} {note if (not passed or len(str(note)) < 80) else ''}")
        bad += 0 if passed else 1
    print("ok" if results and not bad else f"{bad} step(s) failed")
    return 1 if bad or not results else 0


if __name__ == "__main__":
    sys.exit(main())
