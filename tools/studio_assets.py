# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""Places the canvas's assets (Rachana Studio's one bundle and the Drishti Elements pack it was built against) where the canvas page reads them.

    python3 tools/studio_assets.py --rachana ~/IdeaProjects/drishti-platform/drishti-rachana [--into DIR]

DIR defaults to console-plugin/rupaka/static/studio (git-ignored): the page /bi/studio/<item> loads `/static/studio/drishti-elements/<pin>/...`,
`/static/studio/drishti_rachana-studio.js`, `rachana_studio.css` and `js-yaml.min.js`. At a release the framework console vendors these (its
VENDOR.md, against a TAGGED Elements) and this tool is not used; on a develop checkout the Rachana checkout's `js/vendor/drishti-elements/<pin>` is the source. The pin
is the one in console-plugin/rupaka/routes/pages_routes.py (STUDIO_ELEMENTS). Exit 0 placed, 1 a source file is missing, 2 a stylesheet the canvas pages link is missing
or empty in the placed folder (an unstyled Studio). `--check` runs only that test on DIR (nothing is placed)."""
from __future__ import annotations

import argparse
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PIN = re.search(r'STUDIO_ELEMENTS = "([^"]+)"', (ROOT / "console-plugin/rupaka/routes/pages_routes.py").read_text(encoding="utf-8")).group(1)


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


def place(rachana: Path, into: Path, dist: Path | None = None) -> int:
    studio = rachana / "js/packages/rachana-studio"
    pack = rachana / "js/vendor/drishti-elements" / PIN
    yaml = rachana / "js/vendor/js-yaml/4.1.0"
    files = {studio / "bundle/drishti_rachana-studio.js": into / "drishti_rachana-studio.js", studio / "src/rachana_studio.css": into / "rachana_studio.css",
             yaml / "js-yaml.min.js": into / "js-yaml.min.js", yaml / "LICENSE": into / "js-yaml.LICENSE"}
    missing = [str(s) for s in [*files, pack] if not s.exists()]
    if missing:
        print("studio_assets: missing " + ", ".join(missing), file=sys.stderr)
        return 1
    if into.exists():
        shutil.rmtree(into)
    (into / "drishti-elements").mkdir(parents=True)
    shutil.copytree(pack, into / "drishti-elements" / PIN)
    for src, dst in files.items():
        shutil.copyfile(src, dst)
    if dist is not None:  # the console's CSP loads stylesheets as files: the pack has none, the dist build has them
        target = into / "drishti-elements" / PIN
        shutil.copytree(dist / "css", target / "css", dirs_exist_ok=True)
        shutil.copytree(dist / "elements/drishti-views-core", target / "elements/drishti-views-core", dirs_exist_ok=True, ignore=shutil.ignore_patterns("*.js", "*.ts"))
    gone = css_missing(into)
    if gone:
        print("studio_assets: the pack did not give the stylesheet(s) the canvas links: " + ", ".join(gone), file=sys.stderr)
        return 2
    print(f"studio_assets: placed the bundle, css, js-yaml and Elements {PIN} in {into}")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--rachana", help="a drishti-rachana checkout (the one the pin names)")
    ap.add_argument("--check", action="store_true", help="only check that the stylesheets the canvas pages link are in DIR (exit 2 when not)")
    ap.add_argument("--into", default=str(ROOT / "console-plugin/rupaka/static/studio"))
    ap.add_argument("--elements-dist", help="an Elements `cli.py dist` folder (drishti-elements-X.Y.Z): its css files are added to the pack")
    a = ap.parse_args()
    if a.check:
        gone = css_missing(Path(a.into).expanduser())
        print("studio_assets: missing stylesheets: " + ", ".join(gone) if gone else "studio_assets: every stylesheet the canvas links is placed", file=sys.stderr if gone else sys.stdout)
        return 2 if gone else 0
    if not a.rachana:
        ap.error("--rachana is required unless --check")
    return place(Path(a.rachana).expanduser(), Path(a.into).expanduser(), Path(a.elements_dist).expanduser() if a.elements_dist else None)


if __name__ == "__main__":
    sys.exit(main())
