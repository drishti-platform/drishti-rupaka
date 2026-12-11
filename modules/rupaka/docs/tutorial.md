# Rupaka: your first board

Ten minutes, on a Drishti with the `rupaka` module on and a lake with data (the demo lake of the framework's deployment guide, or Banking's stack data).
Sign in as a user who holds `rupaka:author` (the development administrator does).

1. Open **BI -> Catalogue**. *You should see* the published reports of the installed modules (Banking installs its desk and exposure boards).
2. Open **Report designer**. Choose **Canvas**. *You should see* the designer with a data panel on the left and an empty page.
3. Pick a model from the data panel and drag one measure and one dimension onto the page. *You should see* a table; the numbers are computed by the server.
4. Switch the visual to a chart. *You should see* the same data drawn by Drishti Elements.
5. Choose **Sutra** in the designer. *You should see* the board you built as text; edit a title and the page follows. The canvas, the passage and the Sutra are three doors to one document.
6. Save it into **My workspace**. *You should see* it in `/bi/workspaces`.
7. Open **Promotion (test to live)** and propose it. *You should see* it wait for a steward's decision.

If a step shows nothing, check **Admin -> Modules** (`rupaka` on) and that your user holds `rupaka:author`.
