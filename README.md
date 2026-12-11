<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rūpaka

BI and GenBI on Sutra: one dashboard document, one designer, numbers computed on the server.

Rūpaka is the business-intelligence product of the Drishti platform. You write it, drag it, or describe it in a passage, and you get a board
(a Sutra, the Rachana screen description) that is checked, live and explainable. It runs in two forms from one code base: as a **module** in
Drishti, granted per user or role, and as a **standalone application** with its own UI and a small server.

## Status

**Rūpaka 0.9.0 (pre-1.0), with Drishti i10a.** The module `rupaka` is built and released: reports, boards, governance, BI AI, themes, Python visuals, the designer and their screens live here; the framework does not depend on this
repository. Rupaka is a module on one exact framework revision (the line `-Drevision=` of `.mvn/maven.config`). **Drishti Banking requires it.** **The standalone application is not runnable in this release**: nothing in this
repository starts without a Drishti framework install; the standalone host and the Studio fold are planned for Rupaka 1.1. Design: [docs/ARCHITECTURE_AND_DESIGN.md](docs/ARCHITECTURE_AND_DESIGN.md).

## Layout

- `modules/rupaka/` the module: `module.yaml` and `java/rupaka-service` (package `com.ash.drishtiplatform.rupaka`)
- `console-plugin/rupaka/` the console part (routes, templates, JavaScript, CSS)
- `distribution/drishti.rupaka.yaml` the distribution file
- `tools/app.py` build, pack (the `.dmod`, verified with its conformance checks), install, `it` (the module's server tests) and test against the one framework revision of `.mvn/maven.config`
- `run-configs/`, `drishti-rupaka.code-workspace` the IDE launchers; `docs/` the guides

## What it covers

- One BI dialect (Sutra, with an analytic profile) and one designer (Rachana Studio with the BI canvas)
- Passage to Design Brief to board, then tweak or design afresh, all from the UI
- Server-side compute for very large data: push-down, thinning, streamed Arrow, honest caps, a scale benchmark
- User Python and Java analytic functions on the pivot function contract; code insertion points that run in the browser (WASM) or on the server
- Per-user private uploads (CSV, JSON, Parquet) and sharing of boards, GenUI boards and data, managed from the UI
- Rachana and Elements as the bedrock; `drishti-ai` as its own platform product; AI optional

## Install, test and read

| Document | What it is |
|---|---|
| [docs/DEPLOYMENT_GUIDE.md](docs/DEPLOYMENT_GUIDE.md) ([PDF](docs/DEPLOYMENT_GUIDE.pdf)) | build, pack, install into its own folder, start with the framework, verify, upgrade, remove; Linux and Windows. The install and deploy page |
| [docs/WINDOWS_DEPLOYMENT_0.9.0.md](docs/WINDOWS_DEPLOYMENT_0.9.0.md) ([PDF](docs/WINDOWS_DEPLOYMENT_0.9.0.pdf)) | the numbered Windows walkthrough, PowerShell only, no `.exe` |
| [docs/QA_GUIDE.md](docs/QA_GUIDE.md) ([PDF](docs/QA_GUIDE.pdf)) | the suites, the manual checks, what green looks like, how to report a failure |
| [docs/IDE_GUIDE.md](docs/IDE_GUIDE.md) ([PDF](docs/IDE_GUIDE.pdf)) | IntelliJ IDEA, PyCharm and VS Code: the checked-in launchers (`run-configs/`, `drishti-rupaka.code-workspace`) |
| [docs/ARCHITECTURE_AND_DESIGN.md](docs/ARCHITECTURE_AND_DESIGN.md) | the design |

The module's own README, Help, guide and tutorial (the conformance check C7) are in `modules/rupaka/docs/`.

## Licence

See [LICENSE](LICENSE).
