---
# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Unauthorised copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository for the full terms.
module: rupaka
title: Rupaka
domain: platform
distributions: [drishti.rupaka, drishti.banking, drishti.risk, drishti.all]
summary: Business intelligence and GenBI on Sutra: reports, boards, the designer, governance, BI AI, themes and Python visuals, as one module.
---
# Rupaka

Rupaka is the business-intelligence module of Drishti. A board is a Sutra (the Rachana screen description); you write it, drag it in the designer,
or describe it in a passage, and the server computes every number. The module holds the catalogue, workspaces, the report designer, runs,
promotion from test to live, governance (certify, approve) and the themes and Python visuals; pivots, functions, models and live tables stay
on the platform.

| Part | What |
|---|---|
| Pages | the console's `/bi/catalogue`, `/bi/workspaces`, `/bi/designer`, `/bi/environments` and `/bi/runs`; the module's own routes under `/m/rupaka/` lead to them |
| API | `/api/v1/bi/...` (the module's `api.prefix`); off, it answers `404 DRS-1025` in words |
| Permissions | `rupaka:open`, `rupaka:author`, `rupaka:steward`, `rupaka:admin`, `rupaka:passage` (the platform's BI powers map onto them) |
| Needs | no other module; an application that ships boards (Banking) declares `requires: rupaka` |
| Off | not installed, not licensed or switched off: no report, board, designer, governance, BI AI, theme or Python visual; a Sutra using the analytic profile answers `RCH-2060` |

The guide is [guide.md](guide.md); the first board, step by step, is [tutorial.md](tutorial.md).
