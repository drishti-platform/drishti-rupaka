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
import subprocess
import sys
from pathlib import Path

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
