# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL.
"""Drishti Rupaka: build, pack, install and test the rupaka module against ONE exact revision of the Drishti framework.

    python3 tools/app.py check                          the pin: the revision of .mvn/maven.config, the framework's SDK and exec jar of that revision
    python3 tools/app.py build  [--tests]               mvn install of the module (its jar goes into the Maven repository you name, where Banking's build reads it) against the framework's SDK repository (<framework>/sdk)
    python3 tools/app.py pack                           rupaka-<version>.dmod in target/dmod, packed against THE EXEC JAR it will run on, then verified with its conformance checks
    python3 tools/app.py install                        into the application's folder (--app-home): the .dmod in <app-home>/modules, the distribution, the console part
    python3 tools/app.py install-console                only the console part (console-plugin/rupaka, package name plugins.rupaka) into the console's plugin folder
    python3 tools/app.py it [-- mvn args]               the module's server tests (tests/it) on the hosted module: the framework's server jar and stock packages plus rupaka-<version>.dmod from pack
    python3 tools/app.py test                           tests/ of the console part (needs the framework checkout: DRISHTI_FRAMEWORK)

Rupaka is a module the framework does not depend on: it requires no other module, and it is built on the framework revision of .mvn/maven.config and refuses any
other. A .dmod is stamped with the build of the exec jar it was packed against (rupaka declares kernel-internals: java/kernel-internals.txt, the list
RupakaReachTest keeps true); a different jar refuses it, so pack runs against the jar the module will run on and never another.
The framework is a folder (a checkout built with `python tools/drishti.py build jar` and `build sdk --framework`, or an install): --framework, else
DRISHTI_FRAMEWORK, else DRISHTI_HOME. Maven's local repository: --maven-repo or DRISHTI_LOCAL_MAVEN_REPO (never Maven's default repository by this tool)."""
from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import framework  # noqa: E402
import studio_assets  # noqa: E402

MODULES = {  # module id -> (folder, the jars its .dmod carries, built by `build`)
    "rupaka": ("modules/rupaka", ["modules/rupaka/java/rupaka-service/target/drishti-rupaka-{v}.jar",
                                  "modules/rupaka/java/rupaka-service/target/module-lib/*.jar"]),   # + java.lib of module.yaml
}
DMODS = ROOT / "target" / "dmod"
JARS = ROOT / "target" / "module-jars"      # the module jar by the plain name module.yaml gives it (java.jars: drishti-rupaka.jar), not the versioned one Maven writes
STAGE = ROOT / "target" / "dmod-verify"
PLUGIN_ID = "rupaka"
PLUGIN_SRC = ROOT / "console-plugin" / PLUGIN_ID


def say(msg: str) -> None:
    print(f"[app] {msg}", flush=True)


def die(msg: str):
    sys.exit(f"[app] {msg}")


def revision() -> str:
    m = re.search(r"-Drevision=(\S+)", (ROOT / ".mvn" / "maven.config").read_text(encoding="utf-8"))
    return m.group(1) if m else die(".mvn/maven.config names no -Drevision")


def fw_home(a) -> Path:
    if getattr(a, "framework", None):
        os.environ["DRISHTI_FRAMEWORK"] = str(Path(a.framework).expanduser())
    return framework.root()


def exec_jar(home: Path) -> Path:
    jar = home / "lib" / f"drishti-server-{revision()}-exec.jar"
    if not jar.is_file():
        die(f"no {jar.name} in {home / 'lib'}: build the framework jar of revision {revision()} (python tools/drishti.py build jar) or name another --framework")
    return jar


def java() -> str:
    return os.environ.get("DRISHTI_JAVA") or shutil.which("java") or die("no java on the PATH (or DRISHTI_JAVA)")


def module_cli(home: Path, *args: str) -> int:
    """`java -jar <exec jar> module ...`: the one packer and verifier."""
    cmd = [java(), "-jar", str(exec_jar(home)), "module", *args]
    say(" ".join(cmd[3:]))
    return subprocess.run(cmd, cwd=ROOT, env={**os.environ, "DRISHTI_HOME": str(home)}).returncode      # the verifier names no default install folder


def check(a) -> int:
    """The pin, in three facts: the revision, the SDK of that revision, the exec jar of it."""
    home, rev, bad = fw_home(a), revision(), []
    sdk = home / "sdk"
    readme = sdk / "README.md"
    if not (sdk / "settings.xml").is_file():
        bad.append(f"no {sdk}/settings.xml: python tools/drishti.py build sdk --framework (in the framework)")
    elif f"revision {rev}" not in (readme.read_text(encoding="utf-8") if readme.is_file() else ""):
        bad.append(f"{readme} is not the framework tier of revision {rev} (build sdk --framework)")
    if not (home / "lib" / f"drishti-server-{rev}-exec.jar").is_file():
        bad.append(f"no drishti-server-{rev}-exec.jar in {home / 'lib'}")
    say(f"framework {home}; revision {rev}")
    for b in bad:
        say("FAIL " + b)
    return 1 if bad else 0


