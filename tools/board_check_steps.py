# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The steps of the real-board check (tools/board_check.py): what a person does on one real report and what the page must then show. Each step prints one line,
`ok` or the word of what was missing; the run ends with the number that failed (0: the page's linked frame holds)."""
from __future__ import annotations

import re
import time
from pathlib import Path

VIOLATIONS = "window.__csp = []; document.addEventListener('securitypolicyviolation', e => window.__csp.push(e.violatedDirective + ' ' + e.blockedURI));"

# What an ECharts instance inside a visual drew (the engine's own state, not pixels): its categories and the values of each series.
CHART = """(vis) => {
  const host = [...document.querySelectorAll('[data-visual="' + vis + '"] *')].find((e) => e._echarts_instance_ || (window.echarts && echarts.getInstanceByDom(e)));
  if (!host) { return null; }
  const c = echarts.getInstanceByDom(host), o = c.getOption();
  const ax = (o.xAxis && o.xAxis[0] && o.xAxis[0].type === 'category') ? o.xAxis[0] : (o.yAxis && o.yAxis[0] && o.yAxis[0].type === 'category') ? o.yAxis[0] : null;
  const r = host.getBoundingClientRect();
  return { categories: ax ? ax.data : null, horizontal: !!(o.yAxis && o.yAxis[0] && o.yAxis[0].type === 'category'), box: [r.left, r.top, r.width, r.height],
           series: o.series.map((s) => ({ type: s.type, name: s.name, values: (s.data || []).map((d) => (d && typeof d === 'object' && 'value' in d ? d.value : d)) })) };
}"""

# Where a category's mark is, in page pixels (the first series' bar layout).
MARK = """([vis, category]) => {
  const host = [...document.querySelectorAll('[data-visual="' + vis + '"] *')].find((e) => window.echarts && echarts.getInstanceByDom(e));
  const c = echarts.getInstanceByDom(host), o = c.getOption();
  const horizontal = o.yAxis[0].type === 'category', cats = horizontal ? o.yAxis[0].data : o.xAxis[0].data, i = cats.indexOf(category);
  if (i < 0) { return null; }
  const lay = c.getModel().getSeriesByIndex(0).getData().getItemLayout(i), r = host.getBoundingClientRect();
  return { x: r.left + lay.x + lay.width / 2, y: r.top + lay.y + lay.height / 2, w: lay.width, h: lay.height };
}"""


class Check:
    def __init__(self, shots: Path | None):
        self.failed, self.shots, self.n = [], shots, 0

    def step(self, name: str, ok: bool, detail: str = "") -> bool:
        print(f"[board-check] {'ok     ' if ok else 'MISSING'} {name}{(' - ' + detail) if detail and not ok else ''}", flush=True)
        if not ok:
            self.failed.append(name)
        return ok

    def shot(self, page, name: str) -> None:
        if self.shots:
            self.shots.mkdir(parents=True, exist_ok=True)
            self.n += 1
            page.screenshot(path=str(self.shots / f"{self.n:02d}-{name}.png"))


def settled(page, timeout=30000):
    page.wait_for_function("() => !document.querySelector('.bi-vis-busy') && document.querySelectorAll('.bi-vis').length > 0 && [...document.querySelectorAll('.bi-vis')].every((v) => v.querySelector('.bi-vis-ms') || v.classList.contains('bi-vis-failed'))", timeout=timeout)


def run(stack, console: str, report: str, password: str, shots: Path | None, keep: bool) -> int:
    from playwright.sync_api import sync_playwright
    chk = Check(shots)
    with sync_playwright() as p:
        browser = p.chromium.launch()
        ctx = browser.new_context(viewport={"width": 1500, "height": 1000})
        ctx.add_init_script(VIOLATIONS)
        page = ctx.new_page()
        errors = []
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.on("console", lambda m: errors.append("console: " + m.text) if m.type == "error" else None)
        page.goto(console + "/login?next=/bi/catalogue")
        page.fill("#lu", "rita")
        page.fill("#lp", password)
        page.click("button[type=submit]")
        page.wait_for_url(lambda u: "/login" not in u)
        page.goto(f"{console}/bi/r/{report}")
        page.wait_for_selector("[data-ready=yes]", state="attached", timeout=60000)
        settled(page)
        explore(page, chk)
        browser.close()
    print(f"[board-check] {len(chk.failed)} missing" + (": " + "; ".join(chk.failed) if chk.failed else ""), flush=True)
    return 1 if chk.failed else 0


def explore(page, chk: Check) -> None:
    chk.step("the page's linked frame is on", page.get_attribute("#biCanvas", "data-linked") == "on")
