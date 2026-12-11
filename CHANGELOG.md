<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Changelog

## Unreleased (i10b)

- **The production host function for a lowered Sutra query (G4-6).** `rupaka.report.LoweredHost` (`query(lowered, dataset, panel, slots, props)` and `ask(MqService, MqBound, dataset, lowered, panel, slots, props)`) fills a lowered query and asks the model layer as the bound reader: it splits a `classify`'d table by the model's kind, moves a filter on a measure to `having`, fills the control, selection, drill-through, drill-down and field-parameter slots, orders a query with no `sort` by the `order` word (a date axis ascending; `rank` the first measure descending; `none` no order; a Sutra below 1.7 keeps the first measure descending), gives the default limit of the panel's kind, and returns the rows with their marks (masked, warnings, no access, data as-of, cut, highlight rows). The fold harness calls it; its test copy (`hostQuery`, `hostOrder`, `hostLimit`) is gone. `fold-equivalence.tsv` recorded again on the framework with the top-N-inside-having fix: no `F-` row.
- **The report migrator writes the one way to link panels (Rachana language level 1.7, GL1).** It writes `rachana: 1.7`; a visual's `interacts: false` is `interact: none`; a page's `interactions` matrix is `interact: { to: { <target>: <mode> } }` on each source panel (a visual that took no part drops its row); a report whose visuals linked writes `interact: filter` at the top (linking is opt-in at 1.7; a host kind that reads the model joins with `interact: { as: filter }`, as it did at 1.6); a report with no `selection` word writes `selection: single` (the old default, kept). The golden table of the migration and the side-by-side proof are unchanged in meaning (the proof's table equals the previous run's, finding for finding); `FoldCompare` reads the matrix and `interacts` from the panels' `interact`. Needs Rachana 1.8.0 (language 1.7).
- **The migrator and the proof follow the G4 fold at Rachana language 1.7.** A page-scoped slicer becomes a control with `page: <its page id>` (a report-scoped one has none); an old host-kind visual that selected in the old path (a group other than static, entity and board, with field wells) writes `interact: { by: [<its field wells>] }` (at most eight fields, a note `MIG-007` for the rest), and one that only took a selection (an entity view, a tile, a decomposition) writes none: it takes by default (Rachana SPEC 2.15.6). The proof's host stand-in (`FoldCompare.hostOrder` / `hostQuery`) applies the lowered query's `order` word (`rank` or `none`), and the proof compares the default limit by kind (`F-QUERY-LIMIT-DEFAULT`: chart, table, distribution, Perspective and Python rows, from the same properties and groups as `VisualQueries`). `fold-equivalence.tsv` re-recorded: the findings `F-QUERY-ORDER` (26), `F-SLOT-CONTROL-SCOPE` (42) and the entity view's `F-SLOT-SELECTION` (2) are gone; what remains is the model query's top-N inside a measure filter (`F-EXEC-ROWS`, `F-EXEC-SLICER-ROWS`, Banking `pnl-vs-exposure`), fixed in the framework branch `i10b/mq-top-having`, which the proof does not run yet. The golden is re-recorded (`MIG-007` on two reports).
- **The side-by-side proof of the fold (W8a step 2).** `ReportFoldEquivalenceTest` reads each of the 39 report files by the old path (the report parser and `VisualQueries`) and, migrated, by the new one (Rachana's analytic profile and its lowering to model queries), and compares the panels (set, order, kind, title, place, carried options), the controls and the plan of every data panel (fields, measures, filters, top-N, order, dates, and the controls, marks, drill-down and drill-through that reach it); for the reports whose model loads in the in-memory sample lake it also runs both queries as six readers, with and without a slicer choice, and compares the tables (2,868 runs). The table `bi/migrator/fold-equivalence.tsv` says per report whether the two are equal, which documented differences (the owner's decisions) it has and which findings. `FoldCompareControlsTest` changes a migrated Sutra by hand and expects the comparison to see it. The findings are gaps of the new path, not of the migrator (default order by kind, a page-scoped control with no page, marks from entity views, a top-N ranked outside a measure filter); they are listed in the test's comment for the design decision before the switch-over.

- **The host works out the time rules (G4-5).** `LoweredHost.query(..., Time)` and `ask(..., Time)` resolve a lowered query's `as-of` rule (a date, `aligned`, `last-business-day` or a relative name) and its `dates` through `AsOfRule.day`, the one resolver the report path uses (`AsOfRule.apply` now calls it too): the reader's dates, else the Sutra's, else the current business date; a window of two dates is read as it is; a day the rule gives is the query's window of that day. `Time` carries the current business date, the calendar, the aligned-date function and the reader's dates; with no clock a rule is refused in words. The fold proof compares the dates each side asks and has a feature-coverage check (every feature of a report whose tables are not run is exercised by a run report, or listed with what would cover it) and the counterparty twin check.