def maven_args(a, home: Path) -> list[str]:
    repo = a.maven_repo or os.environ.get("DRISHTI_LOCAL_MAVEN_REPO") or die("name the Maven local repository: --maven-repo or DRISHTI_LOCAL_MAVEN_REPO (this tool never uses Maven's default repository)")
    args = ["-B", f"-Drevision={revision()}", "-s", str(home / "sdk" / "settings.xml"), f"-Dmaven.repo.local={repo}", f"-Ddrishti.framework={home}"]
    banking = os.environ.get("DRISHTI_BANKING_HOME", "").strip()
    if banking and Path(banking).is_dir() and "rupaka.migrator.corpus" not in os.environ.get("MAVEN_OPTS", ""):
        args.append(f"-Drupaka.migrator.corpus={home}{os.pathsep}{banking}")      # the report corpus of the fold tests: the framework and Banking checkouts of the run (a set's, never the owner's stack)
    if banking and Path(banking).is_dir():
        args.append(f"-Ddrishti.banking.home={banking}")      # Banking's Python samples, which PythonBiTest runs (a missing checkout skipped it)
    if a.tail:
        args.append(f"-Dmaven.repo.local.tail={a.tail}")
    if a.offline:
        args += ["-o", "-Daether.offline.protocols=file"]      # the SDK's repository is a folder: without the second word Maven's -o refuses it too
    return args


def build(a) -> int:
    home = fw_home(a)
    if check(a):
        return 1
    # mvn of the PATH first (it reads THIS repository's .mvn/maven.config); the framework's wrapper takes its project folder from the framework
    mvn = [shutil.which("mvn")] if shutil.which("mvn") else ["sh", str(home / "mvnw")] if (home / "mvnw").is_file() else die("no mvn on the PATH and no mvnw in the framework")
    # install, not package: Banking's build reads this jar from the same Maven repository; tests/it needs the packed module and has its own command (it)
    cmd = [*mvn, *maven_args(a, home), "clean", "install", "-pl", "!tests/it", *([] if a.tests else ["-DskipTests"])]
    say(" ".join(cmd))
    return subprocess.run(cmd, cwd=ROOT).returncode


def pack(a) -> int:
    home, rev = fw_home(a), revision()
    jar = exec_jar(home)
    rachana = studio_assets.checkout(getattr(a, "rachana", None))             # the canvas's files join the console part first: no package without them
    if studio_assets.place(rachana, PLUGIN_SRC / "static" / "studio"):
        die(f"the canvas's files cannot be taken from {rachana}: name a drishti-rachana checkout of version {studio_assets.RACHANA} with --rachana or DRISHTI_RACHANA_HOME")
    if DMODS.exists():
        shutil.rmtree(DMODS)
    DMODS.mkdir(parents=True)
    shutil.rmtree(JARS, ignore_errors=True)
    JARS.mkdir(parents=True)
    for mid, (folder, jars) in MODULES.items():
        built = [f for j in jars for f in (sorted(ROOT.glob(j.format(v=rev))) or [ROOT / j.format(v=rev)])]      # a glob (module-lib/*.jar) names the lib jars the build copied
        for j in built:
            if not j.is_file():
                die(f"{j} is not built: python3 tools/app.py build")
        built = [shutil.copy2(j, JARS / j.name.replace(f"-{rev}", "")) for j in built]
        args = ["pack", str(ROOT / folder), "--out", str(DMODS), "--kernel-jar", str(jar)]
        for j in built:
            args += ["--jar", str(j)]
        if module_cli(home, *args):
            return 1
    # the checks run against the package, and a first-party list made of it (rupaka requires no stock module)
    if STAGE.exists():
        shutil.rmtree(STAGE)
    STAGE.mkdir(parents=True)
    for p in DMODS.glob("*.dmod"):
        shutil.copy2(p, STAGE / p.name)
    if module_cli(home, "first-party", str(STAGE), "--out", str(STAGE / "first-party.yaml")):
        return 1
    failed = []
    for d in sorted(DMODS.glob("*.dmod")):
        folder = next(f for m, (f, _) in MODULES.items() if d.name.startswith(m + "-"))
        if module_cli(home, "verify", str(STAGE / d.name), "--conformance", "--first-party", str(STAGE / "first-party.yaml"), "--project", str(ROOT / folder)):
            failed.append(d.name)
    say(f"packed: {', '.join(p.name for p in sorted(DMODS.glob('*.dmod')))}")
    if failed:
        say(f"CONFORMANCE FAILED: {', '.join(failed)}" + (" (allowed by --allow-failed-conformance: the package is made and may be installed)" if a.allow_failed_conformance else ""))
        return 0 if a.allow_failed_conformance else 1
    say("verified: the conformance checks passed")
    return 0


