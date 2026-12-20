# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The canvas's doors follow its files (routes/pages_routes.py, ``canvas_installed``). The canvas pages read Rachana Studio's bundle, its style sheet, js-yaml and an Elements pack from
static/studio, which the module's package does not hold (tools/studio_assets.py places them from a Rachana checkout). Without them the designer offers no way to the canvas and the two
canvas addresses answer a page that says so in words. The real route file is loaded; only the console it plugs into is stubbed."""
import asyncio
import importlib.util
import re
import sys
import types
from pathlib import Path

import pytest

PLUGIN = Path(__file__).resolve().parents[1]
CANVAS_PAGES = ("studio_canvas.html", "studio_start.html")


@pytest.fixture
def routes(monkeypatch, tmp_path):
    """pages_routes.py over an empty static/studio of its own; ``_page`` answers (template, context)."""
    def stub(name, **members):
        m = types.ModuleType(name)
        m.__dict__.update(members)
        monkeypatch.setitem(sys.modules, name, m)
        return m
    stub("core", personal_data=stub("core.personal_data"), modules=stub("core.modules"))
    stub("core.backend", BackendError=type("BackendError", (Exception,), {}))
    stub("core.csrf", json_body=None)
    stub("routes")
    stub("routes.rupaka_routes", QUERY_WAIT_SECONDS=1, _problem=None, _page=lambda request, template, page, **context: (template, context))
    stub("routes.common", ident=None, render=None)
    spec = importlib.util.spec_from_file_location("pages_routes_under_test", PLUGIN / "routes" / "pages_routes.py")
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    monkeypatch.setattr(m, "STUDIO", tmp_path / "studio")
    return m


def place(m, leave_out=None):
    for rel in m.STUDIO_FILES:
        f = m.STUDIO / rel
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text("" if rel == leave_out else "x", encoding="utf-8")


def test_without_the_files_the_designer_offers_no_canvas_and_the_addresses_say_so(routes):
    assert asyncio.run(routes.design(None, "r1"))[1]["canvas"] is False
    for answer, old in ((routes.studio_start(None), None), (routes.studio_canvas(None, "file:report:desk"), "file:report:desk")):
        template, context = asyncio.run(answer)
        assert template == "rupaka/studio_absent.html" and context.get("item") == old


def test_with_the_files_the_button_and_the_two_pages_are_there(routes):
    place(routes)
    assert asyncio.run(routes.design(None, "r1"))[1]["canvas"] is True
    assert asyncio.run(routes.studio_start(None))[0] == "rupaka/studio_start.html"
    template, context = asyncio.run(routes.studio_canvas(None, "r1"))
    assert template == "rupaka/studio_canvas.html" and context["item"] == "r1" and context["STUDIO_ELEMENTS"] == routes.STUDIO_ELEMENTS


def test_one_missing_or_empty_file_is_no_canvas(routes):
    for rel in routes.STUDIO_FILES:
        place(routes, leave_out=rel)
        assert not routes.canvas_installed(), rel


def test_the_list_is_what_the_canvas_pages_load(routes):
    named = set()
    for page in CANVAS_PAGES:
        text = (PLUGIN / "templates" / "rupaka" / page).read_text(encoding="utf-8").replace("{{ STUDIO_ELEMENTS }}", routes.STUDIO_ELEMENTS)
        named |= set(re.findall(r"/static/studio/([^\"?]+)", text))
    assert named == set(routes.STUDIO_FILES)


def test_the_button_is_drawn_only_with_the_canvas_and_the_page_that_says_so_loads_nothing_of_it():
    design = (PLUGIN / "templates/rupaka/design.html").read_text(encoding="utf-8")
    assert design.count("data-open-canvas") == 1 and re.search(r"\{% if canvas %\}\s*<p class=\"bi-note\" data-canvas-link>.*?</p>\s*\{% endif %\}", design, re.S)
    absent = (PLUGIN / "templates/rupaka/studio_absent.html").read_text(encoding="utf-8")
    assert "/static/studio/" not in absent and "/bi/designer" in absent and "/bi/design/" in absent
    assert "rupaka/studio_absent.html" in (PLUGIN / "plugin.yaml").read_text(encoding="utf-8")
