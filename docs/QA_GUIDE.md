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

They are listed once, with the Linux and PowerShell commands, in the [deployment guide](DEPLOYMENT_GUIDE.md#known-limitations-and-workarounds).