- **The report migrator follows the owner's eleven decisions of 2026-12-11.** Panel order is the report file's order; a phone span is the full width (12 columns, note `MIG-003`); a place off the 12-column grid snaps to the nearest cell (note `MIG-003`); the palette `default` is not written (the host's series tokens), `colour-blind` is the Okabe-Ito colour list, any other name is a named theme; a range slicer's note says what a range control does not carry (`MIG-006`); a host kind's typed option that is missing is refused in words (`MIG-106`). The golden covers 39 report files (12 clean, 27 with notes, none refused): the framework's `pnl-vs-exposure` sample is retired (it reads a v1 dataset; the Banking copy migrates), and the board fixtures now come from this module. Nothing in the framework build uses a migrated Sutra: run `MigrateReportCli --out DIR FILE...` when you want one.

## 0.9.0 (2026-12-11): the first release, on Drishti framework `v2.9.11.i_10a`

- **The report migrator (W8a, the fold, step 1)**: `com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator` turns a report file into a Sutra of language level 1.6 that uses the `analytic` profile (C3 rules M1 to M9; pure, byte-stable; notes `MIG-001` to `MIG-008` never refuse; refusals `MIG-101` to `MIG-105` give no Sutra). Command: `MigrateReportCli [--out DIR] [--check] FILE...`. The visual types the profile does not interpret are the host kinds `rupaka.tile`, `rupaka.python`, `rupaka.vega-lite`, `rupaka.entity-view`, `rupaka.decomposition`, `rupaka.perspective-grid`, `rupaka.perspective-pivot`, `rupaka.perspective-chart`, `rupaka.live-chart` and `rupaka.image` (`META-INF/drishti/host-kinds.yaml`). Tests: `ReportMigratorTest` (a case per rule and refusal) and `ReportMigratorGoldenTest` (every report file of the Drishti and Banking repositories compiles with no problem; table `bi/migrator/golden-results.tsv`). The old grammar stays until the painter proof.

- **Version 0.9.0 (i10a)**, pre-1.0: the `version:` of `modules/rupaka/module.yaml` (and the distribution file). The module carries its README, Help, guide and tutorial (conformance C7: `modules/rupaka/docs/`).
- Documents: `docs/DEPLOYMENT_GUIDE.md` (the module form; the standalone application is not runnable yet), `docs/QA_GUIDE.md`, `docs/IDE_GUIDE.md`, `docs/WINDOWS_DEPLOYMENT_0.9.0.md`; IDE launchers in `run-configs/` and `drishti-rupaka.code-workspace`.
- Packing: `python3 tools/app.py build | pack | install` makes `rupaka-<version>.dmod` against the exact framework revision (as Banking does), with the kernel-internals
  allowance `modules/rupaka/java/kernel-internals.txt` kept true by `RupakaReachTest`.
- The module declares its pages as format-2 routes (`modules/rupaka/console/plugin.yaml`): catalogue, workspace, runs, workspaces, designer, environments.
- The `reportModels` bean is `rupakaReportModels` (it clashed with the platform facade bean of the same name).
- Re-homed here: the access-profile test of a report visual (`BiReportApiTest`), and the two console tests that read only this folder's scripts
  (`console-plugin/rupaka/tests`).

### Wave W6: the move out of the framework

- The BI product leaves the Drishti framework kernel unchanged in behaviour and becomes the module `rupaka` of this repository: reports, boards, statements,
  the designer, BI governance (endorsement, approvals, bundles, renames, expected values), BI AI, report themes, Python visuals, alerts on visuals and tiles,
  and their console (JavaScript, CSS, templates, routes).
- The platform keeps pivots, functions, models, model queries, runs of model queries, live and virtual tables, and the BI item store (workspaces, versions,
  approvals, the shipped-items folder). It reaches the module through ports; a site with the module off refuses a Python measure, a report export or an alert on a
  visual in words.
- Permissions: `rupaka:open`, `rupaka:author`, `rupaka:steward`, `rupaka:admin` and `rupaka:passage` are mapped from the roles' BI powers (same people, same
  access; see `modules/rupaka/java/rupaka-service/src/main/resources/META-INF/drishti/permissions.yaml`). The pivot and function powers are the platform's
  `analytics:*`.

**Part of Drishti i10a, the structure release (2026-12-11).** The extension API, Drishti AI, the platform engines and Rūpaka are products of their own, the server is carved into capability jars, and every Maven coordinate is `com.ash.drishtiplatform.<product>`. The versions that go together (the index repository's `COMPATIBILITY.md`, row `i10a`):

| Product | Version | Tag |
|---|---|---|
| Drishti (framework) | i10a | `v2.9.11.i_10a` |
| Drishti API | 0.9.0 | `v0.9.0` |
| Drishti AI | 0.9.0 | `v0.9.0` |
| Drishti Platform Engines | 0.2.0 | `v0.2.0` |
| Rachana | 1.7.0 | `v1.7.0` |
| Drishti Elements | 3.8.1 | `v3.8.1` |
| Drishti Lake | 0.9.5 | `v0.9.5` |
| Drishti Tools | 1.2.0 | `v1.2.0` |
| GenUI sample | 1.2.2 | `v1.2.2` |
| Drishti Rūpaka | 0.9.0 | `v0.9.0` |
| Drishti Banking | 1.1.0 | `v1.1.0` |
| Drishti Risk | 0.2.5 | `v0.2.5` |
| Drishti Genomics | 0.1.2 | `v0.1.2` |

Known items of i10a (all products): some Python tools tests that start a JVM are load-sensitive (they pass alone); the Rūpaka standalone host is not in i10a (Rūpaka 0.9.0 is the `rupaka` module);
twelve framework mechanisms are covered only through Banking's tests; the Analytics engine is off by default until measured; the cluster Net tests are parked for Drill B (the final i10).

Upgrade: Rūpaka is a module of a framework folder: build and install it with `python3 tools/app.py build | pack | install` on the i10a framework (the steps are in its [deployment guide](docs/DEPLOYMENT_GUIDE.md); on Windows [WINDOWS_DEPLOYMENT_0.9.0.md](docs/WINDOWS_DEPLOYMENT_0.9.0.md)); the framework's own guide is [Deployment and QA](https://github.com/drishti-platform/drishti/blob/v2.9.11.i_10a/docs/DEPLOYMENT_AND_QA_GUIDE.md).