def app_home(a, home: Path | None = None) -> Path:
    """The application's folder (``--app-home``, else DRISHTI_APP_HOME): absolute, not this repository's own folder (its modules/ holds sources) and not
    inside the framework folder (the framework is read only to the application's installer)."""
    given = (getattr(a, "app_home", None) or os.environ.get("DRISHTI_APP_HOME") or "").strip()
    if not given:
        die("name the application's folder: --app-home <folder> or DRISHTI_APP_HOME (an absolute folder the install writes: modules, engines, distribution, console part)")
    folder = Path(given).expanduser()
    if not folder.is_absolute():
        die(f"--app-home {given} is not an absolute path: name the folder in full")
    folder = folder.resolve()
    fw = home or framework.root()
    if folder == ROOT or ROOT in folder.parents and not folder.is_relative_to(ROOT / "target"):
        die(f"--app-home {folder} is inside this repository ({ROOT}), whose modules/ holds the sources: name another folder (or one under target/)")
    if folder == fw or fw in folder.parents:
        die(f"--app-home {folder} is the framework folder or inside it: the framework is read only to an application's install; name the application's own folder")
    return folder


def console_plugins_dir(a, home: Path) -> Path:
    """The plugin folder the console's setting ``plugins.dirs`` names: --console-plugins, else <app-home>/console-plugins (explicit, shown)."""
    named = getattr(a, "console_plugins", None)
    return Path(named).expanduser().resolve() if named else app_home(a, home) / "console-plugins"


def install_console(a) -> int:
    """Places the console part (console-plugin/rupaka, package name plugins.rupaka) in the folder the console reads as ``plugins.dirs``. The console's setting
    is not written here: the line to give it is printed."""
    home = fw_home(a)
    if not (PLUGIN_SRC / "plugin.yaml").is_file():
        die(f"{PLUGIN_SRC}/plugin.yaml is missing")
    root = console_plugins_dir(a, home)
    target = root / PLUGIN_ID
    if target.exists():
        shutil.rmtree(target)                                   # a clean copy: a file the new version no longer has does not stay
    root.mkdir(parents=True, exist_ok=True)
    shutil.copytree(PLUGIN_SRC, target, ignore=shutil.ignore_patterns("__pycache__", "*.pyc", "tests"))
    say(f"console part placed in {target}")
    if not (target / "static" / "studio").is_dir():
        say("it holds no canvas (/bi/studio says so in words): python3 tools/app.py pack places the canvas's files first")
    say(f"the console reads it through its setting plugins.dirs = {root}   (console config, or DRISHTI_CONSOLE__PLUGINS__DIRS={root}; "
        "an absolute folder or one starting with ${drishti.home})")
    return 0


def layers(home: Path):
    """The settings layering (``--app`` and the layered files): ``drishti_sdk.settings`` of the Drishti API, the wheel the framework pins
    (its ``tools/sdkwheel.py`` puts it on the path; ``DRISHTI_API_HOME`` for development)."""
    framework.reach()
    try:
        import sdkwheel  # noqa: F401  (the framework's pinned Drishti API wheel on the path)
        from drishti_sdk import settings
    except ImportError as e:
        die(f"the framework {home} gives no drishti_sdk ({e}): build this application on a framework revision with tools/sdkwheel.py and its pinned wheel")
    return settings


def app_settings(a, home: Path, folder: Path) -> dict[str, str]:
    """What the application's own settings file holds: its distribution and the list of module folders (the framework's first), all absolute."""
    return {"drishti.distribution": str(folder / "distribution" / "drishti.rupaka.yaml"),
            "drishti.modules.home": f"{home / 'modules'},{folder / 'modules'}"}


