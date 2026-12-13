<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Tests of the rupaka console part

Tests that read only this console part's own files (its scripts, stylesheets, templates) and need no console: run them with
`python -m pytest console-plugin/rupaka/tests` (Node is needed for the two that run the shared scripts; they skip without it).

Tests that open the module's pages through a framework console (`/bi/catalogue`, `/bi/r/...`, `/bi/designer`) stay in the framework's
`drishti-console/tests` (they use its fixtures and fake backends) and read this folder through `rupaka_assets.py`: run them with
`APP_TEST_RUPAKA=<this checkout>` set, which names this console part to the consoles they start as a plugin folder; without it they skip.
