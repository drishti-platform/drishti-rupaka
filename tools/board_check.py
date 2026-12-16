# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The real-board check: one real Rūpaka report (tools/boardcheck/board-check.report.yaml) on a real server and console, driven by a headless Chromium: a cross-filter
(a click on a bar), a brush (a drag over a chart), an as-of day and the live ticks, each seen through what the page drew (the linked frame's marks, badges and chips).

    python tools/board_check.py [--keep] [--shots <folder>]          (DRISHTI_FRAMEWORK: a framework built with `build jar` and `build sdk --framework`; the module packed with tools/app.py pack)

The stack is scratch: the rupaka .dmod installed into a folder under --work (default ~/drishti-bench-scratch/boardcheck), the framework's server jar on port 18997 and its console
on 17997 (DRISHTI_BOARD_SERVER_PORT, DRISHTI_BOARD_CONSOLE_PORT; the owner's ports are refused). Only processes this script started are stopped, by their own PID.
Needs the framework's Python with Playwright and Chromium (a missing one is said, nothing is installed)."""
from __future__ import annotations

import argparse
import json
import os
import shutil
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import framework  # noqa: E402

SERVER_PORT = int(os.environ.get("DRISHTI_BOARD_SERVER_PORT", 18997))
CONSOLE_PORT = int(os.environ.get("DRISHTI_BOARD_CONSOLE_PORT", 17997))
OWNERS = {18480, 18791, 18792, 17480}
PASSWORD = "long-enough-pass-1"
SECRET = "board-check-scratch-secret-0123456789abcdef"
REPORT = "file:report:board-check"
FIXTURES = ["live_bonds_bond.table.yaml"]


def say(msg: str) -> None:
    print(f"[board-check] {msg}", flush=True)


def die(msg: str):
    sys.exit(f"[board-check] {msg}")


class Stack:
    """A scratch server and console with the module installed; closed by the PIDs it started."""

    def __init__(self, work: Path):
        self.fw = framework.root()
        self.work, self.procs = work, {}
        if SERVER_PORT in OWNERS or CONSOLE_PORT in OWNERS:
            die("the owner's ports are never used")
        framework.reach()
        sys.path.insert(0, str(self.fw / "drishti-console" / "tests"))

    def start(self) -> "Stack":
        try:
            return self._start()
        except BaseException:
            self.close()
            raise

    def _start(self) -> "Stack":
        import rupaka_stack
        import testenv
        from java_launch import java_cmd, server_jars
        for p in (SERVER_PORT, CONSOLE_PORT):
            if rupaka_stack.listening(p):
                die(f"port {p} is in use: stop whatever listens there")
        app, server = self.work / "app", self.work / "server"
        shutil.rmtree(self.work, ignore_errors=True)
        server.mkdir(parents=True)
        tables, reports = server / "config" / "tables" / "bi", server / "config" / "rupaka" / "reports"
        tables.mkdir(parents=True)
        reports.mkdir(parents=True)
        env = {**os.environ, "DRISHTI_FRAMEWORK": str(self.fw)}
        for step in (["--app-home", str(app), "--envs", str(self.work / "envs"), "install"],):          # the module is packed already (tools/app.py pack)
            if subprocess.run([sys.executable, str(ROOT / "tools" / "app.py"), *step], cwd=ROOT, env=env).returncode:
                die(f"tools/app.py {' '.join(step)} failed")
        for jar in filter(None, os.environ.get("BOARD_CHECK_EXTRA_JARS", "").split(":")):          # jars the hosting framework does not carry yet, put into the module's java/ folder of the scratch copy
            import zipfile
            with zipfile.ZipFile(app / "modules" / "rupaka-0.11.0.dmod", "a") as z:
                z.write(jar, "java/" + Path(jar).name)
        for name in FIXTURES:
            shutil.copy(self.fw / "tools" / "lanefixture" / name, tables)
        # the check's own model: the live bonds' model with a field parameter, `by` (the field the parameter chart draws)
        text = (self.fw / "tools" / "lanefixture" / "live-bonds.model.yaml").read_text(encoding="utf-8").replace("model: live-bonds\n", "model: board-check\n", 1)
        (tables / "board-check.model.yaml").write_text(text.rstrip("\n") + "\nparameters: { by: { kind: field, fields: [bond.RATING, bond.CURVE], default: bond.RATING, title: Break down by } }\n", encoding="utf-8")
        shutil.copy(ROOT / "tools" / "boardcheck" / "board-check.report.yaml", reports)
        for name in ("lib", "modules"):                   # the install folder is the scratch server: the kernel jars and the stock modules beside its config, as the framework's own live stacks lay it out
            (server / name).symlink_to(self.fw / name, target_is_directory=True)
        jars = server_jars()
        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64") + "/bin/java"
        senv = testenv.clean_env(DRISHTI_PACKS="core,market_data", DRISHTI_SECURITY_ENABLED="true", DRISHTI_TOKEN_SECRET=SECRET,
                                 DRISHTI_ITEMS_DIR=str(server / "config" / "rupaka"), DRISHTI_DATA_DIR=str(server / "data"), DRISHTI_HOME=str(server))
        args = ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}", "--drishti.security.registered-users-only=false", "--drishti.sources.plugins.demo.settings.tick-ms=200",
                f"--drishti.analytics.query.store-dir={self.work / 'store'}", "--drishti.rupaka.report.painter=sutra",   # the board check proves the Sutra painter (the page default is old)
                f"--drishti.distribution={app / 'distribution' / 'drishti.rupaka.yaml'}",
                f"--drishti.modules.home={self.fw / 'modules'},{app / 'modules'}"]
        self.procs["server"] = subprocess.Popen(java_cmd(java, args, tmp=self.work / "jvm-tmp", cwd=server, env=senv), cwd=server, env=senv, stdout=open(self.work / "server.log", "ab"), stderr=subprocess.STDOUT)
        say(f"server pid {self.procs['server'].pid} on :{SERVER_PORT}")
        rupaka_stack.wait_ready(f"http://127.0.0.1:{SERVER_PORT}", proc=self.procs["server"])
        self.seed()
        cenv = testenv.clean_env(DRISHTI_AUTH_ENABLED="true", DRISHTI_SESSION_SECRET="s" * 40, DRISHTI_TOKEN_SECRET=SECRET, DRISHTI_SECURE_COOKIE="false",
                                 DRISHTI_SESSION_RECHECK_SECONDS="1", DRISHTI_CONSOLE__PLUGINS__DIRS=str(app / "console-plugins"))
        self.procs["console"] = subprocess.Popen([sys.executable, str(self.fw / "drishti-console" / "run_drishti_web.py"), f"--server.port={CONSOLE_PORT}",
                                                  f"--backend.url=http://127.0.0.1:{SERVER_PORT}"], env=cenv, stdout=open(self.work / "console.log", "ab"), stderr=subprocess.STDOUT)
        say(f"console pid {self.procs['console'].pid} on :{CONSOLE_PORT}")
        rupaka_stack.wait(f"http://127.0.0.1:{CONSOLE_PORT}/healthz", proc=self.procs["console"])
        return self

    def seed(self) -> None:
        """The people (rita: BI and raw rows) through the server's admin API, as the lane stacks do (tests/rupaka_live_stack.py)."""
        import urllib.error
        import urllib.request
        sys.path.insert(0, str(self.fw / "drishti-console"))
        from core.auth import mint_token

        def admin(method, path, body):
            req = urllib.request.Request(f"http://127.0.0.1:{SERVER_PORT}/api/v1{path}", json.dumps(body).encode(),
                                         {"Authorization": "Bearer " + mint_token("drishti-dev-admin", ["admin"], SECRET, 300), "Content-Type": "application/json"}, method=method)
            try:
                with urllib.request.urlopen(req, timeout=60) as r:
                    return r.status
            except urllib.error.HTTPError as e:
                return e.code
        assert admin("PUT", "/admin/role-definitions/board-risk", {"kinds": ["*"], "raw": True, "bi": ["bi"]}) == 200
        assert admin("POST", "/admin/users", {"username": "rita", "displayName": "Rita", "email": "rita@desk.test", "roles": ["board-risk"], "packs": ["core", "market_data"],
                                               "password": PASSWORD, "mustChangePassword": False}) in (200, 201, 409)

    def close(self) -> None:
        for p in self.procs.values():
            p.terminate()
        for p in self.procs.values():
            try:
                p.wait(20)
            except subprocess.TimeoutExpired:
                p.kill()
        self.procs.clear()


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--work", default=str(Path.home() / "drishti-bench-scratch" / "boardcheck"))
    ap.add_argument("--keep", action="store_true", help="leave the stack running after the check (stop it with Ctrl-C)")
    ap.add_argument("--shots", help="a folder for a screenshot after each step")
    a = ap.parse_args(argv)
    stack = Stack(Path(a.work)).start()
    try:
        import board_check_steps
        return board_check_steps.run(stack, f"http://127.0.0.1:{CONSOLE_PORT}", REPORT, PASSWORD, Path(a.shots) if a.shots else None, a.keep)
    finally:
        if not a.keep:
            stack.close()


if __name__ == "__main__":
    sys.exit(main())
