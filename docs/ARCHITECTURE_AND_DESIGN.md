<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Drishti Rūpaka: architecture and design

Rūpaka (Sanskrit: a form, a shape) is the business-intelligence product of the Drishti platform: **write it, drag it, or describe it, and get one
dashboard document that is checked, live and explainable.** This page says how it is built. What a person does with it is in the
[guide](../modules/rupaka/docs/guide.md); how to install it is in the [deployment guide](DEPLOYMENT_GUIDE.md). Where this page and the code differ, the
code and `modules/rupaka/module.yaml` are right.

## Contents

1. [Principles](#1-principles)
2. [Parts](#2-parts)
3. [One document: the Sutra](#3-one-document-the-sutra)
4. [How a page is answered](#4-how-a-page-is-answered)
5. [The two forms](#5-the-two-forms)
6. [Permissions](#6-permissions)
7. [HTTP surface](#7-http-surface)
8. [Trust boundaries](#8-trust-boundaries)

## 1. Principles

| Principle | What it means here |
|---|---|
| One way per job | One dashboard grammar (the Sutra), one painter (Drishti Elements' Sutra painter), one analytic function contract (the pivot function contract), one AI layer (`drishti-ai`) |
| The server computes, the browser draws | Every figure is computed on the server. The browser lays out, draws and holds a window of an answer; it never adds up a figure |
| Names in, names out | The strict passage reads only the names the person may see. What a model is told is set by the AI policy (`drishti.rupaka.ai.values`) |
| Optional externals | With no model provider configured, the AI features are off and everything else works |
| Capped, and said so | A row limit that leaves rows out is reported on the panel, never applied quietly |
| Not a valuation engine | Rūpaka shows supplied data and aggregates it. It does not price |

It is not a visual data-preparation tool, a pricing tool, a federated SQL engine or an unrestricted notebook. Python is run only at defined points:
Python visuals, Python measures and Python tables, on the platform's compute workers.

## 2. Parts

Rūpaka is a thin layer over the platform. The platform owns data access and compute; the module owns reports, boards, the designer, governance, themes and the
BI AI features.

| Part | Owned by | Where |
|---|---|---|
| Tables, virtual tables, models, row rules, masks, the model query | the framework | the framework's `drishti-tables` and BI model layer |
| Pivot and BI compute, analytic functions, compute workers | the framework | pivot and compute packages of the framework |
| Workspaces, items, versions, approval records | the framework's identity store | read and written by the module through `identity.items` |
| Reports, boards, statements, exports, alerts on reports | the module | `modules/rupaka/java`, packages `report`, `board`, `dist`, `alerts` |
| Governance: history, diff, lineage, impact, expected-value tests, bundles, promotion | the module | `BiGovController`, `gov` |
| The canvas of Rachana Studio, drop-a-field suggestions, the passage | the module (the Studio is Rachana's) | package `report` (`Studio*`), package `passage` |
| Python visuals and measures | the module, on the platform's workers | package `python` |
| AI hooks | the module, on `drishti-ai` | package `ai` |
| Themes | the module | package `theme`, `modules/rupaka/rupaka/themes` |
| Console pages | the module's console part | `console-plugin/rupaka`, `modules/rupaka/console` |
| Report-file migration | the module | package `report.migrate` (command line) |

```mermaid
flowchart LR
  B[Browser: console pages, Studio canvas, Elements painter] --> C[Drishti Console]
  C --> M[rupaka module: /api/v1/bi]
  H[Standalone host] --> M
  M --> R[Rachana: compiler, ViewModel]
  M --> P[Framework: models, pivot, workers, identity items]
  P --> D[Sources: Lake, tables, connectors, live feeds]
  M -. optional .-> A[drishti-ai]
```

## 3. One document: the Sutra

A board is a **Sutra**, the Rachana screen description, with the analytic profile. A report written as the older report
YAML is converted to a Sutra: by the canvas when it is opened (nothing is written until it is saved, and it is saved as a new item), or by
`MigrateReportCli`, which refuses in words (`MIG-101` to `MIG-106`) what it cannot express. The [guide](../modules/rupaka/docs/guide.md#what-a-migrated-report-shows) lists
what changes.

Visuals that the Sutra grammar has no kind for are **host kinds** declared in `META-INF/drishti/host-kinds.yaml` (`rupaka.tile`, `rupaka.python`,
`rupaka.vega-lite`, `rupaka.entity-view`, `rupaka.decomposition`, the Perspective grid, pivot and chart, `rupaka.image`); the page registers a painter for each.

The canvas, the passage and the Sutra text edit the **same text**. An edit patches only the lines it touches, so comments, key order and line endings stay.
The passage is strict: one line per panel, bound against the names on offer by the `rachana-brief` library, which travels inside the module. A name that
matches nothing or two things is a question, never a guess.

## 4. How a page is answered

1. The page sends its state: the controls (slicers, field parameters, selections) and the panels it wants.
2. The server asks each panel's question of the model **as the reader**, with their row rules and masks, the report's filters and the page's selections.
3. Rachana binds the answers into one ViewModel (`POST /api/v1/bi/reports/{id}/pages/{page}/view`); a panel that cannot be answered says why in words and the
   others are drawn. Nothing is kept between calls.
4. Drishti Elements paints the ViewModel. The page does no arithmetic.

A report on a live table is a set of live queries over one event stream per person; `drishti.model.mq.max-subscriptions-per-user` caps them. Row limits per
kind of visual are `drishti.rupaka.report.*`; the engine's own limits apply beneath them. Settings are listed in the framework's configuration reference.

## 5. The two forms

**Module** (`rupaka-<version>.dmod`). `module.yaml` declares the id, the licence feature `rupaka`, the framework, Rachana and Elements ranges, the Java jars
and packages, the API prefix `bi`, the console plug-in, and `kernel-internals`, the list of framework internals the module reaches (stamped with the kernel build
the package loads on). No module is required; an application that ships boards declares `requires: rupaka`. With the module off (not installed, not licensed or
switched off in **Admin → Modules**), its routes, pages, menus and Offer entries are gone (`404 DRS-1025`) and a Sutra that uses the analytic profile answers
`RCH-2060`. Stored items stay. Pivots, models, model queries, runs, live tables and virtual tables are the platform's and keep working.

**Standalone host** (on-Drishti). `tools/rupaka.py` (`check`, `start`, `status`, `stop`) runs a thin Python process (`standalone/rupaka_host/`) that reads a
Drishti server **only through the published API**, with the personal API token of one user, so that user's row rules and masks apply. It serves the Sutras of a
folder with vendored Elements, holds no data, works out no figure and writes nothing to Drishti. The token is read from an environment variable; a settings file
that holds one is refused. It needs the module on in that server. The [README](../README.md#standalone-host-on-drishti-mode) has the commands.

## 6. Permissions

The permissions map onto the platform's BI powers (`META-INF/drishti/permissions.yaml`). A person who lacks one gets `404` and the menu leaves the page out.

| Permission | Power | Allows |
|---|---|---|
| `rupaka:open` | `bi` | open Rūpaka and published content |
| `rupaka:author` | `bi-author` | make and change reports and boards, publish |
| `rupaka:passage` | `bi-author` | describe a board in words |
| `rupaka:steward` | `bi-steward` | certify, decide approvals |
| `rupaka:admin` | `bi-admin` | Rūpaka settings, every workspace |

Who may use the module at all is the platform's module entitlement per role. Where a workspace needs a review, a change is proposed and a steward decides.

## 7. HTTP surface

Everything is under `/api/v1/bi`.

| Route group | What it does |
|---|---|
| `/me`, `/home`, `/catalogue`, `/settings`, `/workspaces`, `/items/{id}` | workspaces, items, publish, propose, endorse, favourites, versions |
| `/items/{id}/history`, `diff`, `review`, `lineage`, `impact`, `dependants`, `tests`; `/bundle`, `/imports` | governance, bundle export and import with rollback |
| `/reports` | validate, format, query, page view, live, Python visuals, statements |
| `/boards` | boards |
| `/studio` | check, preview, suggest, open, passage, visuals, format schemas |
| `/sutra/ask`, `/sutra/values` | a Sutra's panels and control values as the caller |
| `/themes`, `/python`, `/ai` | themes, Python checks and runs, the AI hooks |

The read-only `POST` routes a read-scope token may call are declared in `META-INF/drishti/token-scopes.yaml`.

## 8. Trust boundaries

- Every query runs as the person looking: the model's row rules, masks and perspectives apply to pages, exports, drill-through and the standalone host.
- A masked or hidden field is not on offer to the passage.
- The AI hooks need `drishti.ai.enabled` as well as `drishti.rupaka.ai.*`; values reach a model only as the AI policy allows.
- Python runs on compute workers, never inside the server process.
