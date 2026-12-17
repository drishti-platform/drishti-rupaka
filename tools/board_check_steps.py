# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The steps of the real-board check (tools/board_check.py): what a person does on one real report and what the page must then show. Each step prints one line,
`ok` or the word of what was missing; the run ends with the number that failed (0: the page's linked frame holds)."""
from __future__ import annotations

import os
import re
import time
from pathlib import Path

# Where the bars of a painted chart are, in page pixels: the chart's canvas is read back and the pixels of the bar colour (the series' blue) are projected on the category axis.
BARS = """([vis, horizontal]) => {
  const cv = document.querySelector('[data-sutra="' + vis + '"] canvas');
  if (!cv) { return null; }
  const w = cv.width, h = cv.height, d = cv.getContext('2d').getImageData(0, 0, w, h).data, k = cv.getBoundingClientRect().width / w;
  const hit = (i) => d[i + 3] > 200 && d[i + 2] > 200 && d[i] < 170 && d[i + 1] > 120 && d[i + 1] < 200;
  const n = horizontal ? h : w, on = new Array(n).fill(0);
  for (let y = 0; y < h; y++) { for (let x = 0; x < w; x++) { if (hit((y * w + x) * 4)) { on[horizontal ? y : x]++; } } }
  const runs = []; let from = -1;
  for (let i = 0; i <= n; i++) { const t = i < n && on[i] > 3; if (t && from < 0) { from = i; } if (!t && from >= 0) { if (i - from > 3) { runs.push([from, i - 1]); } from = -1; } }
  const r = cv.getBoundingClientRect();
  return runs.map(([a, b]) => {
    let lo = 1e9, hi = -1, top = 1e9, bot = -1;
    for (let q = a; q <= b; q++) { for (let o = 0; o < (horizontal ? w : h); o++) { const x = horizontal ? o : q, y = horizontal ? q : o; if (hit((y * w + x) * 4)) { lo = Math.min(lo, o); hi = Math.max(hi, o); } } }
    return horizontal ? { x: r.left + (lo + hi) / 2 * k, y: r.top + (a + b) / 2 * k, w: (hi - lo) * k, h: (b - a) * k } : { x: r.left + (a + b) / 2 * k, y: r.top + (lo + hi) / 2 * k, w: (b - a) * k, h: (hi - lo) * k };
  });
}"""

CARD = """() => [...document.querySelectorAll('section.bi-vis-card')].map((c) => {
  const v = c.querySelector('.dv-metric-value'), r = v ? v.getBoundingClientRect() : null, b = c.getBoundingClientRect();     // the card itself: a figure pushed out of it is the blank card
  return { id: c.getAttribute('data-visual') || c.className, text: v ? v.textContent.trim() : '', inside: !!r && r.top >= b.top - 1 && r.bottom <= b.bottom + 3 };
})"""

TABLE = """() => { const rows = [...document.querySelectorAll('section.bi-vis-table tbody tr, section.bi-vis-table [role=row]')].map((r) => [...r.querySelectorAll('td,[role=gridcell]')].map((c) => c.textContent.trim())).filter((r) => r.length); return rows; }"""


class Check:
    def __init__(self, shots: Path | None):
        self.failed, self.shots, self.n = [], shots, 0

    def step(self, name: str, ok: bool, detail: str = "") -> bool:
        print(f"[board-check] {'ok     ' if ok else 'MISSING'} {name}{(' - ' + str(detail)) if detail and not ok else ''}", flush=True)
        if not ok:
            self.failed.append(name)
        return ok

    def shot(self, page, name: str) -> None:
        if self.shots:
            self.shots.mkdir(parents=True, exist_ok=True)
            self.n += 1
            page.screenshot(path=str(self.shots / f"{self.n:02d}-{name}.png"), full_page=True)


def settled(page, timeout=30000):
    page.wait_for_function("() => document.querySelectorAll('section.bi-vis').length > 0 && [...document.querySelectorAll('section.bi-vis')].every((v) => v.querySelector('.dv-panel, .bi-vis-msg, table'))", timeout=timeout)
    page.wait_for_timeout(600)


def table_when(page, ok):
    """The table's rows once `ok(rows)` holds (the table answers after the cards: a live tick or a slow answer must not read as a failure), else the last rows."""
    rows = page.evaluate(TABLE)
    for _ in range(16):
        if rows and ok(rows):
            break
        page.wait_for_timeout(500)
        rows = page.evaluate(TABLE)
    return rows


def cards(page):
    return {c["id"]: c for c in page.evaluate(CARD)}


def login(page, console: str, password: str) -> None:
    page.goto(console + "/login?next=/bi/catalogue")
    page.fill("#lu", "rita")
    page.fill("#lp", password)
    page.click("button[type=submit]")
    page.wait_for_url(lambda u: "/login" not in u)


def run(stack, console: str, report: str, password: str, shots: Path | None, keep: bool) -> int:
    from playwright.sync_api import sync_playwright
    chk = Check(shots)
    with sync_playwright() as p:
        browser = p.chromium.launch()
        page = browser.new_context(viewport={"width": 1500, "height": 1000}).new_page()
        errors = []
        page.on("pageerror", lambda e: errors.append(str(e)))
        login(page, console, password)
        page.goto(f"{console}/bi/r/{report}")
        settled(page)
        explore(page, chk)
        cards_and_star(page, chk)
        map_shapes(page, chk)
        matrix_header(page, chk)
        phone(page, chk)
        chk.step("no script error on the page", not errors, errors[:3])
        browser.close()
    print(f"[board-check] {len(chk.failed)} missing" + (": " + "; ".join(chk.failed) if chk.failed else ""), flush=True)
    return 1 if chk.failed else 0


def explore(page, chk: Check) -> None:
    chk.step("the page's linked frame is on", page.get_attribute("#biCanvas", "data-linked") == "on")
    # a text is a markdown panel the server wrote into the report's answer (no question is asked for it)
    note = page.inner_text("[data-sutra=note]") if page.locator("[data-sutra=note]").count() else ""
    chk.step("a text is drawn by the Sutra painter from the report's answer", "board check" in note and "**" not in note, note[:80])
    chk.step("the live indicator is on after the load", page.evaluate("() => { const e = document.querySelector('.bi-live-state'); return e ? e.className + '|' + (e.textContent || '').trim() + '|' + (document.querySelector('.bi-live-time') || {}).textContent : 'no indicator'; }").split("|")[1] in ("Live", "Stale"), page.evaluate("() => (document.querySelector('.bi-live-state')||{}).className + '|' + (document.querySelector('.bi-live-state')||{}).textContent"))
    # 1. the painted figures: every card shows its figure inside its box (the blank cards), the charts draw their bars (the blank charts)
    c0 = cards(page)
    chk.step("every card shows its figure inside its box", len(c0) == 2 and all(c["text"] and c["inside"] for c in c0.values()), c0)
    total = int(c0.get("bonds", {}).get("text") or 0) if c0 else 0
    ratings = page.evaluate(BARS, ["by-rating", False])
    curves = page.evaluate(BARS, ["by-curve", True])
    chk.step("the column chart draws its bars", bool(ratings) and len(ratings) >= 5, len(ratings or []))
    chk.step("the bar chart draws its bars", bool(curves) and len(curves) >= 3, len(curves or []))
    chk.shot(page, "drawn")
    # 2. cross-filter: a click on a bar filters the others, not the chart itself; the same click again lets go
    rows0 = page.evaluate(TABLE)
    curves = sorted(curves, key=lambda b: b["y"])
    page.mouse.click(curves[0]["x"], curves[0]["y"])
    page.wait_for_timeout(1500)
    settled(page)
    c1 = cards(page)
    n1 = int(c1["bonds"]["text"] or 0)
    chk.step("a click on a bar filters the page (the count falls)", 0 < n1 < total, (total, n1))
    rows1 = table_when(page, lambda r: len({x[2] for x in r}) == 1)
    chk.step("the table holds only the clicked curve", bool(rows1) and len({r[2] for r in rows1}) == 1, rows1[:3])
    chk.step("the chart clicked keeps every bar (it is not filtered by itself)", len(page.evaluate(BARS, ["by-curve", True]) or []) == len(curves))
    chk.shot(page, "cross-filter")
    again = sorted(page.evaluate(BARS, ["by-curve", True]), key=lambda b: b["y"])          # the page moved down a line for the chip: look again
    page.mouse.click(again[0]["x"], again[0]["y"])
    page.wait_for_timeout(1500)
    settled(page)
    chk.step("the same click again lets go", int(cards(page)["bonds"]["text"] or 0) == total)
    # 3. brush: a pick of several columns (shift on each) is one brush of the chart; the others follow
    picked = []
    for i, mods in enumerate(([], ["Shift"], ["Shift"])):
        cols = sorted(page.evaluate(BARS, ["by-rating", False]), key=lambda b: b["x"])
        c = cols[i]
        page.keyboard.down("Shift") if mods else None
        page.mouse.click(c["x"], c["y"])
        page.keyboard.up("Shift") if mods else None
        page.wait_for_timeout(1200)
        settled(page)
    n2 = int(cards(page)["bonds"]["text"] or 0)
    rows2 = table_when(page, lambda r: len({x[1] for x in r}) <= 3)
    chk.step("a brush over three columns narrows the page", 0 < n2 < total, (total, n2))
    chk.step("the table holds at most the three brushed ratings", bool(rows2) and 1 <= len({r[1] for r in rows2}) <= 3, rows2[:3])
    chk.shot(page, "brush")
    page.keyboard.press("Escape")
    page.wait_for_timeout(1000)
    if int(cards(page)["bonds"]["text"] or 0) != total:
        clear = page.locator("button:has-text('Clear'), .bi-chip-x, .dl-chip .dl-close").first
        if clear.count():
            clear.click()
            page.wait_for_timeout(1500)
    chk.step("the brush clears", int(cards(page)["bonds"]["text"] or 0) == total)
    # the foot of a limited table: "first 8 of 32" with Show all, and the answer's partial mark said by the page
    foot = page.inner_text("section.bi-vis-table .bi-vis-foot") if page.locator("section.bi-vis-table .bi-vis-foot").count() else page.inner_text("section.bi-vis-table")
    chk.step("a table the limit cut says how many it shows of how many", re.search(r"first 8 of \d+", foot) is not None, foot[-120:])
    page.locator("section.bi-vis-table button:has-text('Show all')").first.click()
    page.wait_for_timeout(1500)
    settled(page)
    chk.step("Show all asks for the rest", len(page.evaluate(TABLE)) > 8, len(page.evaluate(TABLE)))
    # a field parameter: the one pick changes the field the chart draws and asks only the visuals that read it
    first = len(page.evaluate(BARS, ["by-param", False]) or [])
    page.click(".bi-live-pause")          # the live ticks ask every visual: paused, only the pick asks
    page.wait_for_timeout(800)
    asked = []
    page.on("request", lambda r: asked.append(r.post_data or "") if r.method == "POST" and "/query" in r.url else None)
    page.click("[data-param-bar] [role=combobox]")
    page.locator("[role=option]", has_text="CURVE").first.click()
    page.wait_for_timeout(1500)
    settled(page)
    second = len(page.evaluate(BARS, ["by-param", False]) or [])
    chk.step("a field parameter changes the field the chart draws", first > second >= 3, (first, second))
    chk.step("and asks only the visual that reads it", bool(asked) and all('"visual":"by-param"' in a.replace(" ", "") for a in asked), [a[:80] for a in asked[:3]])
    page.click("[data-param-bar] [role=combobox]")
    page.locator("[role=option]", has_text="RATING").first.click()
    page.wait_for_timeout(1200)
    page.click(".bi-live-pause")          # live again
    page.wait_for_timeout(800)
    # 4. as-of: a past day on the time control answers from the lake, the live-only table says so
    page.click("drishti-select[data-time-mode] .di-select-control")
    opts = page.locator("[role=option]").all_inner_texts()
    past = [o for o in opts if "live" not in o.lower() and o.strip()]
    chk.step("the time control offers a day besides live", bool(past), opts)
    if past:
        page.locator("[role=option]", has_text=past[0]).first.click()
        page.wait_for_timeout(2000)
        settled(page)
        body = page.inner_text("body")
        chk.step("an as-of day is said on the page", "live only" in body.lower() or "as of" in body.lower() or "as-of" in body.lower(), body[:200])
        chk.shot(page, "as-of")
        page.click("drishti-select[data-time-mode] .di-select-control")
        page.locator("[role=option]", has_text="Now (live)").first.click()
        page.wait_for_timeout(2000)
        settled(page)
    # 5. live: the stamp moves without a touch
    before = page.inner_text(".bi-live-time")
    page.wait_for_function("(b) => document.querySelector('.bi-live-time').textContent !== b", arg=before, timeout=20000)
    chk.step("the live stamp moves on its own", True)
    chk.step("the figure still stands after the ticks", int(cards(page)["bonds"]["text"] or 0) == total)


# the title of every visual, measured: width and lines as the person sees them (a title squeezed to a character a line is the 390 px defect)
TITLES = """() => [...document.querySelectorAll('section.bi-vis .bi-vis-title')].map((t) => {
  const r = t.getBoundingClientRect(), lh = parseFloat(getComputedStyle(t).lineHeight) || 18;
  return { id: t.closest('section.bi-vis').getAttribute('data-visual') || t.textContent, text: t.textContent.trim(), w: Math.round(r.width), lines: Math.round(r.height / lh) };
})"""


def cards_and_star(page, chk: Check) -> None:
    """The report's mark card (a tap on a bar of a visual that names a tooltip page) and its star menu (the bookmarks): both are Elements' views overlays, drawn through the views_core handle."""
    page.locator("[data-sutra=tip-bars]").scroll_into_view_if_needed()          # BARS reads page pixels as the window sees them: the chart must be in view
    page.wait_for_timeout(500)
    bars = sorted(page.evaluate(BARS, ["tip-bars", True]) or [], key=lambda b: b["y"])
    chk.step("the bar chart that names a tooltip page draws its bars", len(bars) >= 3, len(bars))
    if bars:
        page.mouse.click(bars[0]["x"], bars[0]["y"])
        page.wait_for_selector("[data-card]", timeout=15000)
        page.wait_for_function("() => { const c = document.querySelector('[data-card]'); return !!c && /\\d/.test(c.textContent) && !c.querySelector('.dv-loading'); }", timeout=15000)
        card = page.inner_text("[data-card]")
        chk.step("a tap on a bar opens the mark card with the tooltip page's figure", "Bonds" in card and any(ch.isdigit() for ch in card), card[:120])
        chk.shot(page, "mark-card")
        page.keyboard.press("Escape")
        page.wait_for_timeout(500)
        chk.step("Escape closes the mark card", page.locator("[data-card]").count() == 0)
    page.click("[data-bookmarks]")
    page.wait_for_selector(".dv-star-menu", timeout=10000)
    menu = page.inner_text(".dv-star-menu")
    chk.step("the star opens the bookmarks menu", "Everything" in menu, menu[:80])
    chk.shot(page, "star-menu")
    page.keyboard.press("Escape")
    page.wait_for_timeout(300)


def matrix_header(page, chk: Check) -> None:
    """A matrix names its row and column fields in its header by their label (RATING, CURVE), not by the field name of the whole column (bond_RATING)."""
    page.locator("[data-sutra=rc-matrix]").scroll_into_view_if_needed()
    page.wait_for_selector("[data-sutra=rc-matrix] thead th", timeout=15000)
    heads = [t.strip() for t in page.locator("[data-sutra=rc-matrix] thead th").all_inner_texts() if t.strip()]
    chk.step("the matrix header says RATING and CURVE, not bond_RATING and bond_CURVE", "RATING" in heads and "CURVE" in heads and not any("bond_" in t for t in heads), heads[:4])


def map_shapes(page, chk: Check) -> None:
    """The map helper of drishti-maps, as the Sutra painter's map reads it (Drishti.elements.maps.geoHelper over the vendored shapes): present, and its world shapes (the vendored map files) load: the panel says "The map data did not load." when either fails."""
    got = page.evaluate("""async () => { const E = window.Drishti.elements, P = E && E.maps, geo = P ? P.geoHelper({ base: window.Drishti.bi.mapsBase || E.kernel.staticUrl('vendor/echarts/maps/') }) : null; if (!geo) { return 'no map helper (the maps library is not where the page looks)'; }
      try { const w = await geo.world(); return w && w.shapes ? 'ok' : 'world shapes empty'; } catch (e) { return 'world did not load: ' + e; } }""")
    chk.step("the map helper loads the world shapes", got == "ok", got)


def phone(page, chk: Check) -> None:
    """At 390 px: no title is squeezed to a character a line, and the page does not scroll sideways."""
    page.set_viewport_size({"width": 390, "height": 844})
    page.wait_for_timeout(1500)
    page.evaluate("""() => document.querySelectorAll('section.bi-vis .bi-vis-tools').forEach((t) => { for (let i = 0; i < 4; i++) {      /* the extra tools of a drill-down bar (up, down, expand, next level) and a long title: what squeezed the title */
      const b = document.createElement('button'); b.className = 'bi-vis-btn'; b.textContent = '+'; t.appendChild(b); } })""")
    page.evaluate("() => document.querySelectorAll('.bi-vis-title').forEach((t) => { t.textContent = 'MTM by desk (click a bar to filter the page)'; })")
    titles = page.evaluate(TITLES)
    bad = [t for t in titles if t["text"] and (t["w"] < 60 or t["lines"] > 3)]
    chk.step("at 390 px every visual's title keeps a readable width", bool(titles) and not bad, bad[:3])
    chk.step("at 390 px the page does not scroll sideways", page.evaluate("() => document.documentElement.scrollWidth <= window.innerWidth + 1"))
    chk.shot(page, "phone-390")
    page.set_viewport_size({"width": 1500, "height": 1000})
