<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rupaka: Windows deployment walkthrough

One path, numbered, copy-pasteable PowerShell, to build Rūpaka against a Drishti framework install on Windows, install it, start it and check it. **No `.exe` is placed on the machine**: Java (the Temurin ZIP),
Python (`py`) and Maven (its ZIP, unpacked) only; every command is `py -3.13 tools\app.py ...` or `py -3.13 tools\drishti.py ...`. The reference is the [deployment guide](DEPLOYMENT_GUIDE.md).

**Two forms.** Rūpaka runs **as a module in Drishti** (steps 1 to 11 of this walkthrough) and as **the standalone host** (step 12), a thin Python process that reads a running Drishti server through its published API. **Banking requires this module**: Banking's walkthrough
([WINDOWS_DEPLOYMENT.md](https://github.com/drishti-platform/drishti-banking/blob/main/docs/WINDOWS_DEPLOYMENT.md)) builds and packs it as its step 4, so you need this page only to run Rūpaka without Banking.

**It needs the framework release its row in the index repository's COMPATIBILITY.md names**, built and set up by the framework's walkthrough, [WINDOWS_DEPLOYMENT.md](https://github.com/drishti-platform/drishti/blob/main/docs/WINDOWS_DEPLOYMENT.md), steps 1 to 7 and its step 4a (the module SDK).
Do not repeat them here. Folders below: the framework `C:\drishti-platform\drishti`, this repository `C:\drishti-platform\drishti-rupaka`, Rūpaka's own folder `C:\drishti-apps\rupaka`, the settings folder `$env:USERPROFILE\drishti-envs`.
**From a release** the source is the application bundle `drishti-rupaka-<version>-source.zip` of the release page (the framework, this repository at its tag, checksums); **from unreleased source**, a branch of this repository.

## 1. This window

```powershell
$env:JAVA_HOME = "C:\jdk-25"
$env:DRISHTI_JAVA_HOME = "C:\jdk-25"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

## 2. Maven on the path

`tools\app.py` runs `mvn`. The framework's build already fetched a Maven (the wrapper keeps it under your profile); put its `bin` on the path of this window:

```powershell
$m = (Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1).DirectoryName
$env:Path = "$m;$env:Path"
mvn -version
```

*You should see* `Apache Maven 3.9…` running on Java 25. (Without the wrapper's copy: unpack Maven's ZIP anywhere and put its `bin` folder in the same way.)

## 3. The source

```powershell
dir C:\drishti-platform\drishti-rupaka
```

*You should see* `modules`, `console-plugin`, `distribution`, `tools`, `docs`, `pom.xml`. If you unpacked the application bundle, move its `drishti-rupaka` folder next to `drishti` in `C:\drishti-platform`.

## 4. Name the folders (this window)

```powershell
$env:DRISHTI_FRAMEWORK = "C:\drishti-platform\drishti"
$env:DRISHTI_LOCAL_MAVEN_REPO = "$env:USERPROFILE\.m2\repository"
$env:DRISHTI_APP_HOME = "C:\drishti-apps\rupaka"
$env:DRISHTI_ENVS = "$env:USERPROFILE\drishti-envs"
```

## 5. Check, build, pack

```powershell
cd C:\drishti-platform\drishti-rupaka
py -3.13 tools\app.py check
py -3.13 tools\app.py build
py -3.13 tools\app.py pack
```

*You should see* `[app] framework …; revision …` (no `FAIL`), `BUILD SUCCESS`, and last `all 18 conformance checks passed`, `[app] packed: rupaka-<version>.dmod`, `[app] verified: the conformance checks passed`.
`check` naming two revisions means the framework folder is another build than this repository's `.mvn\maven.config`: use the framework of the same release.

## 6. The settings folder

`install` writes `rupaka.ini` beside a `base.ini` that names the framework's folders. The framework's `setup` made `dev.ini` with exactly that content; copy it:

```powershell
Copy-Item "$env:USERPROFILE\drishti-envs\dev.ini" "$env:USERPROFILE\drishti-envs\base.ini"
Get-Content "$env:USERPROFILE\drishti-envs\base.ini" | Select-String "^drishti"
```

*You should see* `drishti.home`, `drishti.data.dir`, `drishti.modules.home`, `drishti.java.home` and `drishti.python`, each an absolute path **with forward slashes** (`C:/drishti-platform/drishti`).

## 7. Install

```powershell
py -3.13 tools\app.py install
dir C:\drishti-apps\rupaka
```

*You should see* `[app] settings written: …\rupaka.ini` and in `C:\drishti-apps\rupaka` the folders `modules` (`rupaka-<version>.dmod`, `first-party.yaml`), `distribution` and `console-plugins\rupaka`. The framework folder, `base.ini` and `secrets.ini` are never written.

## 8. Start, and check

```powershell
cd C:\drishti-platform\drishti
$env:DRISHTI_CONSOLE__PLUGINS__DIRS = "C:\drishti-apps\rupaka\console-plugins"
py -3.13 tools\drishti.py --app rupaka start all --demo
py -3.13 tools\drishti.py --app rupaka status
py -3.13 tools\drishti.py --app rupaka doctor --acceptance
```

*You should see* `server: up on http://<host>:18480`, `console: up on http://<host>:17480`, `running … UP` for both, and one `PASS  Drishti acceptance: about product Drishti Rupaka …` line (the framework's stock check; Rūpaka declares none of its own).
Stop the framework's other stack first if one runs: the two ports are the same. The demo lake is the framework's (its walkthrough, step 8).

## 9. The QA checklist

Open `http://<host>:17480` (the machine's real address), sign in as `drishti-dev-admin` / `drishti-dev-admin123`.

| ☐ | Check | You should see |
|---|---|---|
| ☐ | **Admin → Modules** | `rupaka` on beside `market_data`, `reference_data`, `external_data`, `news_and_events` |
| ☐ | **BI → Catalogue** (`/bi/catalogue`) | the catalogue opens (empty without an application that publishes boards) |
| ☐ | **Report designer**: the canvas, a model from the data panel, one measure and one dimension | a table with the server's numbers; the **Sutra** door shows the same board as text |
| ☐ | save to **My workspace**, open `/bi/workspaces` | the board is listed |
| ☐ | **Promotion (test to live)** | a proposal waits for a steward |
| ☐ | module-off: `config\modules\rupaka.yaml` with `enabled: false`, `stop all`, `start all --demo` again, open `/bi/catalogue` | `404 DRS-1025` in words; pivots and tables still work. Set `enabled: true` and restart |

The same checks as a table for testers: [QA_GUIDE.md](QA_GUIDE.md).

## 10. Stop, upgrade, remove

```powershell
py -3.13 tools\drishti.py --app rupaka stop all
```

**Upgrade:** stop; replace `C:\drishti-platform\drishti-rupaka` with the new release; steps 5 and 7 again; start. **Remove:** stop; delete `C:\drishti-apps\rupaka` and `$env:USERPROFILE\drishti-envs\rupaka.ini`; start without `--app rupaka`.

## 11. When something stops

| You see | Why, and the fix |
|---|---|
| `no mvn on the PATH` | step 2 in this window |
| `name the Maven local repository` | step 4 |
| `--app-home … is not an absolute path` / `is the framework folder or inside it` | name `C:\drishti-apps\rupaka`, a folder of its own |
| the server refuses the `.dmod` (stamped for another build) | the framework was rebuilt: steps 5 and 7 again |
| `install` cannot replace a file | the framework still runs: `stop all` |
| `/bi/catalogue` is a 404 with the module on | the console part is not in the console's plugin folder: step 8's `DRISHTI_CONSOLE__PLUGINS__DIRS` line, then restart |

## 12. The standalone host (optional)

The host needs the `rupaka` module on in a running Drishti (steps 1 to 8) and a personal API token (**My account, API tokens**, read scope). It needs Python and PyYAML only; nothing is installed.

```powershell
cd C:\drishti-platform\drishti-rupaka
$env:RUPAKA_DRISHTI_URL = "http://<host>:18480"
$env:RUPAKA_DRISHTI_TOKEN = "<token>"
py -3.13 tools\rupaka.py check
py -3.13 tools\rupaka.py start
py -3.13 tools\rupaka.py status
```

*You should see* `check` name the settings, the token variable and that Drishti answers, and `http://127.0.0.1:18990/` list the dashboards of `standalone\dashboards`. Stop it with `py -3.13 tools\rupaka.py stop`. Settings: `standalone\config\rupaka.yaml` and the `RUPAKA_*` variables; the reference is the [README](../README.md#standalone-host-on-drishti-mode).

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
