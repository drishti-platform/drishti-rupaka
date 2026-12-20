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
"""``tools/app.py`` of this repository: the Maven arguments of its build."""
import importlib.util
import sys
from pathlib import Path
from types import SimpleNamespace

TOOLS = Path(__file__).resolve().parents[3] / "tools"


def test_an_offline_build_may_still_read_the_sdk_folder(tmp_path, monkeypatch):
    """The SDK's Maven repository is a folder of this machine: ``-o`` alone refuses it when the named Maven folder has not seen it yet."""
    monkeypatch.syspath_prepend(str(TOOLS))
    spec = importlib.util.spec_from_file_location("rupaka_app_tool", TOOLS / "app.py")
    app = importlib.util.module_from_spec(spec)
    monkeypatch.setitem(sys.modules, spec.name, app)
    spec.loader.exec_module(app)
    a = SimpleNamespace(maven_repo=str(tmp_path / "m2"), tail=None, offline=True)
    assert app.maven_args(a, tmp_path)[-2:] == ["-o", "-Daether.offline.protocols=file"]
    a.offline = False
    assert not [x for x in app.maven_args(a, tmp_path) if x == "-o" or x.startswith("-Daether")]
