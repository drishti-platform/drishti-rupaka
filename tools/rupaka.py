# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The standalone Rupaka host, on-Drishti mode: one command to start, stop and check it. No installation: it runs on the Python you start it with (PyYAML is the one
library it reads), holds no copy of any data and reads a Drishti server only through the published API with the token of YOUR Drishti user.

    python tools/rupaka.py check   [--config FILE]      the settings, the token variable (set or not), and whether Drishti answers
    python tools/rupaka.py start   [--config FILE] [--foreground]
    python tools/rupaka.py stop    [--config FILE]       stops the process this tool started (by its pid file; never by name)
    python tools/rupaka.py status  [--config FILE]

The token comes from the environment variable named by drishti.token_env in the config (default RUPAKA_DRISHTI_TOKEN); the config file refuses a token written in it.
Linux:    export RUPAKA_DRISHTI_TOKEN=drk_...; python tools/rupaka.py start
Windows:  $env:RUPAKA_DRISHTI_TOKEN = "drk_..."; python tools\rupaka.py start"""
from __future__ import annotations

import argparse
import os
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "standalone"))
from rupaka_host import config as cfgmod  # noqa: E402
from rupaka_host.client import DrishtiClient  # noqa: E402


def say(msg: str) -> None:
    print(f"[rupaka] {msg}", flush=True)


def load(a) -> cfgmod.Config:
    try:
        return cfgmod.load(Path(a.config) if a.config else None)
    except cfgmod.ConfigError as e:
        sys.exit(f"[rupaka] {e}")


def pid_file(c: cfgmod.Config) -> Path:
    return c.run_dir / "rupaka.pid"


def alive(pid: int) -> bool:
    try:
        os.kill(pid, 0)
    except OSError:
        return False
    except SystemError:
        return False
    if sys.platform.startswith("linux"):       # a reused pid is not ours: the process must be this tool's host
        try:
            return b"rupaka.py" in Path(f"/proc/{pid}/cmdline").read_bytes()
        except OSError:
            return False
    return True


def running(c: cfgmod.Config):
    p = pid_file(c)
    try:
        pid = int(p.read_text().strip())
    except (OSError, ValueError):
        return None
    return pid if alive(pid) else None


def health(c: cfgmod.Config) -> bool:
    try:
        with urllib.request.urlopen(f"http://{'127.0.0.1' if c.host in ('0.0.0.0', '') else c.host}:{c.port}/api/status", timeout=3):
            return True
    except OSError:
        return False


def cmd_check(a) -> int:
    c = load(a)
    say(f"config {c.source}; host {c.host}:{c.port}; dashboards {c.dashboards} ({len(list(c.dashboards.glob('*.sutra.yaml')))} Sutras); data {c.data}")
    s = DrishtiClient(c).status()
    say(("OK " if s["ok"] else "NOT READY ") + s["message"])
    return 0 if s["ok"] else 1


def cmd_start(a) -> int:
    c = load(a)
    if a.serve or a.foreground:
        from rupaka_host import server
        server.serve(c)
        return 0
    if (pid := running(c)):
        say(f"already running (pid {pid}) on http://{c.host}:{c.port}/")
        return 0
    if not c.token():
        say(f"warning: {c.token_env} is not set: the pages open but cannot read Drishti until a personal API token is in that variable")
    c.run_dir.mkdir(parents=True, exist_ok=True)
    c.log_dir.mkdir(parents=True, exist_ok=True)
    log = open(c.log_dir / "rupaka.log", "ab")
    flags = {"creationflags": 0x00000008 | 0x00000200} if sys.platform == "win32" else {"start_new_session": True}
    proc = subprocess.Popen([sys.executable, str(Path(__file__).resolve()), "start", "--serve", "--config", str(c.source)], stdout=log, stderr=log, stdin=subprocess.DEVNULL, **flags)
    pid_file(c).write_text(str(proc.pid))
    for _ in range(50):
        if health(c):
            say(f"started (pid {proc.pid}) on http://{c.host}:{c.port}/ reading {c.url}; log {c.log_dir / 'rupaka.log'}")
            return 0
        if proc.poll() is not None:
            break
        time.sleep(0.2)
    say(f"did not come up; see {c.log_dir / 'rupaka.log'}")
    return 1


def cmd_stop(a) -> int:
    c = load(a)
    pid = running(c)
    if pid is None:
        say("not running")
        pid_file(c).unlink(missing_ok=True)
        return 0
    if sys.platform == "win32":
        subprocess.run(["taskkill", "/PID", str(pid), "/T", "/F"], check=False, capture_output=True)
    else:
        os.kill(pid, 15)
    for _ in range(50):
        if not alive(pid):
            break
        time.sleep(0.1)
    pid_file(c).unlink(missing_ok=True)
    say(f"stopped (pid {pid})")
    return 0


def cmd_status(a) -> int:
    c = load(a)
    pid = running(c)
    say(f"running (pid {pid}) on http://{c.host}:{c.port}/" if pid else "not running")
    return 0 if pid else 1


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(prog="rupaka.py", description="The standalone Rupaka host (on-Drishti mode).")
    sub = ap.add_subparsers(dest="cmd", required=True)
    for name, fn in (("check", cmd_check), ("start", cmd_start), ("stop", cmd_stop), ("status", cmd_status)):
        p = sub.add_parser(name)
        p.add_argument("--config", help="the config file (default standalone/config/rupaka.yaml, or RUPAKA_CONFIG)")
        if name == "start":
            p.add_argument("--foreground", action="store_true", help="run in this window (Ctrl-C stops it)")
            p.add_argument("--serve", action="store_true", help=argparse.SUPPRESS)
        p.set_defaults(fn=fn)
    a = ap.parse_args(argv)
    return a.fn(a)


if __name__ == "__main__":
    sys.exit(main())
