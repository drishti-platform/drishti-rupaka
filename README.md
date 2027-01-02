<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rūpaka

BI and GenBI on Sutra: one dashboard document, one designer, numbers computed on the server.

Rūpaka is the business-intelligence product of the Drishti platform. You write it, drag it, or describe it in a passage, and you get a board
(a Sutra, the Rachana screen description) that is checked, live and explainable. It runs in two forms from one code base: as a **module** in
Drishti, granted per user or role, and as a **standalone application** with its own UI and a small server.

## Compatibility

This is **Drishti Rūpaka 0.16.0** (Drishti s16), for Drishti framework 2.9.11.i16 (`v2.9.11.i_16`) and Drishti Elements 5.3.0, which the standalone host and the Studio canvas load; report pages read
write-back drafts on the overlay read routes, and a board's or tile's trigger is checked by the server's schedule reader. Drishti Banking 1.9.0 requires it.

| Needs | Where the pin is |
|---|---|
| Drishti framework | the `-Drevision=` line of `.mvn/maven.config` and `pom.xml` |
| Rachana | `rachana-brief` travels inside the module: `java.lib` of `modules/rupaka/module.yaml` |
| Drishti Elements | `elements:` in `module.yaml`; the Studio and the standalone host carry the pack under `vendor/` |

