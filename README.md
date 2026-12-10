<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rūpaka

BI and GenBI on Sutra: one dashboard document, one designer, numbers computed on the server.

Rūpaka is the business-intelligence product of the Drishti platform. You write it, drag it, or describe it in a passage, and you get a board
(a Sutra, the Rachana screen description) that is checked, live and explainable. It runs in two forms from one code base: as a **module** in
Drishti, granted per user or role, and as a **standalone application** with its own UI and a small server.

## Status

**The module `rupaka` is built in Drishti i10 (W6).** BI-as-a-product left the framework kernel unchanged in behaviour: reports, boards,
governance, BI AI, themes, Python visuals, the designer and their screens live here. The framework does not depend on this repository;
Rupaka is a module on one exact framework revision (see `.mvn/maven.config`). The standalone application and the Studio fold are later work
(Rupaka 1.1). Design: [docs/ARCHITECTURE_AND_DESIGN.md](docs/ARCHITECTURE_AND_DESIGN.md).

## Layout

- `modules/rupaka/` the module: `module.yaml` and `java/rupaka-service` (package `com.ash.drishtiplatform.rupaka`)
- `console-plugin/rupaka/` the console part (routes, templates, JavaScript, CSS)
- `distribution/drishti.rupaka.yaml` the distribution file
- `tools/app.py` build, pack (the `.dmod`, verified with its conformance checks), install and test against the one framework revision of `.mvn/maven.config`

## What it covers

- One BI dialect (Sutra, with an analytic profile) and one designer (Rachana Studio with the BI canvas)
- Passage to Design Brief to board, then tweak or design afresh, all from the UI
- Server-side compute for very large data: push-down, thinning, streamed Arrow, honest caps, a scale benchmark
- User Python and Java analytic functions on the pivot function contract; code insertion points that run in the browser (WASM) or on the server
- Per-user private uploads (CSV, JSON, Parquet) and sharing of boards, GenUI boards and data, managed from the UI
- Rachana and Elements as the bedrock; `drishti-ai` as its own platform product; AI optional

## Read

[docs/ARCHITECTURE_AND_DESIGN.md](docs/ARCHITECTURE_AND_DESIGN.md)

## Licence

See [LICENSE](LICENSE).