def install(a) -> int:
    """Installs into the application's folder and writes ``<settings folder>/rupaka.ini``; never writes the framework folder, ``base.ini`` or ``secrets.ini``."""
    home = fw_home(a)
    folder = app_home(a, home)
    lay = layers(home)
    envs = Path(a.envs).expanduser() if getattr(a, "envs", None) else lay.envs_dir()
    if not sorted(DMODS.glob("*.dmod")):
        die("no package in target/dmod: python3 tools/app.py pack")
    if module_cli(home, "install", str(DMODS), "--into", str(folder / "modules"), "--only", ",".join(MODULES)):
        return 1
    framework.reach()
    try:
        import distmerge                      # the framework's one merge: the installed modules and lenses join the site's distribution, never replace it
    except ImportError:
        die(f"the framework {home} has no tools/distmerge.py: build this application on a framework revision that merges distributions")
    for f in distmerge.install(ROOT / "distribution", folder / "distribution", home):
        say(f"distribution merged: {f}")
    if install_console(a):
        return 1
    ini = lay.write_app(PLUGIN_ID, app_settings(a, home, folder), envs=envs, modules=[PLUGIN_ID])
    say(f"settings written: {ini}   (start with: python tools/drishti.py --app {PLUGIN_ID} start server; DRISHTI_ENVS={envs})")
    return 0


def test(a) -> int:
    home = fw_home(a)
    env = {**os.environ, "DRISHTI_HOME": str(home), "DRISHTI_FRAMEWORK": str(home)}
    cmd = [sys.executable, "-m", "pytest", "-q", "-rs", *(a.pytest_args or ["console-plugin/rupaka/tests"])]
    say(" ".join(cmd))
    return subprocess.run(cmd, cwd=ROOT, env=env).returncode


def it(a) -> int:
    """tests/it: the Spring tests of the module on the module as the server hosts it (the .dmod made by pack, the framework's own server jar)."""
    home = fw_home(a)
    if check(a):
        return 1
    if not sorted(DMODS.glob("rupaka-*.dmod")):
        die("no package in target/dmod: python3 tools/app.py build, then pack")
    mvn = [shutil.which("mvn")] if shutil.which("mvn") else ["sh", str(home / "mvnw")] if (home / "mvnw").is_file() else die("no mvn on the PATH and no mvnw in the framework")
    py = os.environ.get("DRISHTI_PYTHON", "").strip() or sys.executable      # the interpreter of the compute pool the module's Python tests run on (LanguagesApiTest, TransformInputsApiTest)
    if subprocess.run([py, "-c", "import pandas, pyarrow"], capture_output=True).returncode != 0:
        die(f"the module's server tests run Python on the compute pool and need an interpreter with pandas and pyarrow: set DRISHTI_PYTHON ({py} has none); a skipped test is a red here")
    cmd = [*mvn, *maven_args(a, home), f"-Ddrishti.compute.test.python={py}", "clean", "verify", "-pl", "tests/it", *a.mvn_args]
    say(" ".join(cmd))
    return subprocess.run(cmd, cwd=ROOT, env={**os.environ, "DRISHTI_PYTHON": py}).returncode


def parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--framework", help="the framework folder (a checkout or an install); else DRISHTI_FRAMEWORK or DRISHTI_HOME (one of them is required)")
    p.add_argument("--app-home", help="the application's folder, where install writes (else DRISHTI_APP_HOME; one of them is required by install)")
    p.add_argument("--envs", help="the settings folder install writes rupaka.ini into (else DRISHTI_ENVS)")
    p.add_argument("--maven-repo", help="Maven's local repository (else DRISHTI_LOCAL_MAVEN_REPO)")
    p.add_argument("--tail", help="a read-only second repository the build falls back to (-Dmaven.repo.local.tail)")
    p.add_argument("--offline", action="store_true")
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("check")
    b = sub.add_parser("build")
    b.add_argument("--tests", action="store_true", help="run the module's tests too")
    pk = sub.add_parser("pack")
    pk.add_argument("--rachana", help="a drishti-rachana checkout, which gives the canvas's files (else DRISHTI_RACHANA_HOME, else the folder drishti-rachana beside this repository)")
    pk.add_argument("--allow-failed-conformance", action="store_true", help="exit 0 although a conformance check failed (the package is made either way)")
    for n in ("install", "install-console"):
        sp = sub.add_parser(n)
        sp.add_argument("--console-plugins", help="the console plugin folder (its setting plugins.dirs); else <app-home>/console-plugins")
    i = sub.add_parser("it")
    i.add_argument("mvn_args", nargs="*", help="more Maven arguments, e.g. -Dtest=DistApiTest")
    t = sub.add_parser("test")
    t.add_argument("pytest_args", nargs="*")
    return p


def main(argv: list[str] | None = None) -> int:
    a = parser().parse_args(argv)
    return {"check": check, "build": build, "pack": pack, "install": install, "install-console": install_console, "it": it, "test": test}[a.cmd](a)


if __name__ == "__main__":
    sys.exit(main())
