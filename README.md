<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rūpaka

BI and GenBI on Sutra: one dashboard document, one designer, numbers computed on the server.

Rūpaka is the business-intelligence product of the Drishti platform. You write it, drag it, or describe it in a passage, and you get a board
(a Sutra, the Rachana screen description) that is checked, live and explainable. It runs in two forms from one code base: as a **module** in
Drishti, granted per user or role, and as a **standalone application** with its own UI and a small server.

## Status

**Rūpaka (pre-1.0).** The module `rupaka` is built and released: reports, boards, governance, BI AI, themes, Python visuals, the designer and their screens live here; the framework does not depend on this
repository. Rupaka is a module on one exact framework revision (the line `-Drevision=` of `.mvn/maven.config`). **Drishti Banking requires it.** **The standalone application** has its first mode, **on-Drishti** (a thin host of its own that reads a Drishti server through the published API; see [Standalone host](#standalone-host-on-drishti-mode)); files and JDBC modes and the Studio fold are planned for Rupaka 1.1. Design: [docs/ARCHITECTURE_AND_DESIGN.md](docs/ARCHITECTURE_AND_DESIGN.md).

## Layout

- `modules/rupaka/` the module: `module.yaml` and `java/rupaka-service` (package `com.ash.drishtiplatform.rupaka`)
- `console-plugin/rupaka/` the console part (routes, templates, JavaScript, CSS)
- `distribution/drishti.rupaka.yaml` the distribution file
- `tools/app.py` build, pack (the `.dmod`, verified with its conformance checks), install, `it` (the module's server tests) and test against the one framework revision of `.mvn/maven.config`
- `standalone/` and `tools/rupaka.py` the standalone host (on-Drishti mode): `rupaka_host/` (config, the API client, the server), `static/`, `vendor/` (Elements), `dashboards/`, `tests/`
- `run-configs/`, `drishti-rupaka.code-workspace` the IDE launchers; `docs/` the guides

## What it covers

- One BI dialect (Sutra, with an analytic profile) and one designer (Rachana Studio with the BI canvas)
- Passage to Design Brief to board, then tweak or design afresh, all from the UI
- Server-side compute for very large data: push-down, thinning, streamed Arrow, honest caps, a scale benchmark
- User Python and Java analytic functions on the pivot function contract; code insertion points that run in the browser (WASM) or on the server
- Per-user private uploads (CSV, JSON, Parquet) and sharing of boards, GenUI boards and data, managed from the UI
- Rachana and Elements as the bedrock; `drishti-ai` as its own platform product; AI optional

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
`RUPAKA_DRISHTI_TOKEN` of a scratch Drishti (the host's table equals the server's model query; a slicer's values equal the server's and choosing one gives the server's own filtered table). Panel kinds the painter does not draw yet (map, pivot, scatter and others) show as a table with a
note. The vendored Elements are in `standalone/vendor/` (see `VENDOR.md` there).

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
