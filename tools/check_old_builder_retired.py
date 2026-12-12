# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL.
"""Pre-drill check of the i10b drill: the old query builder is retired from every way a report is served but the statement runner.

    python3 tools/check_old_builder_retired.py

Passes only when the enum OldBuilder (the reasons a report is still served by the old builder) is empty, the enum OldPainter (the visual types the report page still draws
with its old painter, `paintedBy: old:<TYPE>`) holds nothing the frozen list (old-painter-frozen.txt) does not have (it is deleted in i11a), and the statement band (BiReportService.queryStatementBand, the one place that asks the old builder by choice) has
exactly one caller. Exit 0 pass, 1 fail."""
from __future__ import annotations

import os
import re
import subprocess
import sys
from pathlib import Path

MAIN = Path(__file__).resolve().parent.parent / "modules/rupaka/java/rupaka-service/src/main/java/com/ash/drishtiplatform/rupaka"


def reasons() -> list[str]:
    text = (MAIN / "report/OldBuilder.java").read_text(encoding="utf-8")
    body = text[text.index("public enum OldBuilder {"):]
    body = body[:body.index(";\n")]
    body = re.sub(r"/\*.*?\*/", "", body, flags=re.S)
    return re.findall(r"^\s{4}([A-Z][A-Z_]+)\s*,?\s*$", body, flags=re.M)


def painters() -> list[str]:
    text = (MAIN / "report/OldPainter.java").read_text(encoding="utf-8")
    body = text[text.index("public enum OldPainter {"):]
    body = body[:body.index(";\n")]
    body = re.sub(r"/\*.*?\*/", "", body, flags=re.S)
    return re.findall(r"\b([A-Z][A-Z_]+)\(\"", body)


def uncarried() -> list[str]:
    """What PanelWords.UNCARRIED still lists: the format keys a panel cannot carry yet (a visual that uses one is old-painted)."""
    text = (MAIN / "report/PanelWords.java").read_text(encoding="utf-8")
    body = text[text.index("UNCARRIED = Map."):]
    body = body[:body.index(");\n")]
    body = re.sub(r"/\*.*?\*/", "", body, flags=re.S)
    body = re.sub(r"//[^\n]*", "", body)
    return re.findall(r'"([^"]+)"', body)


def statement_callers() -> list[str]:
    out = []
    for f in sorted(MAIN.rglob("*.java")):
        if f.name == "BiReportService.java":
            continue
        out += [f"{f.relative_to(MAIN)}:{n}" for n, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1) if ".queryStatementBand(" in line]
    return out


def second_builder() -> int:
    """Elements' check of the second chart builder (--pre-drill); Elements is DRISHTI_ELEMENTS_HOME or the sibling folder drishti-elements."""
    home = Path(os.environ.get("DRISHTI_ELEMENTS_HOME") or Path(__file__).resolve().parents[2] / "drishti-elements")
    script = home / "tools" / "check_second_builder_retired.py"
    if not script.is_file():
        print(f"FAIL: {script} not found (set DRISHTI_ELEMENTS_HOME to the Elements checkout)")
        return 1
    return subprocess.run([sys.executable, str(script), "--pre-drill"], check=False).returncode


def main() -> int:
    left, callers, old, gaps = reasons(), statement_callers(), painters(), uncarried()
    ok = second_builder() == 0
    frozen = [l.strip() for l in (Path(__file__).resolve().parent.parent / "modules/rupaka/java/rupaka-service/src/test/resources/old-painter-frozen.txt").read_text(encoding="utf-8").splitlines()
              if l.strip() and not l.startswith("#") and ":" not in l]
    grown = [t for t in old if t not in frozen]
    if grown:                                    # the old painter is FROZEN (OldPainter.FROZEN, old-painter-frozen.txt): it may only shrink; the emptied list is i11a's
        ok = False
        print(f"FAIL: {len(grown)} type(s) on the old painter that the frozen list does not have: {', '.join(grown)}")
    if left:
        ok = False
        print(f"FAIL: {len(left)} reason(s) still served by the old builder: {', '.join(left)}")
    if len(callers) != 1:
        ok = False
        print(f"FAIL: the statement band has {len(callers)} caller(s), expected exactly 1: {callers}")
    if ok:
        print(f"OK: no reason left, the old painter holds {len(old)} frozen type(s) (shrink-only; deleted in i11a), the statement band has one caller")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
