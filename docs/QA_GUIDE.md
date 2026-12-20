<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rupaka: QA guide

How QA proves the `rupaka` module on its own, against one pinned Drishti framework install, and what green looks like. A PDF copy is [QA_GUIDE.pdf](QA_GUIDE.pdf).
Installing is [DEPLOYMENT_GUIDE.md](DEPLOYMENT_GUIDE.md); the framework's own QA (server, console, lakes, cluster) is the framework's
[Deployment and QA guide](https://github.com/drishti-platform/drishti/blob/main/docs/DEPLOYMENT_AND_QA_GUIDE.md) and is not repeated here. Linux writes `python3`, Windows `py -3.13`.
Heavy commands take minutes: run one at a time.

## 1. The suites

| Suite | Where | What it proves | Run alone |
|---|---|---|---|
| Pin and conformance | `tools/app.py` | the revision, the SDK, the exec jar; the package passes the conformance checks (C7: the module's README, Help, guide and tutorial) | `python3 tools/app.py check`, then `pack` |
| Module server tests | `tests/it` (Spring test classes: the BI API, governance, languages, transform inputs, reports, tables, nets, deploy, distribution) | the module on the module **as the server hosts it**: the framework's server jar and stock packages plus `rupaka-<version>.dmod` | `python3 tools/app.py it` (`-- -Dtest=BiApiTest` for one class) |
| Console part | `console-plugin/rupaka/tests` | the pages' behaviour (phone layout, tile hysteresis, the Studio host and its assets); needs `pytest` in the Python and a framework folder | `python3 tools/app.py test` |
| Standalone host | `standalone/tests` | the host against a fake Drishti; with `smoke_on_drishti.py`, against a scratch Drishti: its table equals the server's model query | `python3 -m unittest discover -s standalone/tests -p "test_*.py"` (the smoke: set `RUPAKA_DRISHTI_URL` and `RUPAKA_DRISHTI_TOKEN`, then `python3 standalone/tests/smoke_on_drishti.py`) |

`it` needs a packed module (`build`, `pack` first) and a Maven repository folder. The Python cases of `it` skip with their reason in words when no Python engine is configured; a skip that
names a missing framework or package has not run the test.

## 2. Manual checks of a release

On a running install with the module on (sign in as the framework's guide says; the development administrator holds every `rupaka:*` permission):

| # | Check | You should see |
|---|---|---|
| 1 | **Admin -> Modules** | `rupaka` on |
| 2 | **BI -> Catalogue** | the catalogue opens; with Banking installed, its published boards are listed |
| 3 | **Report designer**: the canvas, then the Sutra door | a table from a model, drawn by the server's numbers; the Sutra text of the same board |
| 4 | save to **My workspace**, open `/bi/workspaces` | the board is listed |
| 5 | **Promotion (test to live)** | a proposal waits for a steward |
| 6 | **Admin -> BI runs** | the runs of check 3 |
| 7 | switch the module off (`config/modules/rupaka.yaml` `enabled: false`, restart) | `/bi/catalogue` and `/api/v1/bi/...` answer `404 DRS-1025` in words; pivots and tables still work |
| 8 | switch it on again | check 2 passes |

## 3. What green looks like

* `app.py check` has no `FAIL` line; `pack` ends `verified: the conformance checks passed`.
* `app.py it` ends `BUILD SUCCESS`, no failed test.
* `app.py test` passes, and the standalone host's unit tests pass.
* The manual checks above pass, and **Admin -> Health** lists no red line for the module.

## 4. Reporting a failure

Collect the repository's commit (`git rev-parse HEAD`), the framework revision (`.mvn/maven.config`) and exec jar name, the operating system, Java and Python versions, the failing class from
`tests/it/target/surefire-reports` (or the pytest output), and the `DRS-` or `RCH-` code in the server log. Never paste a secret or token. Say what you saw against what is expected.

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