The module's version is the `version:` of `module.yaml`; the versions that go together are in the index repository's [COMPATIBILITY.md](https://github.com/drishti-platform/drishti-platform/blob/main/COMPATIBILITY.md). The framework does not depend on this repository; **Drishti Banking requires it** (`requires:` in its `module.yaml`). Design: [docs/ARCHITECTURE_AND_DESIGN.md](docs/ARCHITECTURE_AND_DESIGN.md). History: [CHANGELOG.md](CHANGELOG.md).

## Layout

- `modules/rupaka/` the module: `module.yaml`, `java/rupaka-service` (package `com.ash.drishtiplatform.rupaka`) and its own README, Help, guide and tutorial in `docs/`
- `console-plugin/rupaka/` the console part (routes, templates, JavaScript, CSS)
- `distribution/drishti.rupaka.yaml` the distribution file
- `tools/app.py` build, pack (the `.dmod`, verified with its conformance checks), install, `it` (the module's server tests) and test against the one framework revision of `.mvn/maven.config`
- `standalone/` and `tools/rupaka.py` the standalone host (on-Drishti mode): `rupaka_host/` (config, the API client, the server), `static/`, `vendor/` (Elements), `dashboards/`, `tests/`
- `run-configs/`, `drishti-rupaka.code-workspace` the IDE launchers; `docs/` the guides

## What it covers

- Reports on a model, boards, governance, themes and Python visuals, served as Sutra (one BI dialect, with an analytic profile)
- The report designer (`/bi/designer`): reports and boards on a model, from fields or as Sutra text, and a report page with cross-filtering
- The canvas of Rachana Studio (`/bi/studio`), with properties, rules and the passage flow; `tools/app.py pack` places its files in the console part from the pinned Rachana checkout (`--rachana`, `DRISHTI_RACHANA_HOME`, or the folder `drishti-rachana` beside this one), with no network
- Passage to Design Brief to board, then tweak or design afresh, all from the UI; AI is optional
- Charts with their looks as words of the panel (label density and position and style, value and category axes, legend, tone-word colours, small multiples); a histogram of a numeric field with a drag brush that filters every other panel; matrices with a colour scale per figure, maps that zoom into a clicked country and box charts, all drawn by the Elements painter from the server's figures
- Server-side compute for very large data: push-down, thinning, streamed Arrow, honest caps
- User Python and Java analytic functions on the pivot function contract
- Per-user private uploads (Parquet, CSV, TSV, JSON, JSON lines) through the framework's Add data drawer, and sharing of boards through workspaces with members and roles, all from the UI
- Rachana and Elements as the bedrock

## Build, install and test the module

Against one framework install (the revision pinned by `.mvn/maven.config`; folders from `DRISHTI_FRAMEWORK`, `DRISHTI_LOCAL_MAVEN_REPO`, and for `install` `DRISHTI_APP_HOME` and `DRISHTI_ENVS`; Windows: `py -3.13 tools\app.py ...`):

```bash
python3 tools/app.py check      # the pin, the framework's SDK and exec jar
python3 tools/app.py build      # mvn install of modules/rupaka into the Maven repository you name (--tests also runs its unit tests)
python3 tools/app.py pack       # target/dmod/rupaka-<version>.dmod, verified with the conformance checks
python3 tools/app.py install    # Rupaka's own folder, the console part and rupaka.ini
python3 tools/app.py it         # the module's server tests (tests/it)
python3 tools/app.py test       # the console part's tests
```

Start the framework with `python3 tools/drishti.py --app rupaka start all --demo` (details in the [deployment guide](docs/DEPLOYMENT_GUIDE.md)).

## Standalone host (on-Drishti mode)

A thin process of its own that reads a Drishti server **only through the published API**, with the token of your Drishti user: the catalogue, the model queries and the panels of a Sutra. It
serves the Sutras of a folder (`standalone/dashboards/`, the report migrator's output) with the Drishti Elements painter. It holds no copy of the data and works out no figure: the server
computes every number, as the person the token names, with their row rules and masks (the panels are asked of the rupaka module's `POST /api/v1/bi/sutra/ask`, which runs `LoweredHost`, the
function the fold proof runs). The Drishti server needs the `rupaka` module on and a personal API token (Drishti: My account, API tokens; no write scope).

Needs: Python 3.10 or later with PyYAML (the interpreter you already use for Drishti); nothing is installed. Settings: `standalone/config/rupaka.yaml` (Drishti URL, port, folders). The token is
read from the environment variable named by `drishti.token_env` (default `RUPAKA_DRISHTI_TOKEN`); a config file that holds a token is refused. Other overrides: `RUPAKA_DRISHTI_URL`,
`RUPAKA_PORT`, `RUPAKA_HOST`, `RUPAKA_CONFIG`.

```bash
# Linux and macOS, from this folder
export RUPAKA_DRISHTI_URL=http://127.0.0.1:18480 RUPAKA_DRISHTI_TOKEN=drk_...
python tools/rupaka.py check        # settings, token variable, does Drishti answer
python tools/rupaka.py start        # http://127.0.0.1:18990/   (--foreground: in this window)
python tools/rupaka.py status
python tools/rupaka.py stop         # the process this tool started, by its pid file
```

```powershell
# Windows, PowerShell, from this folder (no .exe)
$env:RUPAKA_DRISHTI_URL = "http://127.0.0.1:18480"; $env:RUPAKA_DRISHTI_TOKEN = "drk_..."
python tools\rupaka.py check
python tools\rupaka.py start
python tools\rupaka.py stop
```

A dashboard's controls (slicers, dropdowns, a date) are drawn with the Drishti Elements inputs. Their lists are the server's own (`POST /api/v1/bi/sutra/values`, the list a slicer gives in the console) as the token's user and their choices go back to the server as the
Sutra's control slots (`POST /api/v1/bi/sutra/ask`); the host filters nothing itself. The token is a personal API token of the user (`POST /api/v1/me/tokens`, read scope: the route is a declared read-only
POST).

Tests: `python -m unittest discover -s standalone/tests -p "test_*.py"` (unit tests against a fake Drishti); `python standalone/tests/smoke_on_drishti.py` with `RUPAKA_DRISHTI_URL` and
`RUPAKA_DRISHTI_TOKEN` of a scratch Drishti (the host's table equals the server's model query; a slicer's values equal the server's and choosing one gives the server's own filtered table). Panel kinds the painter does not draw show as a table with a note. The vendored Elements are in `standalone/vendor/` (see `VENDOR.md` there).

## Install, test and read

| Document | What it is |
|---|---|
| [docs/DEPLOYMENT_GUIDE.md](docs/DEPLOYMENT_GUIDE.md) ([PDF](docs/DEPLOYMENT_GUIDE.pdf)) | build, pack, install into its own folder, start with the framework, verify, upgrade, remove; Linux and Windows. The install and deploy page |
| [docs/WINDOWS_DEPLOYMENT.md](docs/WINDOWS_DEPLOYMENT.md) ([PDF](docs/WINDOWS_DEPLOYMENT.pdf)) | the numbered Windows walkthrough, PowerShell only, no `.exe` |
| [docs/QA_GUIDE.md](docs/QA_GUIDE.md) ([PDF](docs/QA_GUIDE.pdf)) | the suites, the manual checks, what green looks like, how to report a failure |
| [docs/IDE_GUIDE.md](docs/IDE_GUIDE.md) ([PDF](docs/IDE_GUIDE.pdf)) | IntelliJ IDEA, PyCharm and VS Code: the checked-in launchers (`run-configs/`, `drishti-rupaka.code-workspace`) |
| [docs/ARCHITECTURE_AND_DESIGN.md](docs/ARCHITECTURE_AND_DESIGN.md) | the design |

The module's own README, Help, guide and tutorial (the conformance check C7) are in `modules/rupaka/docs/`.

## Licence

See [LICENSE](LICENSE).
