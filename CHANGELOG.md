<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Changelog

## Unreleased (Drishti i10, wave W7)


- **Version 0.9.0 (i10a)**, pre-1.0: the `version:` of `modules/rupaka/module.yaml` (and the distribution file). The module carries its README, Help, guide and tutorial (conformance C7: `modules/rupaka/docs/`).
- Documents: `docs/DEPLOYMENT_GUIDE.md` (the module form; the standalone application is not runnable yet), `docs/QA_GUIDE.md`, `docs/IDE_GUIDE.md`, `docs/WINDOWS_DEPLOYMENT_0.9.0.md`; IDE launchers in `run-configs/` and `drishti-rupaka.code-workspace`.
- Packing: `python3 tools/app.py build | pack | install` makes `rupaka-<version>.dmod` against the exact framework revision (as Banking does), with the kernel-internals
  allowance `modules/rupaka/java/kernel-internals.txt` kept true by `RupakaReachTest`.
- The module declares its pages as format-2 routes (`modules/rupaka/console/plugin.yaml`): catalogue, workspace, runs, workspaces, designer, environments.
- The `reportModels` bean is `rupakaReportModels` (it clashed with the platform facade bean of the same name).
- Re-homed here: the access-profile test of a report visual (`BiReportApiTest`), and the two console tests that read only this folder's scripts
  (`console-plugin/rupaka/tests`).

## Unreleased (Drishti i10, wave W6)

- The BI product leaves the Drishti framework kernel unchanged in behaviour and becomes the module `rupaka` of this repository: reports, boards, statements,
  the designer, BI governance (endorsement, approvals, bundles, renames, expected values), BI AI, report themes, Python visuals, alerts on visuals and tiles,
  and their console (JavaScript, CSS, templates, routes).
- The platform keeps pivots, functions, models, model queries, runs of model queries, live and virtual tables, and the BI item store (workspaces, versions,
  approvals, the shipped-items folder). It reaches the module through ports; a site with the module off refuses a Python measure, a report export or an alert on a
  visual in words.
- Permissions: `rupaka:open`, `rupaka:author`, `rupaka:steward`, `rupaka:admin` and `rupaka:passage` are mapped from the roles' BI powers (same people, same
  access; see `modules/rupaka/java/rupaka-service/src/main/resources/META-INF/drishti/permissions.yaml`). The pivot and function powers are the platform's
  `analytics:*`.
