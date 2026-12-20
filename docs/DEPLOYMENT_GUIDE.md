<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rupaka: deployment guide

How to build Rupaka against a Drishti framework install, install it into its own folder, start it, verify it, upgrade it and take it out, on Linux and
Windows. A PDF copy is [DEPLOYMENT_GUIDE.pdf](DEPLOYMENT_GUIDE.pdf). The Windows walkthrough, numbered and copy-pasteable, is
[WINDOWS_DEPLOYMENT.md](WINDOWS_DEPLOYMENT.md); the testers' companion is [QA_GUIDE.md](QA_GUIDE.md); the IDE setup is [IDE_GUIDE.md](IDE_GUIDE.md).

## 1. The two forms

| Form | State in this release |
|---|---|
| **A module in Drishti** (`rupaka`) | reports, boards, the designer, governance, BI AI, themes and Python visuals as one module, granted per user or role. Sections 2 to 7 install it |
| **The standalone host** (on-Drishti mode) | a thin Python process (`tools/rupaka.py`) that serves Sutra dashboards and reads a running Drishti server only through its published API, with a personal API token. It needs no build and installs nothing: section 8 |

Rupaka needs no other module. **Drishti Banking requires it**: a Banking install installs Rupaka's package too (Banking's guide says how; it reads this repository's
`target/dmod` through `DRISHTI_RUPAKA_HOME`). Install Rupaka by this guide when you want it on a framework install **without** Banking, or to build the package Banking needs.
The framework's guide owns everything about the framework itself (Java, Python, the settings folder, secrets, security, clusters, services):
[Deployment and QA guide](https://github.com/drishti-platform/drishti/blob/main/docs/DEPLOYMENT_AND_QA_GUIDE.md).

## 2. What you need

| Need | Detail |
|---|---|
| The framework install it pins | the release named by the line `-Drevision=` of `.mvn/maven.config`: `lib/drishti-server-<revision>-exec.jar`, `sdk/settings.xml`, built with the framework's `python3 tools/drishti.py build jar` and `build sdk --framework` (Windows `py -3.13 tools\drishti.py ...`). `check` refuses any other revision |
| Java 25 and Maven | the JDK the framework names (`JAVA_HOME`), and `mvn` on the `PATH` (the Maven ZIP unpacked: Windows needs no installer) |
| Python 3.11 or newer (tested on 3.13) | runs `tools/app.py`; `test` also needs `pytest` in that Python. Drishti makes no virtual environment and installs no library |
| A Maven repository folder | `--maven-repo <maven-repo>` or `DRISHTI_LOCAL_MAVEN_REPO`; the tool never uses Maven's default repository unless you name it. Building Banking too? Give both the same folder |

Name the locations once (this terminal only):

| Variable | Equivalent flag | Meaning |
|---|---|---|
| `DRISHTI_FRAMEWORK` (else `DRISHTI_HOME`; one is required) | `--framework` | the framework folder |
| `DRISHTI_LOCAL_MAVEN_REPO` | `--maven-repo` | Maven's local repository |
| `DRISHTI_APP_HOME` (required by `install`) | `--app-home` | Rupaka's own folder: absolute, not this repository, not the framework folder or inside it |
| `DRISHTI_ENVS` | `--envs` | the settings folder: holds `base.ini`; `install` writes `rupaka.ini` there |

```bash
# Linux
export DRISHTI_FRAMEWORK=<framework> DRISHTI_LOCAL_MAVEN_REPO=<maven-repo> DRISHTI_APP_HOME=<app-home> DRISHTI_ENVS=<settings>
```

```powershell
# Windows PowerShell
$env:DRISHTI_FRAMEWORK = "<framework>"; $env:DRISHTI_LOCAL_MAVEN_REPO = "<maven-repo>"; $env:DRISHTI_APP_HOME = "<app-home>"; $env:DRISHTI_ENVS = "<settings>"
```

## 3. Build and pack

```bash
python3 tools/app.py check
python3 tools/app.py build
python3 tools/app.py pack
```

```powershell
py -3.13 tools\app.py check
py -3.13 tools\app.py build
py -3.13 tools\app.py pack
```

| Step | What it does | You should see |
|---|---|---|
| `check` | the pin in `.mvn/maven.config`, the framework's SDK and exec jar | `[app] framework ...; revision ...` and no `FAIL` line |
| `build` | `mvn install` of `modules/rupaka` against `<framework>/sdk`: its jar goes into `<maven-repo>`, where Banking's build reads it (`build --tests` also runs its unit tests; the global flags `--offline` and `--tail <folder>` go **before** the command: `app.py --offline build`) | `BUILD SUCCESS` |
| `pack` | `target/dmod/rupaka-<version>.dmod`, packed against the exec jar it will run on, then the conformance checks C1 to C18 | `packed: rupaka-...dmod` and `verified: the conformance checks passed` |

Run `pack` again after any change of the framework jar: a package stamped for another jar is refused at start. Stop the framework before a build or install on Windows, which locks
the jars it runs. The version of the package is the `version:` of `modules/rupaka/module.yaml`, the one place this repository states it.

## 4. Install into its own folder

```bash
python3 tools/app.py install
```

```powershell
py -3.13 tools\app.py install
```

`install` writes **Rupaka's own folder** (`--app-home`): `modules/` (the `.dmod` and `first-party.yaml`), `distribution/` (`drishti.rupaka.yaml` merged into the
site's distribution), `console-plugins/rupaka` (the console part), and **one file of the settings folder, `rupaka.ini`** (`drishti.distribution` and the whole list
`drishti.modules.home`, the framework's folder first). The framework folder, `base.ini` and `secrets.ini` are never written. `install-console` alone
places only the console part (`--console-plugins <folder>`).

The console reads the plugin folder through `plugins.dirs` (absolute folders, comma separated; environment form `DRISHTI_CONSOLE__PLUGINS__DIRS`):

```bash
export DRISHTI_CONSOLE__PLUGINS__DIRS=<app-home>/console-plugins
```

```powershell
$env:DRISHTI_CONSOLE__PLUGINS__DIRS = "<app-home>\console-plugins"
```

## 5. Start, verify, stop

Run from `<framework>`; the framework starts and stops everything, Rupaka has no process of its own. `base.ini` (the install's own folders and ports; the framework's
`config/settings.examples/base.ini` is the example) must be in `<settings>`.

```bash
python3 tools/drishti.py --app rupaka start all --demo
python3 tools/drishti.py --app rupaka status
python3 tools/drishti.py --app rupaka doctor --acceptance
python3 tools/drishti.py --app rupaka stop all
```

```powershell
py -3.13 tools\drishti.py --app rupaka start all --demo
py -3.13 tools\drishti.py --app rupaka status
py -3.13 tools\drishti.py --app rupaka doctor --acceptance
py -3.13 tools\drishti.py --app rupaka stop all
```

Give people the machine's real address (`http://<host>:17480`), never `localhost`; sign in as the framework's guide says. **You should see**: **Admin -> Modules** lists
`rupaka` on; **BI -> Catalogue** (`/bi/catalogue`) opens; `doctor --acceptance` runs the framework's stock check: one `PASS  Drishti acceptance: about product Drishti Rupaka …` line (Rūpaka declares no check of its own; its proof is the tests of [QA_GUIDE.md](QA_GUIDE.md), and an application that declares one, Banking, adds it). The module switch: `config/modules/rupaka.yaml`, or **Admin -> Modules**;
off, its pages and `/api/v1/bi/...` answer `404 DRS-1025` in words.

## 6. Upgrade, roll back, remove

* **Upgrade:** stop the framework, `git checkout` the new release in this repository, `check`, `build`, `pack`, `install` again (it rewrites `rupaka.ini` and replaces the package), start. After a framework revision change, `build` and `pack` again: the stamp follows the exec jar.
* **Roll back:** stop, put the previous `<app-home>` back (keep it as `<app-home>.previous` before an upgrade), start. Rupaka keeps no state of its own: boards and runs live in the framework's data folder.
* **Remove:** stop, delete `<app-home>` and `<settings>/rupaka.ini`, start the framework with `--settings <settings>/base.ini` alone.

## 7. When something stops

| What you see | Why, and the fix |
|---|---|
| `check` names two revisions | the framework folder is another revision than `.mvn/maven.config`: point `DRISHTI_FRAMEWORK` at the right one |
| `build` says to name the Maven repository | `DRISHTI_LOCAL_MAVEN_REPO` or `--maven-repo` is missing |
| `no mvn on the PATH` | unpack Maven's ZIP and put its `bin` on the `PATH` of this terminal |
| the server refuses the `.dmod` | packed against another exec jar: `pack` and `install` again |
| `--app-home` refused | it must be absolute, and neither this repository nor the framework folder nor inside either |
| BI pages answer `404 DRS-1025` | the module is off or not installed: **Admin -> Modules**, `config/modules/rupaka.yaml`, `module list` |

## 8. The standalone host

The host is for people who want Rūpaka dashboards in a window of their own, with every number computed by a Drishti server. The server needs the `rupaka` module on (sections 2 to 5) and a personal API token (**My account, API tokens**, read scope).
The host needs Python 3.10 or newer with PyYAML and nothing else; it holds no data and works out no figure. Its settings are `standalone/config/rupaka.yaml` and the `RUPAKA_*` variables; the token is read from the variable named by `drishti.token_env` and a file that holds a token is refused. The full description, with the Windows form, is in the [README](../README.md#standalone-host-on-drishti-mode).

```bash
export RUPAKA_DRISHTI_URL=http://<host>:18480 RUPAKA_DRISHTI_TOKEN=<token>
python3 tools/rupaka.py check
python3 tools/rupaka.py start
python3 tools/rupaka.py status
python3 tools/rupaka.py stop
```

```powershell
$env:RUPAKA_DRISHTI_URL = "http://<host>:18480"; $env:RUPAKA_DRISHTI_TOKEN = "<token>"
py -3.13 tools\rupaka.py check
py -3.13 tools\rupaka.py start
py -3.13 tools\rupaka.py stop
```

**You should see:** `check` reports the settings, the token variable and that Drishti answers; after `start`, `http://127.0.0.1:18990/` lists the dashboards of `standalone/dashboards/`. The host listens on `127.0.0.1` by default: keep it so unless a reverse proxy with sign-in is in front (`RUPAKA_HOST`).
The host stops the process it started, by its pid file, and nothing else.

## Known limitations and workarounds

Each item says what you see and what to do; commands are given for Linux and for PowerShell.

### Building a module from the quickstart

Name the framework folder by its full path, for the module's conformance step and for Maven alike.

```bash
cd greet && DRISHTI_HOME="$(cd .. && pwd)" mvn -s ../sdk/settings.xml -Ddrishti.home="$(cd .. && pwd)" verify
```

```powershell
cd greet
$env:DRISHTI_HOME = (Resolve-Path ..).Path
mvn -s ..\sdk\settings.xml "-Ddrishti.home=$env:DRISHTI_HOME" verify
```

### Building Banking beside Risk

Install Drishti Risk into your own Maven local repository (`~/.m2/repository`; on Windows `%USERPROFILE%\.m2\repository`), then build Banking against that same repository. Rupaka's build reads the same folder through `DRISHTI_LOCAL_MAVEN_REPO`, Banking's through `--maven-repo`. Without Risk in it, Banking's build stops with "Could not find artifact com.ash.drishtiplatform.risk:risk-quant:jar:..."; a separate, empty Maven repository does not work either, because Risk built into it cannot use the SDK's bills of materials there ("drishti-api-bom ... present, but unavailable").

```bash
(cd drishti-risk/java && ./mvnw clean install -DskipTests)
cd drishti-banking
python3 tools/app.py --framework <framework> --risk-home <risk> --maven-repo ~/.m2/repository check
python3 tools/app.py --framework <framework> --risk-home <risk> --maven-repo ~/.m2/repository build
python3 tools/app.py --framework <framework> --risk-home <risk> --maven-repo ~/.m2/repository pack
```

```powershell
Push-Location drishti-risk\java; .\mvnw.cmd clean install -DskipTests; Pop-Location
Set-Location drishti-banking
$repo = "$env:USERPROFILE\.m2\repository"
py -3.13 tools\app.py --framework <framework> --risk-home <risk> --maven-repo $repo check
py -3.13 tools\app.py --framework <framework> --risk-home <risk> --maven-repo $repo build
py -3.13 tools\app.py --framework <framework> --risk-home <risk> --maven-repo $repo pack
```

### A date's build has a time limit

The first VaR of a large date is built inside the request, and a build may take at most 600 seconds (`DRISHTI_MARKET_RISK_REQUEST_SECONDS`). A build that reaches the limit is ended and nothing is kept, so the next ask starts it again. The nightly preparation keeps to the same limit. For very large dates raise it, then restart:

```bash
export DRISHTI_MARKET_RISK_REQUEST_SECONDS=900
```

```powershell
$env:DRISHTI_MARKET_RISK_REQUEST_SECONDS = "900"
```

A page stops waiting for a VaR answer after one minute (two for some pages) while the server goes on building the date. Open the page again a little later.

### Many people on live pages

The console keeps a pool of connections to the server (`backend.pool_size`, 512 per console process, four processes by default); the sizing rule is in the framework operations guide, section 5.6a.

- **Linux:** the console service needs `LimitNOFILE=65536` (the shipped service file sets it; check it if you start the console another way: `grep 'Max open files' /proc/<console pid>/limits`).
- **Windows:** a console with several processes can watch about 512 sockets per process, browser connections included: plan for at most about 250 live pages per process. Set `backend.pool_size` to 200, or run one process (`server.workers: 1`).

### Smaller limits in reports and the VaR cube

| What you see | What to do |
|---|---|
| Drilling down a date in a chart shows `DRS-9020` | the chart is ordered by its date (the default); order it by its measure. No wrong figure is shown. Among the shipped Banking reports this is the cashflow ladder |
| A masked name is a dash in a chart | the name stays hidden; tables and exports show the mask. Mask the identifiers too if they reveal the names |
| A book that sits under two desks | give the hierarchy ids as the path, not the leaf |
| A very small bar in a chart | pick it in the table instead |
| A page that mixes live and lake tables shows a new lake load with the next live update | wait for the next live update, or reload |
| A person follows at most 20 visuals; a visual says "Too many live queries" | reload the page after closing others |

### Preview and unsupported parts

- **Intraday P&L is a preview** and not for production use. Keep the stream off (`DRISHTI_VAR_PV_STREAM` off); files act only when a site loads a batch of run kind `INTRADAY`.
- **A whole lake on plain files cannot be configured:** a lake file that says `format: files` is refused. Use Delta or Iceberg; the File connector reading JSON Lines folders is a separate feature.
- **Inserting a library fragment in the Studio** is refused with `RCH-2008` unless the report is at language level 1.8: under Advanced change its first line to `rachana: 1.8` and insert again.
- **PostgreSQL and Aerospike lakes were not tested in this release.** Use them only after your own acceptance run.
