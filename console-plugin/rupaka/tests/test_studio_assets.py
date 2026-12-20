# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Unauthorised copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository for the full terms.
"""tools/studio_assets.py: the stylesheets the canvas pages link (read from the templates) are a check of their own, so Studio is never left unstyled by a placement that missed them."""
import json
import subprocess
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[3]
TOOL = ROOT / "tools" / "studio_assets.py"
sys.path.insert(0, str(ROOT / "tools"))
import studio_assets  # noqa: E402


def test_the_stylesheets_the_pages_link_are_known():
    names = [p.name for p in studio_assets.css_needed(Path("x"))]
    assert "drishti-elements.css" in names and "rachana_studio.css" in names


def test_an_empty_folder_fails_the_check_and_a_placed_one_passes(tmp_path):
    bare = subprocess.run([sys.executable, str(TOOL), "--check", "--into", str(tmp_path)], capture_output=True, text=True)
    assert bare.returncode == 2 and "drishti-elements.css" in bare.stderr
    for p in studio_assets.css_needed(tmp_path):
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text("a{}", encoding="utf-8")
    ok = subprocess.run([sys.executable, str(TOOL), "--check", "--into", str(tmp_path)], capture_output=True, text=True)
    assert ok.returncode == 0, ok.stderr
    studio_assets.css_needed(tmp_path)[0].write_text("", encoding="utf-8")        # an empty sheet is as good as none
    assert studio_assets.css_missing(tmp_path)


def test_placing_from_a_pack_without_the_elements_stylesheet_exits_2(tmp_path):
    rachana = tmp_path / "rachana"
    studio = rachana / "js/packages/rachana-studio"
    (studio / "bundle").mkdir(parents=True); (studio / "src").mkdir(parents=True)
    (studio / "bundle/drishti_rachana-studio.js").write_text("x"); (studio / "src/rachana_studio.css").write_text("a{}")
    (rachana / "js/vendor/js-yaml/4.1.0").mkdir(parents=True)
    (rachana / "js/vendor/js-yaml/4.1.0/js-yaml.min.js").write_text("x"); (rachana / "js/vendor/js-yaml/4.1.0/LICENSE").write_text("x")
    (rachana / "js/vendor/drishti-elements" / studio_assets.PIN).mkdir(parents=True)          # a pack with no drishti-elements.css
    r = subprocess.run([sys.executable, str(TOOL), "--rachana", str(rachana), "--into", str(tmp_path / "out")], capture_output=True, text=True)
    assert r.returncode == 2 and "drishti-elements.css" in r.stderr


def sources(tmp_path, rachana=None, elements=None):
    """A drishti-rachana checkout with what the canvas loads, at the pinned versions unless others are named."""
    top = tmp_path / "drishti-rachana"
    studio, yaml, pack = top / "js/packages/rachana-studio", top / "js/vendor/js-yaml/4.1.0", top / "js/vendor/drishti-elements" / studio_assets.PIN
    for f, text in ((studio / "package.json", json.dumps({"version": rachana or studio_assets.RACHANA})), (studio / "bundle/drishti_rachana-studio.js", "x"), (studio / "src/rachana_studio.css", "a{}"),
                    (yaml / "js-yaml.min.js", "x"), (yaml / "LICENSE", "MIT"), (pack / "drishti-elements-pack.json", json.dumps({"elements": elements or studio_assets.PIN})),
                    (pack / "drishti-elements.css", "a{}"), (pack / "drishti-elements.js", "x")):
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding="utf-8")
    return top


def test_the_pinned_sources_are_placed_with_the_licence(tmp_path):
    into = tmp_path / "out"
    assert studio_assets.place(sources(tmp_path), into) == 0
    assert all((into / rel).stat().st_size for rel in studio_assets.needed()) and (into / "js-yaml.LICENSE").read_text() == "MIT"


@pytest.mark.parametrize("file", ["js/packages/rachana-studio/bundle/drishti_rachana-studio.js", "js/packages/rachana-studio/src/rachana_studio.css", "js/vendor/js-yaml/4.1.0/js-yaml.min.js",
                                  "js/vendor/js-yaml/4.1.0/LICENSE", "js/vendor/drishti-elements/{pin}/drishti-elements.css", "js/vendor/drishti-elements/{pin}/drishti-elements.js"])
@pytest.mark.parametrize("how", ["missing", "empty"])
def test_a_missing_or_empty_source_places_nothing_and_is_named(tmp_path, capsys, file, how):
    top = sources(tmp_path)
    f = top / file.format(pin=studio_assets.PIN)
    f.unlink() if how == "missing" else f.write_text("")
    assert studio_assets.place(top, tmp_path / "out") in (1, 2) and f.name in capsys.readouterr().err
    assert not (tmp_path / "out").exists()


@pytest.mark.parametrize("other", [{"rachana": "1.9.0"}, {"elements": "4.1.0"}])
def test_another_version_of_rachana_or_elements_places_nothing(tmp_path, capsys, other):
    assert studio_assets.place(sources(tmp_path, **other), tmp_path / "out") == 1
    said = capsys.readouterr().err
    assert next(iter(other.values())) in said and (studio_assets.RACHANA if "rachana" in other else studio_assets.PIN) in said
    assert not (tmp_path / "out").exists()


def test_the_checkout_is_the_named_one_else_the_one_beside_this_repository(tmp_path, monkeypatch):
    monkeypatch.delenv("DRISHTI_RACHANA_HOME", raising=False)
    assert studio_assets.checkout(None) == ROOT.parent / "drishti-rachana"
    monkeypatch.setenv("DRISHTI_RACHANA_HOME", str(tmp_path))
    assert studio_assets.checkout(None) == tmp_path and studio_assets.checkout(str(tmp_path / "x")) == tmp_path / "x"


def test_pack_places_the_canvas_before_it_makes_the_package_and_stops_without_it(tmp_path, monkeypatch):
    import app
    made = []
    monkeypatch.setattr(app, "fw_home", lambda a: tmp_path)
    monkeypatch.setattr(app, "exec_jar", lambda home: made.append("jar") or tmp_path / "x.jar")
    monkeypatch.setattr(app, "module_cli", lambda *a: made.append("module") or 1)
    monkeypatch.setattr(app, "DMODS", tmp_path / "dmod")
    with pytest.raises(SystemExit) as stop:
        app.pack(app.parser().parse_args(["pack", "--rachana", str(tmp_path / "nowhere")]))
    assert "drishti-rachana" in str(stop.value) and "module" not in made and not (tmp_path / "dmod").exists()


def test_the_canvas_pages_link_the_packs_one_stylesheet_by_its_bare_name():
    """Elements knows the pack's stylesheet by an address ending in /drishti-elements.css; with a query behind it, it asks for every library's own file, which no pack holds, and the preview is unstyled."""
    for name in studio_assets.TEMPLATES:
        text = (studio_assets.ROOT / "console-plugin/rupaka/templates/rupaka" / name).read_text(encoding="utf-8")
        assert 'drishti-elements/{{ STUDIO_ELEMENTS }}/drishti-elements.css">' in text, name
