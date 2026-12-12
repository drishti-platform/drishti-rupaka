# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The dashboards this host serves: the Sutras (`*.sutra.yaml`) of one folder. The host reads a Sutra only for its layout (pages, panels, titles, places); the data of every
panel is asked of Drishti with the Sutra's text, so what a panel shows is the server's answer, never a figure worked out here."""
from __future__ import annotations

import re
from pathlib import Path
from typing import Optional

import yaml

NAME = re.compile(r"^[a-z0-9][a-z0-9._-]{0,80}$")
SUFFIX = ".sutra.yaml"


def names(folder: Path) -> list:
    return sorted(p.name[: -len(SUFFIX)] for p in folder.glob("*" + SUFFIX) if NAME.match(p.name[: -len(SUFFIX)]))


def text(folder: Path, name: str) -> Optional[str]:
    """The Sutra's text, or None for a name that is not in the folder (a name is a plain file stem: never a path)."""
    if not NAME.match(name or "") or (folder / (name + SUFFIX)).parent != folder:
        return None
    p = folder / (name + SUFFIX)
    return p.read_text(encoding="utf-8") if p.is_file() else None


def _panel(p: dict) -> dict:
    return {k: p.get(k) for k in ("id", "kind", "type", "title", "text", "at", "horizontal", "alt") if p.get(k) is not None} | {
        "wells": {w: v for w, v in (p.get("wells") or {}).items()} if isinstance(p.get("wells"), dict) else {}}


def _flat(panels: list) -> list:
    out = []
    for p in panels or []:
        if isinstance(p, dict):
            out.append(_panel(p))
            out.extend(_flat(p.get("panels")))
    return out


def layout(sutra_text: str) -> dict:
    """`{sutra, title, model, controls, pages: [{id, title, panels: [...]}]}` from the Sutra's text."""
    doc = yaml.safe_load(sutra_text) or {}
    pages = doc.get("pages") if isinstance(doc.get("pages"), list) else [{"id": "main", "title": "", "panels": doc.get("panels")}]
    title = (doc.get("page") or {}).get("title") if isinstance(doc.get("page"), dict) else None
    return {
        "sutra": str(doc.get("sutra") or ""),
        "title": str(title or doc.get("title") or doc.get("sutra") or ""),
        "model": str(doc.get("model") or ""),
        "controls": [{"id": c.get("id"), "label": c.get("label") or c.get("id"), "field": c.get("field")} for c in doc.get("controls") or [] if isinstance(c, dict)],
        "pages": [{"id": str(pg.get("id") or i), "title": str(pg.get("title") or ""), "panels": _flat(pg.get("panels"))} for i, pg in enumerate(pages) if isinstance(pg, dict)],
    }


def summary(folder: Path) -> list:
    out = []
    for n in names(folder):
        try:
            lay = layout(text(folder, n) or "")
            out.append({"name": n, "title": lay["title"], "model": lay["model"], "panels": sum(len(pg["panels"]) for pg in lay["pages"])})
        except yaml.YAMLError:
            out.append({"name": n, "title": n, "model": "", "panels": 0, "error": "the file is not YAML"})
    return out
