<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rūpaka: architecture and design

**Status: the module and the on-Drishti standalone host are built; this document is the design they follow.** The module (`modules/rupaka`, with its
console part in `console-plugin/rupaka`) and the standalone host (`standalone/`, `tools/rupaka.py`: a thin Python process that reads a Drishti server only
through its published API) are the shipped forms; what they do and how to run them is in the [README](../README.md) and the guides it links. Sections 10.2 and 10.3
below state exactly what is built. Elsewhere, a sentence in the future tense or marked "new" is design intent; where it differs from the code, the code and
`modules/rupaka/module.yaml` are authoritative. Where a thing exists in the Drishti framework, this document names its real path or class.

Rūpaka (Sanskrit: a form, a shape; in Drishti, the name business intelligence has always carried) is the one BI product of the Drishti
platform: **write it, drag it, or ask for it, and get one dashboard document that is checked, live and explainable.**

## Contents

1. [Purpose, scope and principles](#1-purpose-scope-and-principles)
2. [The ground: what exists today](#2-the-ground-what-exists-today)
3. [Architecture overview](#3-architecture-overview)
4. [One BI product: Sutra as the one dialect](#4-one-bi-product-sutra-as-the-one-dialect)
5. [One designer: Rachana Studio with the BI canvas](#5-one-designer-rachana-studio-with-the-bi-canvas)
6. [From passage to board](#6-from-passage-to-board)
7. [Server-side compute and very large data](#7-server-side-compute-and-very-large-data)
8. [User analytic functions](#8-user-analytic-functions)
9. [Code insertion points](#9-code-insertion-points)
10. [BI out of the core: module and standalone app](#10-bi-out-of-the-core-module-and-standalone-app)
11. [Personal uploads](#11-personal-uploads)
12. [Sharing](#12-sharing)
13. [Drishti AI as its own product](#13-drishti-ai-as-its-own-product)
14. [The semantic layer and the data sources](#14-the-semantic-layer-and-the-data-sources)
15. [Security and trust boundaries](#15-security-and-trust-boundaries)
16. [API surface](#16-api-surface)
17. [Storage layout](#17-storage-layout)
18. [Configuration](#18-configuration)
19. [Observability](#19-observability)
20. [Testing strategy](#20-testing-strategy)
21. [Migration from today's BI](#21-migration-from-todays-bi)
22. [i10 waves and dependencies](#22-i10-waves-and-dependencies)
23. [Risks](#23-risks)
24. [Open questions and assumptions for the owner](#24-open-questions-and-assumptions-for-the-owner)
25. [Product and literature survey: summary](#25-product-and-literature-survey-summary)

---

## 1. Purpose, scope and principles

### 1.1 The request

A person describes in words what they want to see, and a business-intelligence dashboard appears in the browser. They then tweak it, or
design a board from nothing, **entirely from the UI**: no file editing is needed. Drishti's infrastructure supplies the data: tables,
virtual tables, models, the Lake, live feeds and engines. The result must be extremely capable and well designed, work on very large
data, accept the user's own analytic code under control, keep each user's private data private, and let users share what they build.

### 1.2 What Rūpaka is

| | |
|---|---|
| A product | A dashboard product: semantic models over data, one designer with three doors (canvas, passage, Sutra), fragment libraries, themes, publish and share |
| A document | A board is a **Sutra**, the Rachana screen description. Nothing else describes a dashboard |
| An engine | Numbers come from **Drishti Analytics** (the pivot, BI and OLAP compute, moved out of the kernel in i10) |
| A painter | Drishti Elements, through the Rachana ViewModel. Nothing is drawn by Rūpaka's own chart code |
| Two forms, one code base | (1) a **module** in Drishti, granted per user or role; (2) a **standalone application** with its own UI and a small server. One repository: `drishti-rupaka` |
| Optional AI | With no model configured, every AI feature is off and everything else works |

### 1.3 Principles (the owner's rules, applied)

| Rule | What it means here |
|---|---|
| One way per job | One dashboard grammar (Sutra), one designer (Rachana Studio), one painter (Elements), one function interface family (the pivot function contract, section 8), one AI layer (`drishti-ai`), one sharing mechanism. A feature that would create a second way is redesigned |
| Servers compute, the browser draws | Every figure is computed on the server (or the embedded engine). The browser lays out, draws, and holds a window of an answer; it never adds up a figure |
| Names in, names out | A model sees names, types, descriptions and verdicts, never a row or a value |
| Session isolation | Nothing per user lives in a global or in a cache shared by sessions. A leak between users is a release blocker |
| Optional externals | A module starts with no Kafka, no AI, no outside API. Absence turns that feature off and nothing else |
| Explicit paths | Every path is absolute (a site setting) or anchored to a named root (`${rupaka.data}`, `${lake.root}`). No invisible paths |
| Config-driven | Limits, switches and names come from configuration files, never from literals. Product name and copyright come from config |
| Minimal heap | Mapped Arrow and zero-copy views over host-owned memory; a result is a window, not a copy |
| Lean | Fewer documents, no duplicated code. Each phase deletes what it replaces |
| Not a valuation engine | Rūpaka displays supplied data and computes aggregates. It does not price |

### 1.4 Non-goals

Rūpaka is Power BI-like, not a Power BI replica. It will not become: automatic insights, machine-learned anomaly detection, a Power Query
clone, a pricing or valuation tool, a federated SQL engine, or an unrestricted notebook. Free-form Python is allowed only at defined,
guarded insertion points (section 9), never as the way a dashboard is made.

---

## 2. The ground: what exists today

Rūpaka is a product face over work that is largely built. The table lists what it stands on. Paths are in the i9f framework checkout unless
stated.

| Piece | Where | Note for Rūpaka |
|---|---|---|
| Semantic layer: tables (virtual, any connector) and models (relationships, measures, perspectives, row rules, masks); the model query (MQ); read-only Drishti SQL with `MEASURE()` | `compute/drishti-tables`; `kernel/drishti-server/.../server/bi/{model,mq,sql,layer}` (`ModelQuery`, `MqCompiler`, `MqService`, `ModelCatalog`, `Envelope`) | The one metric store. Rūpaka adds no second one |
| Pivot and BI compute | `compute/drishti-bicompute` (`RowsProvider`, `AggFunction` implementations, the `GROUP BY GROUPING SETS` compiler, DuckDB provider); `server/pivot` (`PivotController`, `PivotFunctionsController`, `FunctionApprovals`, `M4Form`, `BinsForm`, `PivotScaleController`); `kernel/drishti-kernel-api/.../kernel/api/pivot` (`PivotProvider`, `AggFunction`) | Becomes Drishti Analytics in i10 |
| BI report YAML, boards of live tiles, about 30 visual types, three filter levels, slicers, bookmarks, drill-through, tooltip pages, phone layouts, themes, field parameters, statements, `tests:` | `kernel/drishti-server/.../server/bi/report` (`ReportParser`, `ReportValidator`, `VisualCatalogue`, `VisualFit`, `FormatSchemas`), `server/bi/board`; samples under `config/rupaka/reports` | A second dashboard grammar beside Sutra. Folded into Sutra (section 4) |
| BI Studio report designer and the BI painters (about 13K lines of `drishti_rupaka-*.js`) | `drishti-console/web/static/js`, templates in `drishti-console/web/templates/rupaka` | Replaced by Rachana Studio with the BI canvas and by Elements |
| AI in BI: draft a report, ask the data, explain, suggest visuals | `server/bi/ai` (`BiAiController`, `BiAiCopilot`, `BiAiPrompts`, `BiAiService`) | Retired by the fold; the good parts (model-description prompt, two gates, double audit) move into the one brief pipeline |
| Python in BI: Python measures and Python visuals | `server/bi/python` (`PythonController`, `PythonRuns`, `PythonManifest`), `server/bi/mq/PythonMeasureRunner` | Rebased on the one function and CIP contract (sections 8, 9) |
| Browser Python (Calc) | `drishti-console/web/static/js/drishti_calc-worker.js`, `drishti_calc.js`; Pyodide vendored (`vendor/VENDOR.md`, installed on demand by `tools/drishti.py calc install`); role flag `calc` in `identity/RoleDefinition` | The browser runtime of CIPs (section 9). The worker holds no credential; data requests go through the page with the user's session |
| Rachana: Sutra levels, Rachana-EL, compiler (Java reference, JS, Python), Data Protocol, live tables, CLI, conformance corpus | `drishti-rachana` (`spec`, `java`, `js/packages/{rachana,rachana-cli,rachana-studio,rachana-mcp}`, `libraries`, `conformance`) | The one grammar. Released and already standalone |
| Fragment libraries with a `doc:` block each (use-when, data contract, example) and one deterministic ranker | `drishti-rachana/libraries` | The GenUI fragments on dashboards |
| Elements: grid, chart, maps, graph, tree, inputs, designer kit, data, views | `drishti-elements/elements/{drishti-grid,drishti-chart,drishti-designer,drishti-inputs,drishti-data,drishti-views,...}` | The painter and the designer kit |
| GenUI: Ask loop, boards (ephemeral, kept, proposal, four eyes), names-only rule, refusal codes (`RGK-110`, `RGK-114`, `RGK-131..135`), audit without prompt or rows | `server/genui` (`GenUiAsk`, `GenUiBoards`, `GenUiCheck`, `GenUiRules`, `GenUiHostRules`, `GenUiAudit`, `GenUiVisibility`) | The safety model and the board lifecycle, reused as they are |
| AI layer: `LlmProvider` / `LlmModel` as in sajha, providers (OpenAI-compatible, Anthropic, Azure, Bedrock, Gemini, Cohere, Ollama, mock), policy, prompt masker, call tally, MCP client | `kernel/drishti-ai` (`LlmProvider`, `LlmModel`, `LlmGateway`, `LlmRegistry`, `LlmPolicy`, `DefaultLlmPolicy`, `PromptMasker`, `CallTally`, `McpClient`, `McpGateway`, `McpRegistry`); config in `config/ai`, `config/mcp` | Becomes the `drishti-ai` product (section 13) |
| Modules: `.dmod` package, `module.yaml`, class-loader per module, parts with resource classes, entitlements per role, kernel API with versioned SPIs | `kernel/drishti-module-runtime` (`Dmod`, `DmodManifest`, `ModuleHost`, `ModuleRuntime`, `ModuleVerifier`); `docs/architecture/KERNEL_AND_MODULES.md` | Rūpaka's module form |
| Roles and permissions: `RoleDefinition` with BI powers (`bi`, `bi-author`, `bi-steward`, `bi-admin`), `calc`, `author`, `approve`, `collaborate`, and named module permissions | `kernel/drishti-identity/.../identity/RoleDefinition`, `server/security/Entitlements`, `RoleCatalog` | Rūpaka's permission model (section 10.4) |
| Sharing of notes and views; comments; holds; audit | `identity/collab/Share`, `ShareStore`; `server/collab/ShareService`, `ShareController` | Shares today are records of sending, with data never copied in. Board and data grants are new (section 12) |
| Data out: Arrow Flight and Flight SQL | `server/flight` (`DataOutController`, `FlightTables`, `ServerFlightSqlCatalog`) | Streamed Arrow to clients |
| Embed tokens | `server/embed` (`EmbedTokenService`, `EmbedKeys`) | Embedding boards in other applications |
| GenUI sample (a standalone app repository) | `drishti-lanes/drishti-genui-sample` (FastAPI, vendored Rachana and Elements, own `config.yaml`, docs, run-configs, IDE launchers) | The model for a standalone app repository |

**Duplicates this design removes, not adds to**

| Job | Today | After |
|---|---|---|
| Describe a dashboard | report YAML and Sutra | Sutra only |
| Draw a dashboard | BI console JavaScript and Elements via the ViewModel | Elements via the ViewModel |
| Design by drag and drop | BI Studio and Rachana Studio | Rachana Studio |
| Words to dashboard | BI "describe a report" and GenUI Ask and the mock-up chooser | one brief pipeline with several readers |
| "Board" | BI board (tiles) and GenUI board (a kept Sutra) | one word: a board is a kept Sutra; a wall of tiles is a page layout |
| Custom code | pivot functions, BI Python measures, BI Python visuals, Calc | one function interface family and one CIP contract |
| Sharing | note shares, BI shares, GenUI board states | one grant mechanism for boards, data and functions |

---

## 3. Architecture overview

### 3.1 Components

```mermaid
flowchart TB
  subgraph Browser
    UI[Rūpaka console: Home, Studio, Models, Data, Shared, Admin<br/>Sutras + Elements + rachana-view]
    WASM[CIP browser runtime<br/>Pyodide worker, no network]
  end
  subgraph RupakaServer[Rūpaka server: module or standalone host]
    API[Rūpaka API 1.0<br/>boards, brief, check, share, uploads, functions]
    BRIEF[Brief pipeline<br/>readers, binder, composer, design linter]
    BOARD[Board store<br/>Sutra + brief + CIP + grants]
    UPL[Personal data service]
    GRANT[Grant and approval service]
    CIPS[CIP server runtime<br/>sandboxed worker pool]
  end
  subgraph Platform[Platform products]
    RACH[Rachana: compiler, Studio, libraries, Data Protocol]
    AI[drishti-ai: providers, guards, MCP client, tool packs, eval]
    ANA[Drishti Analytics: model query, pivot, functions, standing queries]
    ELE[Elements: painter, designer kit]
  end
  subgraph Data[Data access: kernel or standalone adapters]
    MODEL[Model layer: tables, models, row rules, masks]
    SRC[Files, JDBC, REST, Lake, virtual tables, live feeds, engines]
  end
  UI -->|Data Protocol, Arrow| API
  UI --- WASM
  API --> BRIEF --> RACH
  BRIEF -->|Offer: names only| AI
  API --> BOARD
  API --> UPL
  API --> GRANT
  API --> ANA
  CIPS --> ANA
  ANA --> MODEL --> SRC
  UPL --> MODEL
  UI --> ELE
```

### 3.2 The three flows

| Flow | Direction | Carries | Never carries |
|---|---|---|---|
| **Control** | browser to server to AI | the passage, the Offer (names, types, descriptions, fragment docs, verified questions), the Design Brief, compiler verdicts | a row, a value, a secret |
| **Data** | sources to Analytics to browser | Arrow batches, aggregated and windowed, already ruled and masked for the reader | anything to the AI layer |
| **Definition** | designer to board store | the Sutra, the brief, CIP source, grants | data |

This split is the safety model: a model can only ever influence the control flow, and its output is a typed brief of offered names.

### 3.3 Deployment forms

| Form | What runs | Data | Identity |
|---|---|---|---|
| **A. Module in Drishti** | the `rupaka` `.dmod` loaded by the kernel; its API under the module's REST namespace; Studio embedded in the Drishti Console | the kernel's data access (tables, virtual tables, Lake, connectors, feeds), row rules and masks | the Drishti user; roles, permissions, entitlements |
| **B. Standalone** | `drishti-rupaka` host: a thin Java assembly of Rachana host, Analytics engine, model layer, `drishti-ai` and the Rūpaka services, with its own small UI | files (CSV, JSON Lines, Arrow, Parquet), JDBC, REST, a Lake; and Drishti as a data source when present | a users file or OIDC; roles reader, author, admin |
| **C. Static** | a built site from `rachana build`: frozen answers, no backend | none at view time | none |
| **D. By agents** | the SAJHA tool kit over the same functions | as A or B | the agent's token |

A and B are **one code base**: the Rūpaka services depend only on named ports (section 3.5). Form A binds the ports to the kernel;
form B binds them to the host's own adapters. Form C is Rachana's existing static build and needs nothing from Rūpaka at view time.

### 3.4 Repositories

| Repository | Holds | Pinned to |
|---|---|---|
| `drishti-rupaka` (this one, new) | Rūpaka services, the `rupaka` module package, the standalone host and its UI, the migrator, the benchmark, its docs | a framework tag (the kernel API range), like the Banking and Genomics applications |
| `drishti-rachana` | analytic profile (spec, lowering, conformance), Studio canvas, passage reader and Describe, design linter, recipes, evaluation tiers | its own release |
| `drishti-elements` | `drishti-designer` generalised so any host model can feed its panes; theme tokens complete for every visual | its own release |
| `drishti-engines` / Analytics (new product in i10) | model-query port, pivot, functions, standing queries, Arrow | its own release |
| `drishti-ai` (new product in i10) | providers, guards, MCP client, tool packs, evaluation harness | its own release |
| `drishti` (framework) | the kernel, packs, governance, workspaces, subscriptions, alerts; **no BI code** after i10 | the release train |
| `drishti-platform` (index) | `platform.yaml` lists the new repositories and the pins | `main` |

### 3.5 The ports

Rūpaka's services are written against ports, so the module form and the standalone form share all code.

| Port | Meaning | Module binding | Standalone binding |
|---|---|---|---|
| `ModelPort` (new) | list models and fields visible to a principal; describe; answer a model query | kernel model layer and Analytics | host model layer (files and JDBC tables with implicit models) |
| `DataPort` (new) | open a table or a virtual table as Arrow for a principal | kernel tables, Lake, connectors | file, JDBC, REST, Lake adapters |
| `IdentityPort` (new) | the principal, roles, permissions, groups, row-rule attributes | kernel identity and entitlements | users file or OIDC |
| `StorePort` (new) | the board store, grants, audit, personal data root | `${rupaka.data}` under the Drishti data folder | the same layout under the host's data folder |
| `AiPort` | the `drishti-ai` face | `drishti-ai` jar | `drishti-ai` jar |
| `LinkPort` | where a row's `ref` opens | the kernel's link resolver | configured per kind |

The module form must pass the ports through the **published kernel API** only: Rūpaka as a module needs no `kernel-internals:`
allowance (section 3.3 of `docs/architecture/KERNEL_AND_MODULES.md`). If it needs a kernel surface that does not exist, that surface is
added to the kernel API before the API 1.0 freeze, in the same release (section 22).

### 3.6 A request's path, end to end

```mermaid
sequenceDiagram
  participant B as Browser (rachana-view)
  participant R as Rūpaka API
  participant G as Grants and rights
  participant A as Analytics
  participant M as Model layer
  participant S as Source
  B->>R: open board (board id)
  R->>G: may this principal read the board? which data scopes?
  G-->>R: yes, governed data as the reader, personal data only if granted
  R-->>B: the Sutra (compiled in the browser or by the server)
  B->>R: Data Protocol request: panel P, controls, window
  R->>A: model query + plan (principal, as-of, window)
  A->>M: rows as the reader may see them (row rules, masks)
  M->>S: push-down aggregate or scan
  S-->>A: Arrow batches (mapped, zero copy where local)
  A-->>R: aggregated answer + estimate + partial mark
  R-->>B: Arrow window, question time, caps honestly marked
```

---

## 4. One BI product: Sutra as the one dialect

### 4.1 The decision

A BI dashboard is a Sutra. The BI report YAML (`config/rupaka/reports/*.report.yaml`, parsed by `ReportParser`) folds into Sutra as an
**analytic profile**: a visual with *wells over a model* becomes a panel that the Rachana compiler lowers to one model query plus an
ordinary panel of the same kind. A second grammar means a second checker, painter, designer, AI prompt, document set and benchmark, and
fragments (the "GenUI fragments on dashboards") only exist in Sutra. Today there are only two shipped report files plus test corpora and
the product is not in production, so this is the cheapest moment to fold.

### 4.2 The analytic profile

```yaml
rachana: 1.x                      # the level that carries the analytic profile; number set when the contract is written (P0)
sutra: world-economics
doc: { summary: Output, growth and prices around the world }
model: world-economics@1          # the semantic model this document reads
theme: corporate
controls:
  - { id: region, kind: select, field: economies.REGION_NAME }          # yesterday's slicer
pages:
  - id: overview
    panels:
      - { id: growth, kind: metric, wells: { value: Average growth }, span: 3 }
      - { id: by-region, kind: hbar, wells: { axis: economies.REGION_NAME, value: "GDP (USD bn)" }, top: 10, span: 9 }
      - { use: finance/trend-with-band, with: { measure: "GDP (USD bn)", by: economies.YEAR }, span: 12 }   # a library fragment
      - { id: quotes, kind: grid, rows: $.quotes, span: 12 }            # an ordinary live table beside them
data:
  quotes: { table: fx_quotes, key: [symbol], live: true }
```

Rules (a Fable contract is written before any code; conformance cases accompany it):

1. `wells:` on a panel are lowered by the compiler to **one model query** (fields, measures, filters, sort, limit) and a panel of the same
   kind. The host that offers the profile supplies the query port (`ModelPort`); Drishti Analytics answers it. A host without the engine
   refuses the profile with one problem code, as other profiles do today.
2. Report features map to what Sutra already has; only the remainder becomes new keys.

| Report feature | In Sutra |
|---|---|
| Pages, 12-column grid, phone layouts | pages (level 1.4) and the existing responsive rules |
| Slicers | `controls` |
| Report, page and visual filters | `where` at three levels |
| Selections, cross-filter | state and events (the roadmap's linked-and-live UI work) |
| Bookmarks | named states |
| Drill-through, tooltip pages | page arguments and overlays |
| Themes | Rachana `theme` (token sets from Elements) |
| Field parameters | the model's field parameter plus a control |
| `tests:` | `checks:` (the model layer's verified questions) |
| Boards of live tiles | a page layout of panels with `live: true` data |
| Statements (paper) and Python visuals | stay **host panel kinds** until their own decision; Python visuals become CIPs (section 9) |

3. **Additive only, invisible unless used.** The standing compatibility regime holds: the corpus that exists is byte-identical.
4. **Aggregation stays on the server** through measures. `RGK-114` stays: no aggregate over a figure that a contract does not call additive.
5. A **migrator** turns each `*.report.yaml` into a Sutra (section 21). Proof: both painters side by side on the shipped reports and the
   test corpora, figures identical; then switch; then remove the report painter, parser and grammar from the kernel.

### 4.3 What a board is

| Concept | Definition |
|---|---|
| Board | A kept Sutra with its brief, its CIPs, its grants and its history. The one word for what users call a dashboard, a report or a wall |
| Page | A page of a Sutra |
| Tile | A panel placed on the 12-column grid |
| Fragment | A reusable block from a library, with its `doc:` block, usable by name |
| Recipe | A page of named slots (KPI strip, trend, breakdown, detail) with tested spacing, filled from the model |

The lifecycle is GenUI's (`GenUiBoards`): **ephemeral, kept, proposal, approved (four eyes)**. A composed board is the author's private
draft until a second person approves it for publication. A token can compose and keep; it never approves.

---

## 5. One designer: Rachana Studio with the BI canvas

### 5.1 What changes

Rachana Studio (`drishti-rachana/js/packages/rachana-studio`) is today a modest designer: a fragment palette, a live preview, a checked
source, a parameter form and a diff. BI Studio (in the Drishti console, on Elements' `drishti-designer`) has the real drag-and-drop:
drag a field and the best visual appears, wells, a Format pane, filters, a canvas with snapping, two-way YAML, a Check with `A11Y`,
`LAYOUT` and `PERF` rules, undo and redo. The two already sit on the same Elements kit. The design moves BI Studio's panes into Rachana
Studio, generalised so any host model can feed them, and deletes BI Studio.

### 5.2 Layout

Studio has the panes of today's BI Studio, now writing Sutra:

| Pane | Function |
|---|---|
| **Fields** | the Offer for this person: models, tables, personal tables, fields and measures, with descriptions and synonyms; search; drag source |
| **Canvas** | the 12-column grid with snapping; drop a field to get the best visual (`VisualFit` logic, moved); drop a fragment to get its parameter form |
| **Wells and Format** | per-panel wells, aggregation, sort, top N, number formats, colour, axis; schema-driven from the panel kind |
| **Filters** | three levels; controls and their defaults |
| **Plan** | the Design Brief as a readable outline (pages, panels, what feeds each) for boards started from a passage |
| **Questions** | open questions and inferred choices from the brief pipeline, each with candidates |
| **Passage** | the markdown brief beside the dashboard (section 6) |
| **Functions and Code** | the function palette and CIP editor (sections 8, 9) |
| **Advanced** | the raw Sutra, two-way with the canvas: comments and key order kept; last good draft kept on a mistake |
| **Check** | one verdict list: compiler `RCH`, GenUI rules `RGK`, model-query checks, design lint |

Three layouts (designer on the left, side by side with preview, terminal-dense) are all shipped. The default for a new board is the one the
owner picks from mock-ups (open question Q7). New user-facing screens follow the standing rule: two or three mock-ups, the owner picks,
then build.

### 5.3 Rules for the designer

* **Everything from the UI.** Every operation (create a board, bind a field, add a function, insert a CIP, share, upload) has a UI path.
  Raw Sutra is behind **Advanced** and is optional.
* **No bespoke UI code.** Studio and every Rūpaka screen are built from Elements libraries and Sutras; where Elements lacks something, the
  library is extended (generic first, domain second). A guard test rejects a stand-alone chart or grid implementation.
* **One check.** The canvas, the passage path and agents all call the same checker and the same design linter.
* **Direct manipulation beats chat.** Chat edits ("make the second chart a line") become a diff on the brief or on one panel, shown and
  undoable, and repeated word edits become controls where they fit (a field parameter, a top-N control).
* **Density and themes.** Comfortable, compact, terminal; light, dark, high contrast and corporate. A theme change redraws every panel (the
  BI visuals today do not redraw on a theme change: that disappears with the BI painters).

### 5.4 The design linter (new, in Rachana)

One rule set, each rule with a code and, where certain, a fix: headline figures first; a set maximum number of panels a page; a pie over 12
slices; an unordered line axis; a metric with no format; a table over 20 columns; overlapping panels; low contrast; missing titles or
alt text; a non-additive measure sized as area. Model taste differs from tested design guidance, so the rules are deterministic and the model
only words the explanation.

---

## 6. From passage to board

### 6.1 Three doors, one document

| Door | For | Works by |
|---|---|---|
| **Canvas** | anyone | drag and drop (section 5) |
| **Passage** | anyone who can write | a markdown brief beside the dashboard; headings become pages and sections, paragraphs become panels |
| **Sutra** (Advanced) | experts, reviewers, agents | the YAML |

Canvas and Sutra round-trip exactly. A passage composes to a Sutra; a Sutra cannot be an exact inverse of free prose, so the link is kept at
paragraph and panel grain (6.4).

### 6.2 The pipeline

```mermaid
flowchart LR
  P[Passage .md] --> R1[Reader: strict form]
  P --> R2[Reader: free prose, model as planner]
  W[Workbook mock-up] --> R3[Reader: workbook]
  Q[Question] --> R4[Reader: question]
  R1 --> DB[Design Brief]
  R2 --> DB
  R3 --> DB
  R4 --> DB
  OFFER[Offer: names the person may see] --> BIND[Binder]
  DB --> BIND --> BP[Binding Plan] --> COMP[Composer] --> S[Sutra]
  S --> CHK[Check: RCH, RGK, model-query checks, design lint]
  CHK -->|machine fixes, then at most 3 model rounds| COMP
  CHK --> PREV[Preview + plan + open questions] --> CONF[Person confirms] --> BOARD[Board draft]
```

The reader, brief, binder, composer and checker are the **mock-up kit's** pipeline (a designed side track, "Start from a mock-up",
workbook to Sutra). A passage is one more *reader*; a new input format is a new reader and never a change to anything after the brief.

### 6.3 The two strengths of a passage

**Strict form (no model).** Headings give pages (`#`) and sections (`##`). A list line names what to show in a small fixed phrasing:

```markdown
# Overview
## Headline
- card: Average growth
## By region
- bar: GDP (USD bn) by Region, top 10
- fragment finance/trend-with-band: GDP (USD bn) by Year
- filter: Region
```

Names are matched exactly or by declared synonym against the Offer. What does not match becomes an **open question** for the person, never
a guess. Strict form is deterministic, byte-stable and needs no AI: it is a release bar.

**Free prose (model as planner).** "Show how the world economy is doing: the headline growth figure, GDP by region with the largest first,
a ten-year trend, and let me filter by income group." The model receives the Offer and returns a **Design Brief**: pages, sections, and per
panel an intent (`want`: headline, ranking, trend, share, distribution, relation, detail, map, ...), offered ids for measures, fields and
optionally a fragment, filters, a size hint. Every id must be one that was offered; an id outside the Offer is dropped and reported.

### 6.4 The Design Brief and the Offer (contract to be fixed in P0)

| Item | Content |
|---|---|
| Offer | per person: the models, tables, fields, measures (type, unit, description, synonyms, additive mark, default date), library fragments with their `doc:` blocks, verified questions, approved functions by name. Masked columns and tables the person may not open are **absent** |
| Design Brief 2 | pages; sections; per panel `want`, measure ids, field ids, optional fragment id, filters, size hint; the paragraph that produced it and that paragraph's digest; flags `inferred` per choice |
| Binding Plan | the binder's result: each brief id bound to a model field or fragment parameter, or an open question with candidates |
| Open question | a choice the person must make: two candidate tables, a missing measure ("no measure for margin"), an unmatched name |

Two bars, as in the mock-up kit: **zero bindings outside the Offer** and **zero silent inferred bindings**. Anything the model chose is marked
*inferred* on the canvas until confirmed.

### 6.5 The AI steps

| Step | By | Notes |
|---|---|---|
| 1 Retrieve | deterministic ranker (text and data shape) | no embedding service needed |
| 2 Plan | model, structured output against the brief's JSON Schema, ids enumerated where the provider supports it, otherwise validated and dropped | reasoning is allowed in a free-text field first and discarded (strict formats reduce reasoning quality) |
| 3 Bind and compose | code | no model |
| 4 Check | compiler, GenUI rules, model-query checks, design lint | verdicts are sharper and cheaper than a critic model |
| 5 Repair | machine fixes first; then at most three model rounds, given the problems | |
| 6 Floor | a partial dashboard with open questions, or a plain table; never nothing and never a guess | |

The brief is shown as a readable plan **before** composing; the person may edit the plan. Ambiguity (two candidate tables or measures)
becomes a question with the candidates, as GenUI Ask's `ask` outcome does today.

### 6.6 Round trip, stated honestly

* Canvas to Sutra and back is exact.
* Each composed panel records the paragraph that made it and its digest, in the existing `doc:` block (no key outside `doc`; exact field
  fixed in the contract).
* Editing a paragraph re-composes only its panels. Panels changed by hand on the canvas are left alone and shown as "changed on the
  canvas" beside the paragraph, with *keep mine* or *take the passage*.
* **Describe** writes a paragraph from a panel by fixed sentence templates ("A bar chart of GDP (USD bn) by Region, largest ten"). The strict
  form of that paragraph composes back to the same panel: this pair is exact and is a conformance test. A model may reword it, flagged.
* The passage can be shown on the dashboard as `prose` panels, so text and figures read as one document.

### 6.7 No passage, no model

With no passage and no model: drop a file and get a grid, up to four headline figures and one chart from the data's shape; or pick a
**recipe** and fill its slots. Both are deterministic.

### 6.8 Sequence: a passage to a board

```mermaid
sequenceDiagram
  participant U as User
  participant S as Studio
  participant R as Rūpaka API
  participant O as Offer builder
  participant AI as drishti-ai
  participant C as Checker
  U->>S: writes a passage, presses Plan
  S->>R: POST brief/plan (passage)
  R->>O: build Offer for this principal
  O-->>R: names, types, descriptions, fragments
  alt strict form or AI off
    R->>R: parse strict form
  else free prose and AI on
    R->>AI: Offer + passage (masked) -> Design Brief schema
    AI-->>R: Design Brief (offered ids only)
  end
  R-->>S: plan + open questions
  U->>S: edits plan, answers questions, presses Compose
  S->>R: POST brief/compose
  R->>R: bind, compose Sutra
  R->>C: check
  C-->>R: verdicts (machine fixes applied)
  R-->>S: draft board + preview (inferred marks)
  U->>S: confirms, tweaks on canvas
```

---

## 7. Server-side compute and very large data

### 7.1 The rule

Servers compute, the browser draws. **Never "everything in JavaScript".** No Rūpaka screen holds a table and aggregates it in the browser.
A browser holds, at most, a window of a server answer and what it needs to draw it.

### 7.2 What runs where

| Job | Where |
|---|---|
| Aggregation, grouping, totals and subtotals (one `GROUP BY GROUPING SETS` per fact), ratios, percentiles, distinct counts | Analytics, on the engine's function states (`AggFunction`: start, add, merge, finish) |
| Joins, row rules, masks, layers, dates | the model layer, before any aggregate |
| Top N and Others, sorting, filtering | Analytics |
| Thinning of time series and scatter data to what the screen can show | Analytics, server-side (`M4Form`, `BinsForm` in `server/pivot`; extended to model queries in P1) |
| Detail rows behind a cell or mark | Analytics, windowed |
| Exports | Analytics, streamed to a file |
| Layout, drawing, interaction state, hover, selection | the browser (Elements) |
| User Python (CIP) | the server by default; the browser only under the conditions of section 9 |

### 7.3 Query path and push-down

Wells to a model query (`ModelQuery`), compiled by `MqCompiler` into a plan of declarative cell sets. Analytics chooses an execution in
order of preference:

1. **Push down to the source** when the connector can do it (`ConnectorCapabilities`): a JDBC warehouse runs the grouped SQL; a Lake table
   (Delta or Iceberg) prunes partitions and files from the filters and reads only needed columns; a mapped Arrow file is scanned in place.
2. **Pre-aggregates and the partial-state cache**: partial states are cached per cell set and merged in a fixed order (`OrderedMerge`), so
   a filter change on a large table re-reads only what changed. Standing queries (`StandingQueries`, BI live tables) keep hot boards
   current incrementally.
3. **Scan in the engine** (DuckDB tabular provider over mapped Arrow) when push-down is not available.

A panel that would scan more than its budget returns the scan estimate first (the pivot's `PivotScaleController`, PIVOT section 8:
"scan estimate, budgets and busy protection") and asks the person, or runs on a sample marked as such, never silently.

### 7.4 Scale targets

These are the **targets**, to be confirmed by the owner at P0 (open question Q3) and then enforced by the benchmark in 7.8.

| Dimension | Target |
|---|---|
| Source size | boards over fact tables of **1 billion rows** (Lake/Delta/Iceberg or a warehouse), **100 million rows** on a single standalone host over Parquet or mapped Arrow |
| Panel result | a chart or metric panel never receives more than **2,000 marks** or **50,000 cells**; a matrix at most **10,000 visible cells** per window |
| Time series | server thinning (M4 or binning) to at most **4 points per horizontal pixel column** and never more than 4,000 points per series; the thinned line has the same envelope (min, max, first, last) as the full data |
| Detail grid | **windowed**: the browser requests windows of **1,000 rows** by cursor; a virtual grid scrolls a result of up to **10 million rows** with no more than **3 windows (3,000 rows)** in browser memory plus prefetch of one |
| Export | up to **100 million rows** streamed to a file (CSV, Parquet, Excel up to Excel's row limit), asynchronous, never held in heap |
| Interaction latency (model of 100 million rows, warm cache) | p50 ≤ **300 ms**, p95 ≤ **1.5 s** for a cross-filter on a page of up to 12 panels |
| First paint | p95 ≤ **3 s** warm; ≤ **10 s** cold on 100 million rows, panels streamed as each answer arrives |
| Browser memory | ≤ **200 MB** for a 12-panel board with one detail grid; no growth after 100 interactions |
| Server heap | an answer is a mapped Arrow window; no per-request copy of the source; the per-board and per-user budgets are configuration, not heap increases |
| Concurrency | ≥ **50** simultaneous viewers of one board with a shared partial-state cache, no per-viewer scan of the source for the same cell set |

### 7.5 Streamed Arrow to a virtual grid

The grid (`drishti-grid-view` in Elements) is virtual: it asks for a window and the server answers a window.

```mermaid
sequenceDiagram
  participant G as Virtual grid
  participant R as Rūpaka API
  participant A as Analytics
  G->>R: open(panel, controls) -> cursor, total estimate
  R->>A: plan, sort, filter, cursor
  A-->>R: first window as Arrow IPC
  R-->>G: window 0 (rows 0..999) + exact or estimated total + partial mark
  G->>R: window(cursor, 1000..1999) on scroll
  R-->>G: window 1 (prefetch 2 ahead of scroll direction)
  Note over G: windows beyond ±2 are dropped from memory
```

Windows are Arrow IPC over HTTP (the Data Protocol's Arrow form); external clients can use Arrow Flight (`server/flight`). Sort and
filter run on the server and reset the cursor. A cursor is bound to the principal and expires (configurable), so a cursor taken by one user
cannot be replayed by another.

### 7.6 Honest caps

A cap is never silent. Every answer carries a small envelope (the model-query answer envelope, `server/bi/mq/Envelope`; the exact fields are
confirmed in P0):

| Field | Meaning |
|---|---|
| `partial` | true when the answer is not the whole answer, with the reason: `cap`, `sample`, `timeout`, `budget`, `rows-hidden-by-rule` |
| `estimate` | the scan estimate that preceded it |
| `thinned` | method and factor, when a series was thinned |
| `asOf`, `questionTime` | the data's as-of date and when the question was answered |
| `exact` | exact or approximate (a sketch function declares its error) |

The painter shows the mark on the panel (a small badge with the reason), and the board's header lists panels that are partial. A caps
table in configuration (section 18) sets the numbers; a site may lower them.

### 7.6.1 What the browser may do with data

The browser may: sort, hover, select and highlight what it has been given; re-draw; and run a CIP (section 9) on a delivered window under a
row cap. It may not: join, aggregate a figure that is shown as a result, or fetch more than its window. A guard test greps the Studio and
console bundles for aggregation code and for direct table fetches.

### 7.7 Memory and zero copy

Mapped Arrow, one copy, one cache, shared by the kernel, modules and engines (the engine zero-copy principle). The standalone host holds no
second copy of a source. Windows are slices of mapped batches. Caches (partial states, plans, standing queries) have budgets drawn from one
memory budget; a heap failure is solved by finding the holder, never by raising the heap.

### 7.8 The scale benchmark

One document, `docs/BENCHMARK.md` of this repository (one benchmark document rule), and one harness.

| Item | Design |
|---|---|
| Data | generated from seeds (the testdata-from-seeds approach), JSONL as the standard, loaded to Lake tables and Parquet; sizes 1 M, 10 M, 100 M and 1 B fact rows; skewed and uniform keys; high-cardinality dimensions (1 M members); a 500-day daily series |
| Boards | a fixed set: a 12-panel overview, a deep matrix with nested rows, a time-series wall of 50 sparklines, a detail grid over the whole fact, a CIP board |
| Interactions | open, cross-filter, change a top N, sort a column, scroll 100 windows, drill to detail, export |
| Measures | latency p50 and p95 per interaction class; bytes to the browser; browser heap and frame time (headless browser); server heap, mapped memory, threads, source reads; cache hit rate; partial marks raised |
| Pass | every target of 7.4; no panel exceeds its cap; the answer envelope is correct; a result under a cap equals the unthinned result at the sampled points |
| Where | on a dedicated bench host, one run at a time through the shared heavy-job gate. The development machine keeps to its small-local-test rule (at most 10,000 trades or rows in routine tests); the CI tier runs the same boards at 10 K rows and checks the *shape* (caps, envelope, windows), and the 1 M to 1 B tiers run only in the benchmark job |
| Output | one table per release, appended to the benchmark document, with the host's description |

---

## 8. User analytic functions

### 8.1 Build on the pivot contract, do not invent another

The base exists: PIVOT guide section 19 ("Custom functions", `docs/guides/rupaka/PIVOT.md` in the framework). Every function, built-in or yours, is
four steps: `start` (an empty state), `add` (a columnar batch of a cell's rows: only declared inputs, already ruled and masked for the
reader), `merge` (two partial states as one) and `finish` (the figure). The **kind** says how totals are made: **mergeable** (small state,
exact merge), **sketch** (bounded state, stated error) or **holistic** (no merge; all of a cell's rows in one call up to
`holistic-max-rows`). Languages today:

| Language | Mechanism today | State |
|---|---|---|
| Formula (Rachana) | an expression of aggregates, in the same `GROUPING SETS` statement | on |
| SQL macro (DuckDB) | `CREATE MACRO`; a formula of built-ins is rewritten into states, any other is holistic | on |
| Python | a class with `start/add/merge/finish`, decorated `@function(name, kind, inputs)`; the sandboxed `pivot-fn` worker pool fed Arrow batches over a pipe | off unless `functions.python.enabled` |
| Java | an `AggFunction` implementation in a jar, SHA-256 pinned when an administrator approves it | off unless `functions.java.enabled` |

Versions, approval (by a non-author approver: `functions.approver-role`, `pivot-approver` as shipped, `FunctionApprovals`), withdrawal,
audit and the harness are as shipped. A view names a function as `fn:owner/name@version(FIELD, ...)`, so a new version never changes a saved
board's figures. Custom functions never run in an official run, report or sign-off, and never take a built-in or engine measure's name.

**Rūpaka adds no mechanism.** It carries this contract into Drishti Analytics unchanged in spirit and makes functions usable by name from
the designer.

### 8.2 One interface family

The owner's requirement is a *set interface* for user functions. The aggregation interface is the first member of a family that shares one
manifest, one harness, one sandbox and one approval path.

| Interface (kind of function) | Shape | Typical use | Status |
|---|---|---|---|
| `AggFunction` | start, add, merge, finish over a cell's rows | weighted average, custom risk-adjusted ratio | exists (`kernel/api/pivot/AggFunction`) |
| `RowFunction` | a vectorised map over a batch: columns in, one column out | calculated column, bucketing, normalisation | new |
| `WindowFunction` | an ordered, partitioned vectorised function: running totals, rolling statistics, lag and lead, ranks | time-series measures | new |
| `TableFunction` | a table in (or a model query result), a table out with a declared output schema | de-duplication, pivots of shape, simple models | new |
| `VisualTransform` | a table in, a figure-ready table out, for a named panel kind | custom binning, KDE curves, bands | new (may be folded into `TableFunction` with a purpose tag; decided in P0) |

All five declare the same manifest (new for the four non-aggregate members; the aggregate form exists):

```yaml
function: asha/wavg_return          # owner/name; version assigned on save: @1, @2, ...
interface: aggregate                # aggregate | row | window | table | visual
language: python                    # formula | sql | python | java
kind: mergeable                     # aggregate only: mergeable | sketch | holistic
inputs:  { r: float64, w: float64 } # declared columns; the function receives nothing else
outputs: { value: float64 }         # table and window: a schema
params:  { }                        # typed, with defaults, shown as a form in the designer
deterministic: true                 # required for use outside a personal board
cost:    { ns-per-row: 200, state-bytes: 64 }   # declared; checked by the harness
doc:     { use-when: ..., example: ... }        # shown in the palette and the Offer
```

### 8.3 The harness

The harness of section 19 of the pivot guide is extended per interface; a function is saved, shared or used only after its harness passes.

| Interface | Checks (in addition to the declared cost and output schema) |
|---|---|
| aggregate | as shipped: batch sizes 1, 7, 1,000, 65,536; random splits merged left-deep and balanced under five seeds; state serialised and read back; empty cell, nulls, single row, equal rows, infinities, NaN; same bits twice; tolerance 1e-12 relative |
| row | the result for a batch equals the concatenation of results for any partition of that batch; the output length equals the input length; nulls pass through as declared; same bits twice |
| window | the result is invariant to how the partitions are batched; order sensitivity is declared and verified; edges (first row, one row, ties) |
| table | the output schema is stable for empty, one-row and large inputs; row order is declared (ordered or unordered); same rows give the same table |

### 8.4 Sandboxing and approval

| Language | Sandbox | Approval |
|---|---|---|
| Python | `python -I` in an empty environment, one function version per worker, no network, no processes, no writes, no reads outside the Python installation and the SDK, import allow-list (numpy, pyarrow, scipy, pandas, polars, safe standard modules), `open`, `exec`, `eval`, `compile` not given, memory limit per worker, time limit per call. New: workers of kinds `row-fn`, `window-fn` and `table-fn` beside the existing `pivot-fn` | the author saves privately; a non-author approver approves for everyone or a group (`group:credit`) with a reason; audited |
| Java | in the server process; the jar pinned by SHA-256 | an administrator approves; module-style verification |
| Formula and SQL macro | the engine's own expression evaluator and DuckDB with the engine's limits | as for Python |

Permissions (section 10.4): `rupaka:function-author` to save, `rupaka:function-approve` for approvers (never the author), `rupaka:function-java`
for the Java route.

### 8.5 In the designer and the passage

* Approved functions appear **by name** in the palette, with their `doc:` block, parameter form and harness status, and in the **Offer**.
* The passage's free-prose planner **may pick** an approved function by name from the Offer ("use the weighted average return"). The AI **never
  writes function code silently**. A function the AI suggests as new is a *draft*, flagged, placed in the author's private scope, run through
  the harness and never auto-approved.
* A board that uses a function names its version. A withdrawn version shows "function withdrawn by ... on ...: reason" in place of a figure.
* The playground (Functions, pivot screen today) moves into Studio: write the function, paste sample rows, Check, see the harness, the state
  after each part and merge, the cost, and the function tried in a small pivot of the sample.

### 8.6 Where functions run

All five interfaces run on the server through Analytics. Aggregate functions are fed by the tabular provider (rows scanned once, each row dealt
to the cells of every level, inputs in batches of `functions.python.batch-rows`); row, window and table functions run as steps of the plan,
after the model's rows and before the panel's aggregation (row) or after (window, table), as declared. In a cluster, functions are placed
with the module part of the Analytics engine; a worker never leaves its node's sandbox.

---

## 9. Code insertion points

### 9.1 What a CIP is

A **code insertion point** is a defined place in a board where a designer inserts a **Python fragment** through the UI. The fragment is saved in
the board's definition (the Sutra) **on the server**. The designer chooses, per CIP, whether it runs in the **browser** (WebAssembly, Pyodide)
or on the **server**. The fragment is the same in both cases.

A CIP is the *inline, board-scoped use* of the function interface family of section 8. There is one mechanism: a CIP may be **promoted** to a
named, versioned function (`fn:owner/name@version`) through the same harness and approval, and a function can be used as a CIP's body.

### 9.2 The insertion points

| CIP kind | Input | Output | Used for |
|---|---|---|---|
| `column` | the panel's table (a window or a full answer) | one or more new columns | a calculated column |
| `transform` | one or more tables of the board (a panel's answer, a personal table) | a table | reshape, clean, join in memory within scope |
| `visual` | a table | a **figure spec** from the catalogue of Elements panel kinds (not arbitrary HTML or JavaScript), or an SVG sanitised by the host | a custom chart: Python visuals today |
| `control` | a table | the options of a control | a dependent drop-down |
| `narrative` | a table | text (a `prose` panel) | a computed explanation |

The insertion point is a typed slot in the Sutra (new panel key `code:` with a CIP id; the `cips:` map holds the source). Because they are
slots and not arbitrary hooks, the designer's UI can offer them (Insert code here), the checker can validate their wiring, and a reviewer can
read them.

### 9.3 One interface, both runtimes

```python
# CIP source: identical in the browser and on the server
from drishti_cip import cip, Table

@cip(kind="transform",
     inputs={"trades": {"notional": "float64", "desk": "string"}},
     params={"cap": ("float64", 1.0e9)},
     deterministic=True)
def run(ctx, trades: Table, params) -> Table:
    t = trades.filter(trades["notional"] <= params["cap"])
    return t.group_by("desk").agg(total=("notional", "sum"))
```

* `drishti_cip` (new) is a thin SDK: `Table` is an Arrow table view (pyarrow where the runtime offers it; otherwise the SDK's own Arrow
  wrapper), `ctx` gives the as-of date, a fixed seed and a logger, never a clock or a network.
* Inputs and outputs are **Arrow** in both runtimes, so a CIP moves between browser and server **unchanged**.
* `inputs` declare the columns the CIP may read. It receives only those, as the reader may see them.
* Java CIPs are **server-only** and implement the `TableFunction` or `RowFunction` interface in a pinned jar (section 8).

### 9.4 Where it runs

| Runs in | When allowed | How |
|---|---|---|
| **Browser (WASM)** | the data is **already delivered to that viewer** and is within the **row cap** (default 100,000 rows or 50 MB); the CIP is not marked `official`; the site allows it (`rupaka.cip.browser.enabled`); the user holds `calc`-class rights (`rupaka:cip-browser`) | a dedicated worker with Pyodide, as `drishti_calc-worker.js` today: no network, no credential, memory and time limits; it asks the page for data, the page fetches with the user's session; vendored runtime from the product's own origin |
| **Server** | always allowed for approved CIPs; **required** over the row cap, for any figure shown as official or risk, and for Java CIPs | a sandboxed worker (section 8.4) under the module's `heavy` resource class |

When a browser CIP would exceed its cap, the board automatically falls back to the server if the CIP is approved for it, and says so on the
panel ("computed on the server: more than 100,000 rows"); if not approved for the server, the panel shows an honest "not computed" with the
reason. A browser CIP never widens access: it sees nothing the viewer could not already see in that panel.

### 9.5 Guardrails

| Guardrail | Design |
|---|---|
| Sandbox | server: as section 8.4; browser: a dedicated worker, no network, no `postMessage` to anything but the page, no storage, no DOM; Content Security Policy on the page; the SDK offers no I/O |
| Resource limits | CPU time, wall time, memory, output rows and bytes, all per CIP from configuration; Stop ends the worker |
| Data never leaves scope | a CIP's inputs are the panel's answer or tables the board already reads; outputs go only to the same board's panels; no outbound path exists. A browser CIP's reads go through the page with the viewer's own session, so a row rule or mask applies |
| Review and approval | a CIP is **versioned with the Sutra**. It passes the function harness (determinism, schema, cost). A **private** board's CIP runs for its author. A **shared or published** board's CIP needs approval by a second person (four eyes), with the reason recorded, before it runs for others; changing the code returns it to proposal |
| Audit | save, test, submit, approve, withdraw, and every run on a shared board (who, which board, which CIP version, runtime, rows in and out, duration, outcome) are audited; never the data |
| Determinism | `deterministic: true` is required to be approved outside a personal board: no clock, no random (a seeded generator in `ctx` only), no environment reads; the harness runs it twice and compares bits |
| Official figures | a CIP never runs in an official run, report or sign-off and cannot produce a figure labelled official, as for custom functions today |
| AI | the AI may **draft** a CIP only as a flagged draft in the author's private scope; it is never auto-approved; a draft is written from names, never from data |
| Supply chain | the Python allow-list is fixed per site; the browser runtime is vendored and version-pinned (nothing from a CDN); a CIP cannot install packages |

### 9.6 Failure modes

| Failure | What the viewer sees | What is recorded |
|---|---|---|
| CIP raises an exception | the panel shows "code failed: <short message>" and the rest of the board is unaffected | audit row with the exception class and line; no data |
| Time or memory limit | "stopped at the limit", Stop offered | audit |
| Output not matching its declared schema | the panel is blank with the reason; the output is discarded | audit |
| Browser runtime not installed or blocked | the CIP runs on the server if approved, otherwise "needs the browser runtime" | health note |
| Version mismatch between browser and server results | not shown to the viewer; the conformance job compares both runtimes on the same inputs | a metric and a test failure |
| Worker pool exhausted (server) | queued with a bound; then "busy, try again" (busy protection as in the pivot) | metric |
| CIP approval withdrawn | panel shows "withdrawn by ... on ...: reason" and no figure | audit |

### 9.7 Sequence: a CIP in the browser, with fallback

```mermaid
sequenceDiagram
  participant P as Page
  participant W as CIP worker (Pyodide)
  participant R as Rūpaka API
  participant A as Analytics
  P->>R: panel data request (controls, window)
  R->>A: query as the reader
  A-->>R: Arrow window + envelope (rows n)
  R-->>P: window + CIP manifest (runtime=browser, cap, version, hash)
  alt n <= cap and CIP allowed in browser
    P->>W: run(code, window)
    W-->>P: Arrow result or error
  else over the cap
    P->>R: run CIP on the server
    R->>R: sandboxed worker runs the same code
    R-->>P: Arrow result + "computed on the server"
  end
```

---

## 10. BI out of the core: module and standalone app

### 10.1 The goal

BI leaves Drishti's core **completely**: the report format, designer, BI compute, BI AI hooks and painters. The kernel keeps only what any
product needs: data access (tables, virtual tables, Lake, connectors, live feeds), security (RBAC, row rules, masks, enforced before data
leaves), and the published APIs (Data Protocol, Arrow Flight, kernel API). In Drishti, BI arrives as an **optional module**; switched off, it
is gone everywhere.

| Leaves the kernel | Goes to |
|---|---|
| `server/bi/{report,board,ai,python}`, the BI controllers and `ItemService` | Rūpaka (`drishti-rupaka`) |
| `compute/drishti-bicompute`, `server/pivot`, the pivot parts of `kernel/drishti-engine` | Drishti Analytics (a product with its own repository and API) |
| `kernel/drishti-ai`, `config/ai`, `config/mcp` | `drishti-ai` (section 13) |
| BI console JavaScript, BI Studio, BI templates | Rachana Studio, Elements, Rūpaka's own Sutras |
| `identity/bi` (BI powers) | Rūpaka's permissions, with a mapping for existing roles |

The model layer (tables and models) is data access and **stays** reachable through the kernel and is consumed by Rūpaka through
`ModelPort`. Where it lives long term (a data-side shared layer, or a module of its own) is an i10 design decision, and the roadmap's later
"Trust" release makes it a module of its own (section 14.3).

**Guard test (new): the kernel holds no BI code.** A ratchet counts BI classes and BI strings in the kernel and must reach and stay at zero;
the architecture test that already forbids a module from importing anything outside `drishti-kernel-api` is applied to Rūpaka too.

### 10.2 Form A: the module

A `.dmod` (`rupaka-<version>.dmod`) with a `module.yaml` as in `docs/architecture/KERNEL_AND_MODULES.md` section 3.3 of the framework. The shipped manifest
(`modules/rupaka/module.yaml`) declares:

| Key | Meaning |
|---|---|
| `id: rupaka`, `domain: platform`, `origin: first-party` | the module id (rule `[a-z0-9][a-z0-9_]{0,63}`); a first-party module is verified through `first-party.yaml` |
| `licence: { feature: rupaka }` | the entitlement feature |
| `kernel`, `rachana`, `contracts`, `plugin-api`, `elements` | the ranges of the framework, Rachana, the contracts, the plugin API and Drishti Elements it runs on |
| `requires: {}` | no module is required; an application that ships boards declares `requires: rupaka` |
| `java.jars`, `java.lib`, `java.spring`, `java.packages` | `drishti-rupaka.jar`, the `rachana-brief` library (the strict passage pipeline), the auto-configuration class, the package `com.ash.drishtiplatform.rupaka` |
| `api.prefix: bi` | the HTTP surface is `/api/v1/bi/...` |
| `console.plugin` | `console/plugin.yaml`, the pages of the module |
| `kernel-internals` | `java/kernel-internals.txt`: the kernel internals the module still reaches, stamped with the kernel build the package loads on |
| `docs` | the README, Help, guide and tutorial that the conformance check C7 requires |

Module off means routes, menus, Home cards and Offer entries disappear (`404 DRS-1025`); boards stay on disk and are history that nobody can open until the module
is on again. The permissions are the `rupaka:*` names of the module's permission file.

### 10.3 Form B: the standalone application

**Built: the on-Drishti host.** `tools/rupaka.py` (`check`, `start`, `status`, `stop`) runs a thin Python host (`standalone/rupaka_host/`: config, the API client, the
server) with its own `standalone/config/rupaka.yaml`, vendored Elements under `standalone/vendor/`, and the Sutras of `standalone/dashboards/`. It holds no data and works
out no figure: it asks the Drishti server for the catalogue, model queries and the panels of a Sutra with the personal API token of a user, so the server's row rules and
masks apply to that user. The token is read from an environment variable and never from the settings file. The settings are the YAML plus `RUPAKA_*` variables, and the
host makes no write to Drishti.

**Designed, not built: the host with no Drishti.** The design below is a Java host with its own identity, data sources and stores, so that Rūpaka runs with no Drishti
at all. It is not part of this repository today; read it as the direction, and the on-Drishti host above as what runs.

The model is the GenUI sample repository: its own `config.yaml`, `docs/` (deployment, QA, IDE guides), `run-configs/` and a workspace file for
IntelliJ, PyCharm and VS Code, vendored Rachana and Elements, no CDN, pinned to a framework release.

| Aspect | Design |
|---|---|
| Server | one small **Java** host (a thin assembly of Rachana host, Analytics, model layer, `drishti-ai`, Rūpaka services, a light identity), because the engine and the services are Java. The Python faces stay as clients |
| UI | Home/gallery, Studio, Models, Data, Shared with me, Published, Admin: Sutras and Elements, as in the module form |
| Data | files (CSV, JSON Lines, Arrow, Parquet) as tables with implicit models, JDBC, REST (Data Protocol), a Lake; Drishti as a data source when present |
| Identity | a users file (demo credentials flagged as such) or OIDC; roles reader, author, admin; row rules from the model; groups from the identity provider |
| Run | `python tools/rupaka.py start` (one command tool, no shell scripts); the host never installs anything; the Python used is the owner's |
| Config | `config/rupaka.yaml`: product name, copyright, owner, host, port, data root, limits, switches. Every name on the page comes from config |
| Install | one distribution file naming the modules, as `config/distributions/<app>.yaml` does for Drishti |

### 10.4 Per-user grants: roles, permissions, entitlements

Rūpaka is granted **per user or role** like any module. Three layers, all existing mechanisms:

1. **Module entitlement** (section 19.3.1 of the modules document): which roles may use the module at all; `drishti.modules.entitlement.default` for roles with no row.
2. **Role powers**: the existing BI powers `bi`, `bi-author`, `bi-steward`, `bi-admin` (`RoleDefinition.BI_POWERS`) map onto Rūpaka's
   named permissions during migration; `author` and `approve` continue to govern writing and approving Sutras.
3. **Named module permissions** (`RoleDefinition.PERMISSIONS` is the mechanism: `var:system-baskets`, `modules:install` today). Rūpaka declares:

| Permission | Allows |
|---|---|
| `rupaka:view` | open boards shared with or published to the person |
| `rupaka:author` | create and edit boards, models-as-consumer, use fragments and approved functions |
| `rupaka:passage` | use the passage (the strict form needs no model; the AI features also need the site's AI on) |
| `rupaka:upload` | upload personal data (section 11) |
| `rupaka:share` | share boards and data (section 12); `rupaka:share-external` for sharing outside the person's group |
| `rupaka:publish` | propose a board for publication |
| `rupaka:approve` | approve a proposal (never one's own) |
| `rupaka:function-author`, `rupaka:function-approve`, `rupaka:function-java` | section 8 |
| `rupaka:cip-server`, `rupaka:cip-browser` | section 9 (browser needs the existing `calc` power too) |
| `rupaka:steward` | manage models' annotations and verified questions |
| `rupaka:admin` | switches, limits, quotas, audit export, withdraw anything |

An administrator holds every permission. In the standalone form the same names are used with roles reader (`view`), author (`view, author,
passage, upload, share`) and admin. A role may be granted a **lens** (Drishti's lens bundles) to decide which boards and models are
shown by default; lenses never grant data access.

---

## 11. Personal uploads

### 11.1 The requirement

A user uploads their own CSV, JSON (and JSON Lines) and Parquet files and uses them in BI. The data is **visible only to that user**.

### 11.2 Design

| Aspect | Design |
|---|---|
| Entry | Data screen: drop files or choose; also the board's field list ("Add my data") |
| Types | CSV (delimiter, header, quoting and encoding detected and editable), JSON (array of objects, or JSON Lines), Parquet. Archives (`.zip`, `.tar.gz`, `.gz`) of those are accepted as the loaders accept them. Excel is out of scope for v1 (open question Q8) |
| Typing | on upload, a **preview** of the first rows, inferred types, and an edit of types, names, date formats and nulls before the table is created. Type inference reads a sample of the file, never sends it anywhere |
| Storage | the **one loader path**: the file is validated, converted to the platform's standard (JSON Lines to Arrow/Parquet, as the loaders do) and written to the user's private space under `${rupaka.data}/users/<user-id>/uploads/<table>/` (section 17). The original is kept for the retention period so the person can re-type; a setting can drop it after load |
| Catalogue | a **personal table** with scope `user:<id>`, named `my.<name>`. It appears only in that user's Offer and field list, labelled "Private". It has an implicit model; the user may add measures to their own model view |
| Use | in boards and in models the user may build, **joined with governed tables the user may see**; row rules and masks of the governed side apply as always |
| Isolation | personal tables are resolved through `DataPort` with the principal; **no personal data in any shared cache**: partial-state cache, plan cache and standing-query holders are keyed by principal scope for any plan that touches a personal table; the cache keys include the owner's id, and such entries are never promoted to a shared level. A test serves two users and asserts no cross-read (section 20) |
| AI | sees **names only** (table and column names, types, no values); a column name from an upload is treated as untrusted text (quoted, length-cut) |
| Quotas | per user: **500 MB** total, **100 MB** per file, **50** tables, **5 million** rows per table (defaults; configuration; open question Q9) |
| Lifecycle | retention (default: kept until deleted; a site may set an idle expiry); the user can delete a table (files and caches removed, a tombstone audit row); account deletion removes the space; admin can **switch uploads off** site-wide or per role; admin sees counts and sizes, never contents |
| Scanning | file-type sniffing, size and decompression-bomb limits, no formula or script evaluation (a CSV cell starting with `=` is data), no external references (a Parquet or JSON file cannot fetch anything) |
| Sharing | see section 12: a board that uses personal data says so, and is **blocked at publish** (and asks at share) unless the owner shares the data explicitly or turns the figures into an extract they choose to share |

### 11.3 Sequence: upload and use

```mermaid
sequenceDiagram
  participant U as User
  participant S as Studio
  participant R as Rūpaka API
  participant L as Loader (the one path)
  participant D as ${rupaka.data}/users/<id>
  U->>S: drop sales.csv
  S->>R: POST /uploads (stream, size-capped)
  R->>R: sniff, bomb limits, quota check
  R->>D: stage file
  R-->>S: preview + inferred types
  U->>S: adjust types, name table, Create
  S->>R: POST /uploads/{id}/create
  R->>L: load staged file -> Arrow/Parquet table
  L->>D: write table + metadata
  R->>R: register personal table my.sales (scope user)
  R-->>S: table ready, appears in the Fields pane as Private
```

---

## 12. Sharing

### 12.1 The requirement

A user may share a **BI board** or a **GenUI board** with other users, and may share their **uploaded data**. All sharing is managed from the UI:
a share dialog (who, view or edit, data included or not, expiry), a **Shared with me** list, revoke at any time, and audit.

### 12.2 What exists and what is new

Today `identity/collab/Share` and `server/collab/ShareService` record a **note** sent about an entity (the share never copies data in). The
GenUI board lifecycle exists (`GenUiBoards`). The **grant** (a standing right on a board, a table or a function) is **new**: a small store
`GrantStore` beside the board store, reusing the collaboration inbox and notification path (`InboxService`, `Notifier`) to tell the person.
It does not duplicate shares: a share is the message; a grant is the right.

### 12.3 The model

| Concept | Definition |
|---|---|
| Resource | a board, a personal table, a function, a model view |
| Grantee | a user, a group, or a role; in the standalone form, a user or group from the identity provider |
| Right | `view`, `edit` (change the board), `reshare` (grant others; off by default) |
| Data inclusion | for a board using **governed** data: nothing to include; each viewer sees what **they** may see (row rules and masks apply to the viewer). For a board using **personal** data: *Data included: no* (default; panels over personal tables show "the owner's private data is not shared with you"), *yes, live* (viewer reads the owner's table through the owner's grant, read-only), or *yes, as a snapshot* (an extract table is created, owned by the owner, shared to the grantees) |
| Expiry | optional; checked at every read, not by a sweeper only |
| State | active, expired, revoked |

### 12.4 The rules

1. **A shared board shows each viewer only what that viewer may see of governed data.** The board never carries data; it carries a definition.
2. **Personal data travels only when the owner shares it explicitly**, as a grant on the table, visible in the dialog.
3. The dialog lists every dataset the board uses with its owner and scope (governed, personal, shared-with-me), so nobody shares a board by accident
   that leans on private data.
4. **Revoke** takes effect on the next request: grants are checked at every Data Protocol call, not once at open. Cursors and windows opened
   under a revoked grant stop. Extract snapshots created for a grantee are not deleted by revocation unless the owner chooses to delete them
   (the dialog says so).
5. **Editing rights** let a grantee change the board's draft; publication still goes through proposal and approval by someone who is not the
   author. A grantee with `edit` never gains rights on the data.
6. **Publishing** (making a board visible to a wide audience or embedding it) follows the existing four-eyes path; a board that uses personal data
   cannot be published, only shared, unless the data has been turned into an owner-shared extract and approved.
7. A grantee needs the module entitlement and `rupaka:view`; a share to someone without it is held and the sender is told.
8. **Functions and CIPs**: sharing a board does not approve its CIPs for others; a CIP on a shared board that is not approved shows "needs approval"
   to viewers (section 9.5).
9. **GenUI boards**: a kept GenUI board is a Sutra; it is shared through the same dialog and grants. A GenUI board's data are the sources it names,
   read as the viewer.

### 12.5 UI

| Screen | Content |
|---|---|
| Share dialog | people and groups (directory search through `DirectoryService`), view or edit, reshare, the dataset list with its inclusion choice, expiry, an optional note (sent through the notice path), Copy link (a link opens only for a grantee) |
| Shared with me | boards and data granted to the person, by owner, with right, expiry and where it came from; remove myself |
| Shared by me | what I have granted, to whom; revoke (one click), change right, extend or shorten expiry |
| Admin | all grants (for stewards and compliance), switch sharing off or limit it to groups, `rupaka:share-external` policy |

### 12.6 Audit

Grant created, changed, revoked, expired; board or table opened under a grant (aggregated per day per grantee, with exact rows kept for
compliance holds); personal data shared; export from a shared board. Audit carries ids and rights, never data, passages or model words. The
compliance power can read any grant, and the collaboration record's holds apply.

---

## 13. Drishti AI as its own product

### 13.1 Why

AI is used by Rūpaka, by the GenUI kit, and by Drishti itself. Today it lives in the kernel (`kernel/drishti-ai`, about 6.7K lines in the
survey's count, about 10.7K with its configuration and MCP parts; `config/ai`, `config/mcp`). The owner asks for it as a platform product
beside Rachana, Elements and Lake, **an early i10 wave**, a mechanical move that unblocks Rūpaka and the GenUI kit.

### 13.2 What the product holds

| Part | Contents (existing class where there is one) |
|---|---|
| Providers and models registry | `LlmProvider`, `LlmModel`, `LlmRegistry`, `LlmCatalog`, providers: OpenAI-compatible, Anthropic, Azure OpenAI, Bedrock, Gemini, Cohere, Ollama, mock (`*Provider`); the sajha-style abstractions |
| Gateway and policy | `LlmGateway`, `LlmPolicy`, `DefaultLlmPolicy` (roles, rate, cost cap, one request in flight), `PromptMasker`, `CallTally`, `Capability`, `Usage` |
| Prompts and guards | the names-only Offer builder interface, the refusals, prompt cards with a hash; the response contracts (typed schemas with enumerated ids). Rūpaka and the GenUI kit contribute their prompts; the guards are shared |
| MCP client and tool packs | `McpClient`, `McpGateway`, `McpRegistry`, `StreamableHttpMcpClient`; Drishti's tools as packs for external agents (sajha itself stays its own project) |
| Evaluation harness | the record and replay harness of `drishti-rachana/eval`, with the tier structure of section 20.3 |
| Faces | Java (the host services) and Python (the SAJHA kit and embedding) |
| Config | `config/ai/*.yaml` and `config/mcp/*.yaml` move with it; each provider has its own file; secrets are never printed |

### 13.3 Rules

* **Optional by rule.** No AI configured means no AI routes, no AI buttons and no AI calls; Rūpaka is complete without it.
* **One abstraction.** No provider code lives in Rūpaka. A local model is any OpenAI-compatible endpoint or Ollama.
* **Shape of a call.** Control flow only: the Offer in, a typed brief or patch out. The call carries masked names and the prompt card's hash. The
  policy decides who may call, how often and at what cost cap.
* **Audit.** Model, rounds, tokens and cost, and the prompt card's hash. Never the passage's words, the model's words or a row.
* **Injection.** Text in a passage, file or column name is data: quoted, length-cut, and the response contract leaves the model nothing to return
  but offered ids.

### 13.4 Packaging and the seam

`drishti-ai` is a Maven artifact set (`drishti-ai-core`, the providers) with a Python package; Drishti depends on it as a library or a module;
Rūpaka depends on the `AiPort`. A new `drishti-ai` repository is added to `platform.yaml` in install order before Rūpaka. The move is mechanical
(classes keep their behaviour); the first release adds nothing but packaging, a version and the contract tests.

---

## 14. The semantic layer and the data sources

### 14.1 One layer

The one layer is today's **tables and models** (`compute/drishti-tables`, `server/bi/{model,mq}`): virtual tables over any connector, models
with relationships, measures, perspectives, display names, descriptions, row rules and masks, the model query and read-only Drishti SQL with
`MEASURE()`. Rūpaka adds no second metric store.

### 14.2 What Rūpaka adds to a model (data the checker validates)

| Addition | Used by |
|---|---|
| Synonyms per field and measure | the strict-form matcher and the Offer |
| An **additive mark** per measure (needed already by `RGK-114`) | the linter and the AI guard |
| Units, a default date, example questions | the Offer, the recipes |
| **Verified questions**: a question, its accepted model query, checked on every release of the model | regression and the prose benchmark |
| A **coverage report**: for a passage or a question set, which intents the model can answer and which it cannot ("no measure for margin"), with proposals from the model helper, each with its own Accept | the loop that improves the model |

With plain files each file is a table with an implicit model; a helper proposes measures, relationships and descriptions from names and types;
nothing is accepted silently. Import and export of models in the vendor-neutral semantic interchange YAML (OSI, renamed Apache Ossie in 2026) is a later, small item.

### 14.3 What depends on the model layer, and the i13 question

The roadmap makes the model layer its own module, and adds verified questions, in a later "Trust" release (i13 as numbered before the owner's
2026-12-09 decision; the renumbering is Fable's to confirm). Rūpaka needs three things from it:

| Need | Can i10 stub it? | Recommendation |
|---|---|---|
| `ModelPort` as a stable seam (list, describe, answer) | no: it is the seam the module and standalone forms share | **Pull forward** into i10, as part of the API 1.0 freeze; the implementation stays where it is |
| Model annotations (synonyms, additive mark, units, default date) | yes, as data files beside the model with the checker rules | **Pull forward the data and checker**; not the extraction of the module |
| Verified questions and their runner | partly: a file of verified questions and a runner inside Rūpaka's benchmark | **Stub in i10** (Rūpaka-owned runner, same file format); the model module adopts the format in the later release |
| Extraction of the model layer as its own module | not needed | **Leave to the later release**, provided `ModelPort` is frozen so nothing moves twice |

### 14.4 Data sources

| Source in a Sutra | Computed by | Live |
|---|---|---|
| A file (CSV, JSON Lines, Arrow, Parquet) or inline rows | the embedded Analytics engine for model queries; Rachana's own kernel for plain panel expressions | re-read on change |
| A Data Protocol table (JDBC, REST, any app's endpoint) | that host | keyed patches over SSE or WebSocket (level 1.5) |
| A model query | Drishti Analytics on the engine API: mapped Arrow, zero copy, one cache | standing queries (BI live tables) |
| A governed Drishti table, virtual table, Lake table, engine measure | Drishti, as the reader | as today; Arrow Flight for data out |
| A personal table | the engine under the owner's scope (section 11) | no |

A **static build** (form C) shows frozen answers for each panel's default state, stamped with the date. An interaction that needs a new query
says "needs a server" instead of computing in the browser. A board can mix static and live panels; each panel shows its question time.

---

## 15. Security and trust boundaries

### 15.1 Trust boundaries

```mermaid
flowchart LR
  subgraph T0[Untrusted: browser and passages]
    BR[Browser]
    PASS[Passage, file names, column names]
    CIPB[CIP in WASM worker]
  end
  subgraph T1[Rūpaka server: trusted, principal-bound]
    API[API, grants, board store]
    BRIEF[Brief pipeline]
  end
  subgraph T2[Sandboxes]
    PYW[Python workers: no network, no writes]
    JAVA[Java plug-ins: pinned, approved]
  end
  subgraph T3[External]
    LLM[Model provider]
    SRC[Sources]
  end
  BR -->|session, CSRF same-origin| API
  PASS -->|quoted, cut| BRIEF
  BRIEF -->|names only| LLM
  API --> PYW
  API --> JAVA
  API -->|as the reader| SRC
  CIPB -.->|via the page, viewer's session| API
```

### 15.2 Rules

| Concern | Rule |
|---|---|
| Identity | every call is the **reader's own**: row rules and masks are applied in the model layer before any join, for every panel, export and embedded view. Two readers of one board see their own rows |
| The Offer is per person | a table, field, fragment or function the person may not see is absent, as if unknown, for the field list, the passage binder and the model alike |
| Generated is private until reviewed | a composed board is its author's draft; a second person sees it only after proposal and approval by someone else. A token can compose and keep, never approve |
| No code in a Sutra | strict Content Security Policy, links only from the data's `ref`, images only from the site; the GenUI host rules (`GenUiHostRules`, `GenUiLinkRules`) stay. CIPs are slots, with their own sandbox, not scripts in the page |
| Personal data | scope `user:<id>`, never in a shared cache, never in a grant unless the owner says so (sections 11, 12) |
| AI | names in, ids out; masked columns absent; an administrator may switch on an *aggregates* mode for written summaries only; one request in flight; rate and cost caps |
| Secrets | in the site's own files or a vault; never printed, logged or put in a page |
| Sessions | signed, HttpOnly, SameSite cookies in the standalone form; CSRF: same-origin on every write; sign-in token signed and time-limited; OIDC optional |
| Tokens | embed tokens (`EmbedTokenService`) and API tokens carry scopes; a token never grants more than its user |
| Tenancy and isolation | nothing per user in a global or in a cache shared by sessions; leaks are release blockers; a two-user isolation test is a gate |
| Uploads | section 11.2: sniffing, limits, no evaluation, no external references |
| Audit | compose, confirm, publish, read, share, grant, revoke, upload, delete, function and CIP lifecycle: ids, rights, hashes; never a passage's words, a model's words or a row |
| Supply chain | everything vendored with a `VENDOR.md`; no CDN; Pyodide installed on demand and pinned |
| Failure | a refused module is absent; a CIP that fails fails alone |

### 15.3 Threats considered

| Threat | Control |
|---|---|
| A prompt-injection in a column name or a passage | text is data; response contract limits output to offered ids; the checker rejects the rest |
| A confident wrong dashboard | names only; the two zero bars; questions over guesses; plan shown first; inferred marks; four eyes; the benchmark's worst-failure counter |
| A shared board that leaks private data | the dialog lists datasets; blocked at publish; grants are checked on every call |
| CIP exfiltration | no network; scope-limited inputs; outputs only to the same board; browser worker has no credential |
| A user reading another's personal table | principal-keyed resolution and caches; isolation tests; owner id in every key |
| A cursor replay | cursors are bound to the principal and expire |
| Resource exhaustion | scan estimates, budgets, busy protection, worker limits, per-user quotas |

---

## 16. API surface

Aligned with API 1.0 (kernel Java API, Python SDK, published HTTP surface, now including the Analytics API; one verdict at the freeze). Rūpaka
publishes under its module namespace, `/api/v1/rupaka/...` in the module form and the same paths at the root in the standalone form. All
paths are **new** unless stated; the surfaces they replace are under `/api/v1/bi` today (`docs/guides/API_REFERENCE.md` sections 3, 10, 11).

| Group | Representative routes | Notes |
|---|---|---|
| Boards | `GET/POST /boards`, `GET/PUT/DELETE /boards/{id}`, `GET /boards/{id}/sutra`, `POST /boards/{id}/check`, `POST /boards/{id}/propose`, `POST /boards/{id}/approve` | a board's Sutra, brief, CIPs; the lifecycle of section 4.3; ETag and version for edits |
| Brief (passage) | `POST /brief/plan`, `POST /brief/compose`, `POST /brief/describe`, `POST /brief/patch` | needs AI only for free prose; strict form works without it |
| Data (Data Protocol) | `POST /rdp/data` (JSON or Arrow), `POST /rdp/window`, `GET /rdp/stream` (live keyed patches) | the Rachana Data Protocol, extended with the model-query request and windows |
| Model | `GET /models`, `GET /models/{id}/fields`, `POST /mq` (model query), `POST /mq/estimate`, `GET /models/{id}/coverage` | `ModelPort`; existing MQ routes move here |
| Offer | `GET /offer` | names the person may see; the same list the binder and the model receive |
| Functions | `GET/POST /functions`, `POST /functions/{id}/test`, `POST /functions/{id}/submit`, `POST /functions/{id}/approve`, `POST /functions/{id}/withdraw` | the pivot function lifecycle, widened to the interface family |
| CIPs | `GET/PUT /boards/{id}/cips/{cip}`, `POST /boards/{id}/cips/{cip}/test`, `POST .../run` (server runtime), `POST .../approve` | |
| Uploads | `POST /uploads`, `POST /uploads/{id}/create`, `GET /my/tables`, `DELETE /my/tables/{name}`, `GET /my/quota` | section 11 |
| Sharing | `GET/POST /grants`, `PATCH/DELETE /grants/{id}`, `GET /shared/with-me`, `GET /shared/by-me` | section 12 |
| Gallery and recipes | `GET /gallery`, `GET /recipes`, `GET /fragments` | |
| Export | `POST /export` (async job), `GET /export/{id}` | streamed, never held in heap |
| Admin | `GET/PUT /admin/settings`, `GET /admin/quotas`, `GET /admin/audit` | |
| Data out | Arrow Flight / Flight SQL (existing `server/flight`) | external clients |
| MCP | the SAJHA tool kit: `plan_dashboard`, `describe_model`, `check_sutra`, `publish_ui` and the existing tools, over the same functions | `drishti-ai` tool packs |

**API discipline.** The surfaces are versioned with the API 1.0 freeze; a MAJOR change without a MAJOR bump fails the gate (japicmp for the Java
API, a `.d.ts` diff, a manifest-schema diff). Every refusal has a stable problem code. The OpenAPI document is generated and checked.

---

## 17. Storage layout

All under one configurable root, `${rupaka.data}` (module form: a folder under the Drishti data folder; standalone: the host's data folder).
Nothing is written outside it, nothing hidden, and the resolved paths are shown in Admin.

```
${rupaka.data}/
  boards/<board-id>/
    board.sutra.yaml            the Sutra (the one definition)
    board.brief.md              the passage, when there is one
    cips/<cip-id>@<n>.py        CIP sources, by version (also referenced in the Sutra's cips map)
    history/<n>.sutra.yaml      versions kept for undo, compare and approval
    meta.json                   owner, state, proposal and approval records, hashes
  functions/<owner>/<name>/@<n>/{function.yaml, body.py|body.jar|body.sql}
  grants/                       grants and expiries (file store or the identity database)
  users/<user-id>/
    uploads/<table>/            staged original, table (Arrow/Parquet), metadata, type edits
    drafts/                     unsent drafts
  gallery/                      showcase boards with their passages
  exports/<job-id>/             streamed exports with a time-to-live
  cache/                        only non-personal caches; personal ones are keyed in memory by principal and never written here
  audit/                        the audit chain files, when the standalone form is not using a database
```

| Rule | Design |
|---|---|
| Format | YAML for definitions, Arrow or Parquet for tables, JSON Lines as the data standard in loaders |
| Database | the standalone form's default is SQLite for the grant and audit stores (single node), Postgres for the long term; **no migrations**, two complete schema files, database configuration in its own YAML (the database rules) |
| Module form | boards may also live in the kernel's content store; the choice is one switch, with the same layout |
| Backup | the root is the unit of backup; a board folder is self-describing |
| Cluster | one writer per board (a singleton by board id); readers on any node; the grant store is shared |
| No hidden files | visible names only |

---

## 18. Configuration

One document, `docs/CONFIGURATION.md`, generated and checked, also visible in Admin (the one configuration document rule). A configuration key
never has a literal default in code that the document does not list. Paths are absolute or anchored (`${rupaka.data}`, `${lake.root}`,
`${module.dir}`); a bare relative path is rejected by a guard.

```yaml
# config/rupaka.yaml (standalone) or config/modules/rupaka.yaml (module)
rupaka:
  product: { name: Drishti Rūpaka, owner: ..., copyright: ... }      # the one source of every branded word
  data: { root: ${rupaka.data} }
  scale:
    result-cap-marks: 2000
    result-cap-cells: 50000
    series-max-points: 4000
    window-rows: 1000
    detail-max-rows: 10000000
    export-max-rows: 100000000
    scan-budget: { ask-above-rows: 200000000, timeout-seconds: 60 }
  ai: { enabled: false, provider: none }          # absent or none = every AI feature off
  passage: { free-prose: true, strict-form: true, max-repair-rounds: 3, max-passage-words: 800 }
  functions: { python: { enabled: false }, java: { enabled: false }, approver-role: rupaka-approver }
  cip:
    browser: { enabled: false, row-cap: 100000, byte-cap: 52428800, runtime: pyodide }
    server:  { enabled: false, workers: 4, memory-mb: 512, seconds: 30, output-rows: 1000000 }
  uploads: { enabled: true, user-quota-mb: 500, file-mb: 100, tables: 50, rows-per-table: 5000000, idle-expiry-days: 0 }
  sharing: { enabled: true, external: false, default-expiry-days: 0, reshare: false }
  publish: { four-eyes: true }
  cache: { partial-state-mb: 1024, plan-entries: 5000 }
  themes: { default: corporate, density: comfortable }
```

Everything defaults to **off or conservative**: AI off, custom code off, uploads on with quotas, sharing on within the site. Each engine and
feature has its own switch and Admin page (engine switches; mnemonic switches). A feature that is off is **gone** everywhere: routes, menus,
Offer entries, docs links. Secrets are never in these files. Config in the standalone form can be overridden by environment variables named
from the key.

---

## 19. Observability

| Signal | Design |
|---|---|
| Metrics (`rupaka_*`) | per interaction class latency histograms; panels per board; partial answers by reason; cache hit rates (partial state, plan); scan bytes and rows; push-down ratio; windows served; CIP runs by runtime and outcome, worker queue depth; function harness results; AI calls, rounds, tokens, cost; uploads, quota use; grants; refusals by code. Exposed through the kernel's metrics (`BiMetrics` pattern) or the host's |
| Board trace | one trace per board render: each panel's question, plan, push-down, rows scanned, bytes returned, time, cache, caps; shown in Studio as "Why is this slow" and kept for admins. It never carries values |
| Question time | every panel shows when its question was answered and the data's as-of date |
| Audit | section 15.2: a hash-chained record, exportable; the collaboration hold applies |
| Health | module health notes (module runtime): engine reachable, CIP workers up, Pyodide installed, AI configured, quotas; alerts through the existing alert path (`data-feed-failed`-style) |
| Logs | structured; no values, no passages, no secrets; the AI call logs the prompt card hash |
| Capacity | the module's declared resources (`resources:`) feed the capacity planner; admission control (`Admission`) protects the engine |

---

## 20. Testing strategy

The rules: one lane, targeted tests; one shared test server per lane for every test kind; no duplicated or redundant tests; integration kept
minimal; small local data (at most 10,000 rows locally; big runs only in the benchmark job on the bench host); tests use temporary folders.

### 20.1 Layers

| Layer | What |
|---|---|
| Unit | profile lowering, strict-form parser, binder, composer, linter rules, function harness per interface, grant evaluator, quota and upload sniffing |
| Conformance (Rachana corpus) | analytic-profile cases (text and expected model query), byte-stable across the Java, JavaScript and Python compilers; Describe then strict-form round trip |
| Contract | `ModelPort`, `DataPort`, `IdentityPort`, `StorePort`, `AiPort` contract suites run against both bindings (kernel and standalone) so the two forms cannot drift |
| Side-by-side migration proof | section 21.2 |
| Isolation | two users, one server: personal tables, caches, cursors, grants, CIP workers, AI context (section 20.2) |
| Browser | page walk and layout checks (the existing browser-test lane, one server, parallel workers), snapshots of about 30 gallery boards, theme change redraw, window scrolling, CIP in WASM, share dialog |
| Security | injection corpus in passages and column names, CSP, upload bombs, sandbox escape attempts for Python, Java jar pin mismatch, revoke races |
| Scale | the benchmark (7.8); a CI shape tier at 10 K rows |
| AI-off | every strict-form corpus passage composes three ways (no model; a model that answers wrongly; a model that returns rubbish) and gives the same Sutra bytes |
| Architecture | no BI code in the kernel (ratchet to zero); no second checker, painter, canvas, provider, harness; no bespoke UI code; no unprefixed static assets; no bare relative paths; no literal brand names; files at most 2,500 lines |

### 20.2 Isolation test

Two principals, A and B, on one server and one data folder: A uploads a table; B must not see its name in the Offer, resolve it, read it
through a shared board without a grant, hit a cached answer of it (checked by timing and by a cache-key audit), reuse A's cursor, or see A's
CIP output. After a revoke, the next call by B fails. The test repeats with B holding every role except admin.

### 20.3 Evaluation: prose to dashboard

Extend `drishti-rachana/eval` (tasks, fixtures, mock model, record and replay offline); never a second harness.

| Tier | Tasks (target) | Example |
|---|---|---|
| T1 one panel | 80 | "GDP by region, largest first" |
| T2 one page | 60 | headline figures, a trend, a breakdown, two filters |
| T3 a whole dashboard from a passage of 150 to 400 words | 40 | three pages with fragments and a live table |
| T4 edits in words | 30 | "make the second chart a line; filter to South Asia" |
| T5 ambiguous | 25 | two tables fit; the right answer is a question |
| T6 cannot be answered | 25 | no such measure; a total of a ratio; the right answer is a decline |
| T7 strict form, no model | 40 | composes with the null model, byte-stable |
| T8 custom code (new) | 20 | an approved function picked by name; a CIP draft is flagged and private |

Each task carries several accepted answers. Measured per model and prompt-card version: first-try validity, validity after machine fixes and
within three rounds; binding accuracy; data equivalence; intent coverage; design lint findings; rounds, tokens, time and cost. **Release bars:
zero bindings outside the Offer; zero silent inferred bindings; design lint errors zero.** A prompt-card change that lowers held-out first-try
validity by more than 2 points does not ship. A confident wrong dashboard on T5 or T6 is counted separately as the worst failure. Three model
classes run (a strong hosted model, a mid model, and a **local model**) plus the no-model baseline on T7. About 30 gallery boards are rated by two
people against a rubric from the dashboard design-pattern literature, twice a year and before a release that changes the composer.

### 20.4 Drill and gates

A Fable gate ends every milestone; a pre-drill review precedes every drill; the drill is the one full run, with proofs by resume (failed and
changed tests) afterwards. Planned: two drills for i10 (section 22).

---

## 21. Migration from today's BI

### 21.1 What is migrated

| Item | How |
|---|---|
| `*.report.yaml` (shipped: two; plus test corpora) | the **migrator** (new, in Rūpaka): a report becomes a Sutra with the analytic profile; unmappable features are listed, never dropped silently |
| BI boards (live tiles) | become Sutra page layouts with `live: true` data |
| Saved BI state: bookmarks, subscriptions, saved views | bookmarks become named states; subscriptions and shares are re-pointed (the board id changes only in the registry mapping) |
| BI roles (`bi`, `bi-author`, `bi-steward`, `bi-admin`) | mapped to `rupaka:view`, `author` (+`passage`, `upload`, `share`), `steward`, `admin`; a mapping table is shown to the administrator for confirmation |
| BI Python measures and visuals | measures become model measures on the function contract; Python visuals become `visual` CIPs, approved by the standard path |
| BI AI hooks (`bi-draft`, `bi-ask`, ...) | retired; their good parts live in the brief pipeline |
| Statements (paper) | stay a host panel kind until their own decision |
| BI APIs under `/api/v1/bi` | kept for one release with a deprecation notice (the deprecation-over-one-release rule), then removed at the API 1.0 freeze |

### 21.2 The side-by-side proof

For every shipped report and every test corpus report: the old painter and the new one render the same state side by side; every panel's
figures, totals, sort and top N are compared (equal, or an explained difference listed); visual regression snapshots at the three densities;
the proof's output is one table. Only after it passes: switch, then delete the report parser, validator, painter and BI Studio in the **same
release**.

### 21.3 Order

1. Contract and conformance cases (profile). 2. Compiler lowering in Rachana. 3. Migrator and the proof. 4. Studio canvas. 5. Switch.
6. Delete. There is no dual machinery between steps 5 and 6: the report path is read-only and then gone.

---

## 22. i10 waves and dependencies

The owner decided (2026-12-09): **i10 = Drishti Analytics + Rūpaka + API 1.0 together**, with `drishti-ai` split out of the kernel as an early
wave. The roadmap's capability split waves (W05 to W08), the API 1.0 freeze and the Analytics extraction come with it. The sizes below are rough
relative weights for Fable's sizing at opening, not hour estimates; Fable re-sizes each wave when it opens.

| Wave | Content | Depends on | Large? |
|---|---|---|---|
| **A0 Design (P0)** | contracts: analytic profile, Design Brief 2, strict-form passage, paragraph and panel link, design-lint rules, CIP contract, function interface family manifests, grants, personal data, `ModelPort` and friends, API 1.0 inventory; mock-ups A/B/C for the owner; 60 seed tasks; the request to the capability split about the `bi` seam; scale targets confirmed | owner decisions of section 24 | no |
| **A1 `drishti-ai` split** | mechanical move of `kernel/drishti-ai`, `config/ai`, `config/mcp`; new repository and version; contract tests; `platform.yaml` | A0 | medium |
| **B1 Capability split and API 1.0 inventory** | W05 to W07 seams: entitlements, collaboration, links, cluster; lake access; module host; **plus** `ModelPort`, `DataPort`, `IdentityPort`, `StorePort` in the kernel API | A0 | large |
| **B2 Analytics** | pivot, BI compute, OLAP, calc out of the kernel straight onto the engine API (no double move); function interface family (aggregate first, then row, window, table); thinning, windows, estimate, envelope; side-by-side proof for pivot | B1 | large |
| **C1 Profile and migrator** | analytic profile in the Rachana compiler and conformance; migrator; side-by-side proof for reports | A0, B2 | large |
| **C2 Studio canvas** | BI Studio's panes into Rachana Studio on generalised `drishti-designer`; fields, wells, format, filters, fragments, two-way with Sutra; design linter | C1 (profile), Elements release | large |
| **C3 Passage** | strict form, free-prose planner, plan view, questions, Describe, round trip, recipes; evaluation tiers T1 to T7; reuses the mock-up kit's reader, brief, binder, composer | A1, C1, the mock-up kit's T0 to T3 | large |
| **D1 Rūpaka module** | the `.dmod`, permissions, entitlement and role mapping, Home and menus, board store, lifecycle, the kernel's BI deleted, the guard test at zero | B1, B2, C1, C2 | large |
| **D2 Personal data and sharing** | uploads, personal tables, isolation tests, grants, share dialog, shared lists, audit | D1 | medium |
| **D3 CIP** | `drishti_cip` SDK, browser runtime on the Calc worker, server runtime, approval, audit, designer panes | B2 (functions), D1 | medium |
| **E1 Standalone host** | the thin assembly, users file and OIDC, distribution file, UI, docs, run-configs, IDE launchers, release process | D1, D2, D3 | medium |
| **E2 Scale benchmark and hardening** | the benchmark job on the bench host, fixes, caps tuned, gallery of about 30 boards, docs and tutorials, accessibility pass | all | large |
| **E3 API 1.0 freeze** | one verdict across kernel Java API, Python SDK, HTTP surface including Rūpaka's | all | gate |

Drills: **two**. Drill 1 after waves A1 to C2 (split, Analytics, profile, canvas, migrator proven); Drill 2 after D1 to E2 (module, uploads,
sharing, CIP, standalone, benchmark). Builders: up to five or six at once, with disjoint files; heavy jobs through the shared gate; code-only
during drills. Model routing follows the token-economy rule: Sonnet for routine work, Opus only after Sonnet fails, Fable at named gates.

### 22.1 What depends on the model layer

See section 14.3: pull forward the `ModelPort` seam and the annotations; stub verified questions; leave the model module's extraction to the later
release. If the owner prefers not to pull anything forward, Rūpaka runs on the existing model layer through `ModelPort` with annotations
held in Rūpaka's own file; the passage's accuracy tiers then wait for the later release.

### 22.2 Critical path

`A0 → B1 → B2 → C1 → C2 → D1 → D3/D2 → E1 → E2 → E3`, with A1 and C3 beside it.

---

## 23. Risks

| Risk | Why it matters | Mitigation |
|---|---|---|
| i10 is very large (owner's call) | three big products and a freeze in one release | waves with Fable gates and two drills; Analytics goes straight onto the engine API so nothing moves twice; the dependency order above |
| The fold meets report features Sutra cannot say (statements, tooltip pages, field parameters, conditional formats, Python visuals) | a long tail could stall deletion | contract first with a feature-by-feature table; statements stay host kinds; the side-by-side proof decides |
| A plausible but wrong dashboard from prose | worst failure for a risk audience | names only; the two zero bars; questions instead of guesses; plan first; inferred marks; four eyes; T5/T6 |
| Local models too weak for free prose | on-premises sites are a target | strict form needs no model; the planner's job is small; the local tier is measured and published |
| Scale targets missed | the owner's stated requirement | benchmark from the first wave of Analytics; caps are honest; push-down first; targets are re-stated, not hidden |
| User code as an attack surface | Python and Java in a BI tool | one sandbox, harness, approval and audit; browser worker with no credential; CIPs off by default |
| Personal data leaks between users | session isolation is a release blocker | principal-keyed caches; isolation test in every lane that touches caches; grants checked per call |
| Browser and server CIP results differ | trust in a board | a conformance job runs both runtimes on the same inputs; mismatch is a test failure |
| Pyodide availability and size | install on demand, large download | vendored, pinned, optional; the server runtime is the fallback |
| Standalone cost without customers | a second distribution | a thin assembly of the same jars; harden when someone runs it |
| Two forms drift | the module and standalone differ | one code base against ports; contract suites run on both bindings |
| Scope creep toward a Power BI replica | endless | non-goals (1.4) |
| A third stack by accident | the motto | guard tests; each wave deletes what it replaces in the same release |
| Token and model cost | economy rule | deterministic steps do most of the work; one planning call and at most three repairs; caps from policy |

---

## 24. Open questions and assumptions for the owner

The owner's recorded requirements are binding and are taken as given. The items below are **assumed** in this document and need a decision
(or confirmation) at the opening of i10. Each is marked where it appears.

| # | Question or assumption | Assumed here |
|---|---|---|
| Q1 | **Name and id**: the product is "Drishti Rūpaka", the module id `rupaka`, the repository `drishti-rupaka`. **Decided by the owner (2026-12-09): one module `rupaka` for both BI and GenBI**; no separate GenBI module or site switch: who may generate boards from a passage is the per-user permission `rupaka:passage` | **decided** |
| Q2 | **Server language of the standalone host**: Java (a thin assembly of the Java capability jars), with Python as clients | Java |
| Q3 | **Scale targets** of section 7.4 (1 B rows on a Lake or warehouse, 100 M on a single host, 2,000 marks, 1,000-row windows, p95 1.5 s warm, 200 MB browser) | proposed; owner to confirm or restate |
| Q4 | **CIP defaults**: browser row cap 100,000 rows / 50 MB; browser CIPs for non-official, non-risk figures only; CIPs off by default; approval by a second person before a shared board's CIP runs for others | as the owner's 12-09 note proposed, to be confirmed |
| Q5 | **Function interface family**: add row, window and table (and visual transform, possibly folded into table) beside aggregate | yes |
| Q6 | **Where the model layer lives** (a data-side shared layer or inside Analytics) and whether `ModelPort` and the annotations are pulled forward from the later Trust release | pull the seam and annotations forward (section 14.3) |
| Q7 | **Designer layout default** (three layouts shipped; mock-ups A/B/C; which is the default for new boards) | the proposal's B (side by side) |
| Q8 | **Upload formats**: CSV, JSON, JSON Lines, Parquet, and archives of those; Excel not in v1 | no Excel |
| Q9 | **Upload quotas**: 500 MB per user, 100 MB per file, 50 tables, 5 M rows per table; retention until deleted | proposed |
| Q10 | **Sharing a board that uses personal data**: blocked at publish; at share, the owner chooses *not included*, *live* or *snapshot*; whether *live* is allowed at all | all three offered, *live* default off |
| Q11 | **External sharing** (outside the person's group or the site): off by default | off |
| Q12 | **Storage of boards in the module form**: Rūpaka's own data root, or the kernel's content store | own root, one switch |
| Q13 | **Old BI API**: kept for one release under a deprecation notice, then removed at the freeze | yes |
| Q14 | **Standalone identity**: users file plus OIDC; roles reader, author, admin | yes |
| Q15 | **Python in the standalone host**: the owner's Python only; Pyodide installed on demand (no automatic installs); the CIP server runtime needs a Python on the host, absent means CIPs are off | yes |
| Q16 | **Interchange**: import and export of models in the vendor-neutral semantic YAML, later and small | later |
| Q17 | **GenUI Ask** keeps its own loop until the benchmark shows the brief path is at least as good, then folds | yes |
| Q18 | **Licence and distribution** of the standalone product (the repository's licence is the one already copied in) | as the LICENSE file |
| Q19 | **i10 drills**: two | two |
| Q20 | **Roadmap renumbering** after i10 absorbs Analytics (later releases move up by one): Fable to confirm | Fable to confirm |

---

## 25. Product and literature survey: summary

A fuller survey (about 30 products and about 40 papers) was written for the owner on 2026-12-09. Vendor claims were not independently
verified; the benchmark of section 20.3 is the evidence this design relies on. The lessons that shape this design:

### 25.1 Products

| Group | Examples | What they teach |
|---|---|---|
| Drag-and-drop BI with AI | Power BI with Copilot, Tableau, Looker, Qlik, ThoughtSpot, Sigma, Amazon Quick, Databricks AI/BI, Metabase, Superset | AI that works sits on a curated semantic model; the AI's output must be a native editable object, ideally after a visible plan; text-file dashboards (PBIR/TMDL, TML, LookML, JSON) make agents useful authors; ThoughtSpot's search tokens are a constrained intermediate form, close to our brief |
| Warehouse-native | Snowflake Cortex Analyst, Databricks Genie | **verified-query repositories** with regression runs as ground truth; metric views as open YAML |
| Notebook and "BI as code" | Hex, Evidence, Quarto, Observable, Rill, Lightdash, Cube, dbt, Malloy | prose and markdown with query blocks is a mainstream way to author a report; semantic layers as code; coding agents write YAML well |
| Dashboards as JSON | Grafana | the best example of a text dashboard that round-trips with a canvas; live by nature |
| Generative UI | Google A2UI, Vercel json-render, Thesys C1 | convergence on a **closed catalogue plus a validated declarative spec, streamed**: the shape of Sutra, fragments and Elements |
| Door for agents | MCP everywhere | the SAJHA kit is Rūpaka's door |

**Gaps nobody fills well** (Rūpaka's opening): a prose to a *whole* dashboard with a true round trip between prose, a text grammar and a canvas;
on-premises and local-model operation; a product complete with the AI switched off; live tiles inside a generated dashboard; user code under
explicit sandbox and approval; per-user private data with sharing under governed rules; any independent evidence of accuracy or layout quality.

### 25.2 Literature: twelve findings

1. A constrained declarative target beats free code for validity, speed and cost (LIDA, Chat2VIS, nvBench lineage, the Vega-Lite results).
2. Constrain the *form*, but give the model room to think before the final structured answer (grammar-constrained decoding; the formatting-versus-reasoning study).
3. Decompose: intent, then metric and field binding, then chart, then layout (ChartGPT, DashChat, NL2Dashboard).
4. Ground in a metric catalogue, never raw SQL (BIRD and Spider 2.0 show raw text-to-SQL at 21 to 40 percent on hard tasks; semantic representations raise accuracy sharply).
5. A semantic layer helps only for what it models: say "not in the catalogue", never guess.
6. Ambiguity is normal and must be shown to the person (nvBench 2.0: several valid answers).
7. People iterate by direct manipulation, not only by chat (DirectGPT; DynaVis; Data Formulator).
8. Model taste differs from tested design guidance: lint deterministically (DracoGPT).
9. Evaluation needs several channels: validity, data equivalence, rendering, human rating (VisEval, DashArena).
10. Check-and-repair loops help; a compiler's verdicts are cheaper and sharper than a critic model.
11. Keep data out of the model's path: names in, names out (Raiven).
12. A dashboard is a different problem from a chart; dashboard-level benchmarks only appeared in 2026.

These map to the design as follows: findings 1 to 3 to the brief pipeline (section 6); 4 and 5 to the model layer and the coverage report
(section 14); 6 to the questions pane; 7 to the canvas (section 5); 8 to the design linter; 9 to the tiers (section 20.3); 10 to the check and
repair loop; 11 to the control and data flow split (section 3.2); 12 to the whole-dashboard tiers T3 to T6.

**Position.** Drishti is ahead of commercial tools on the safety model (names only, the reader's own rights, four eyes) and level with the
research direction (brief plus compiler). It is behind on the one thing people see first: a single polished place where you write or drag and a
fine dashboard appears. Rūpaka is that place.
