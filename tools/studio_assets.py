# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""Places the canvas's assets (Rachana Studio's one bundle, js-yaml with its licence, and the Drishti Elements pack the bundle was built against) where the canvas page reads them.

    python3 tools/studio_assets.py [--rachana ~/IdeaProjects/drishti-platform/drishti-rachana] [--into DIR]

DIR defaults to console-plugin/rupaka/static/studio (git-ignored): the page /bi/studio/<item> loads `/static/studio/drishti-elements/<pin>/...`,
`/static/studio/drishti_rachana-studio.js`, `rachana_studio.css` and `js-yaml.min.js`. `tools/app.py pack` runs it, so the console part that `install` copies always holds the canvas.
Everything comes from ONE drishti-rachana checkout, with no network: --rachana, else DRISHTI_RACHANA_HOME, else the folder drishti-rachana beside this repository (the source zip
and the platform's clones have it there). Two versions are pinned: Elements in console-plugin/rupaka/routes/pages_routes.py (STUDIO_ELEMENTS), Rachana by the rachana-brief jar
modules/rupaka/module.yaml names; a checkout of another version places nothing. Exit 0 placed, 1 a source file is missing or empty or of another version, 2 a stylesheet the canvas
pages link is missing or empty (an unstyled Studio); on 1 and 2 DIR is left as it was. `--check` runs only the stylesheet test on DIR (nothing is placed)."""
from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PIN = re.search(r'STUDIO_ELEMENTS = "([^"]+)"', (ROOT / "console-plugin/rupaka/routes/pages_routes.py").read_text(encoding="utf-8")).group(1)
RACHANA = re.search(r"rachana-brief-(\d[\w.]*)\.jar", (ROOT / "modules/rupaka/module.yaml").read_text(encoding="utf-8")).group(1)


TEMPLATES = ("studio_canvas.html", "studio_start.html")


def css_needed(into: Path) -> list[Path]:
    """The stylesheets the canvas pages link under /static/studio/ (read from their templates, `{{ STUDIO_ELEMENTS }}` replaced by the pin), as files of `into`."""
    need: list[Path] = []
    for name in TEMPLATES:
        text = (ROOT / "console-plugin/rupaka/templates/rupaka" / name).read_text(encoding="utf-8")
        for href in re.findall(r'<link[^>]+rel="stylesheet"[^>]+href="\{\{ BASE \}\}/static/studio/([^"?]+)', text):
            p = into / href.replace("{{ STUDIO_ELEMENTS }}", PIN)
            if p not in need:
                need.append(p)
    return need


def css_missing(into: Path) -> list[str]:
    """The stylesheets of `css_needed` that are absent or empty in `into`: Studio would be unstyled."""
    return [str(p) for p in css_needed(into) if not p.is_file() or p.stat().st_size == 0]


def needed() -> list[str]:
    """The files the canvas's pages load, as the pages' own list (STUDIO_FILES of pages_routes.py) names them, below static/studio."""
    text = (ROOT / "console-plugin/rupaka/routes/pages_routes.py").read_text(encoding="utf-8")
    block = re.search(r"^STUDIO_FILES = \((.*?)\)\s*$", text, re.S | re.M).group(1)
    return [name.replace("{STUDIO_ELEMENTS}", PIN) for name in re.findall(r'f?"([^"]+)"', block)]


def checkout(named: str | None) -> Path:
    """The drishti-rachana checkout: the one named, else DRISHTI_RACHANA_HOME, else the one beside this repository."""
    return Path(named or os.environ.get("DRISHTI_RACHANA_HOME") or ROOT.parent / "drishti-rachana").expanduser()


def said(file: Path, key: str) -> str:
    """The version a source's own JSON file states ("none" where it states none)."""
    try:
        return str(json.loads(file.read_text(encoding="utf-8"))[key])
    except (OSError, ValueError, KeyError, TypeError):
        return "none"


def place(rachana: Path, into: Path, dist: Path | None = None) -> int:
    studio = rachana / "js/packages/rachana-studio"
    pack = rachana / "js/vendor/drishti-elements" / PIN
    yaml = rachana / "js/vendor/js-yaml/4.1.0"
    files = {studio / "bundle/drishti_rachana-studio.js": "drishti_rachana-studio.js", studio / "src/rachana_studio.css": "rachana_studio.css",
             yaml / "js-yaml.min.js": "js-yaml.min.js", yaml / "LICENSE": "js-yaml.LICENSE"}
    missing = [str(s) for s in [*files, pack] if not s.exists()]
    if missing:
        print("studio_assets: missing " + ", ".join(missing), file=sys.stderr)
        return 1
    part = into.with_name(into.name + ".part")                              # placed whole or not at all: the checks run on a folder beside, which then takes the place
    shutil.rmtree(part, ignore_errors=True)
    try:
        (part / "drishti-elements").mkdir(parents=True)
        shutil.copytree(pack, part / "drishti-elements" / PIN)
        for src, name in files.items():
            shutil.copyfile(src, part / name)
        if dist is not None:  # the console's CSP loads stylesheets as files: a pack without them takes them from the dist build
            target = part / "drishti-elements" / PIN
            shutil.copytree(dist / "css", target / "css", dirs_exist_ok=True)
            shutil.copytree(dist / "elements/drishti-views-core", target / "elements/drishti-views-core", dirs_exist_ok=True, ignore=shutil.ignore_patterns("*.js", "*.ts"))
        gone = css_missing(part)
        if gone:
            print("studio_assets: the pack did not give the stylesheet(s) the canvas links: " + ", ".join(gone), file=sys.stderr)
            return 2
        wrong = [f"{what} {have} in {rachana}, pinned {want}" for what, have, want in
                 (("Rachana Studio", said(studio / "package.json", "version"), RACHANA), ("Drishti Elements", said(pack / "drishti-elements-pack.json", "elements"), PIN)) if have != want]
        wrong += [f"{name} is missing or empty" for name in [*needed(), "js-yaml.LICENSE"] if not (part / name).is_file() or not (part / name).stat().st_size]
        if wrong:
            print("studio_assets: " + "; ".join(wrong), file=sys.stderr)
            return 1
        if into.exists():
            shutil.rmtree(into)
        part.replace(into)
    finally:
        shutil.rmtree(part, ignore_errors=True)
    print(f"studio_assets: placed Rachana Studio {RACHANA}, js-yaml and Elements {PIN} in {into}")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--rachana", help="a drishti-rachana checkout of the pinned version (else DRISHTI_RACHANA_HOME, else drishti-rachana beside this repository)")
    ap.add_argument("--check", action="store_true", help="only check that the stylesheets the canvas pages link are in DIR (exit 2 when not)")
    ap.add_argument("--into", default=str(ROOT / "console-plugin/rupaka/static/studio"))
    ap.add_argument("--elements-dist", help="an Elements `cli.py dist` folder (drishti-elements-X.Y.Z): its css files are added to the pack")
    a = ap.parse_args()
    if a.check:
        gone = css_missing(Path(a.into).expanduser())
        print("studio_assets: missing stylesheets: " + ", ".join(gone) if gone else "studio_assets: every stylesheet the canvas links is placed", file=sys.stderr if gone else sys.stdout)
        return 2 if gone else 0
    return place(checkout(a.rachana), Path(a.into).expanduser(), Path(a.elements_dist).expanduser() if a.elements_dist else None)


if __name__ == "__main__":
    sys.exit(main())
