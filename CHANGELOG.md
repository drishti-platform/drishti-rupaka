<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Changelog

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
