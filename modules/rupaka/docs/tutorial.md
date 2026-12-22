<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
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

## Part 2: edit a board in the canvas

**The canvas comes with Rūpaka's console part.** Where a site installed that part without the canvas's files, the designer shows no **Open in the canvas** button, `/bi/studio` says so in words, and reports are made and changed in the **Report designer** (`/bi/designer`).

Ten minutes, with the board from Part 1 (or the Banking desk board) and `rupaka:author`. Every step shows what to click and what to type; the Sutra text you should see is under each.

1. Open `/bi/studio`, the start page: your drafts are listed (a click opens one; **New report** takes a title, a model and a workspace and opens a first empty page). Or, in the designer, open your board and choose **Open in the canvas** (address `/bi/studio/<item>`). *You should see* the canvas in arrangement B: Fields on the left, the Passage pane, the page, and Properties on the right. If the board was an old report, a banner says it was converted and lists the notes; nothing is saved yet.
2. In the header choose arrangement **A**, then **B** again. *You should see* the same panes: tabs for Passage and Page in A, side by side in B. **F6** moves the focus pane by pane.
3. Click a panel on the page. *You should see* its mark on the page, its facts in Properties, and, after switching **Advanced** on, its lines highlighted in the text:

   ```yaml
   panels:
     - id: world-economies
       kind: metric
       title: Economies
       at:
         x: 0
         "y": 0
         w: 3
         h: 2
       wells:
         values:
           - Economies
   ```

   (The lines are those of a migrated sample board, `standalone/dashboards/world-economics.sutra.yaml`; your board's panel shows its own.)

4. With the page focused press **Alt+Down**, then **Ctrl+Z**. *You should see* the panel move one place later and come back; the text is the same bytes as before. The same two steps are the **Later** button and the header's Undo.
5. Press **Alt+Right** twice and **Alt+Shift+Down** once. *You should see* the panel two columns wider and one row taller, snapped to the grid, and the panels it covers pushed down. In Advanced only the panel's own lines changed.
6. Press **Ctrl+D**. *You should see* a copy right after the panel with an id of its own (`<id>-copy`) and the copy selected. Press **Delete**: the copy goes and the next panel is selected.
7. Open **Add a panel** and choose **Metric**. *You should see* a new panel at the end of the page, selected, with the title *Figure*.
8. In **Fields** open a table, drag a **measure** onto an empty part of the page. *You should see* a card with the measure in its `values` well. Drag a **dimension** onto that card. *You should see* the card become a bar (the server's suggestion for one dimension and a measure) with both in its wells. (Keyboard: select the field in the tree and press **Enter**.)
9. Open **Advanced**, break a key (type `kindd: table`). *You should see* the Problems dock name the problem with its code; the page keeps the last good board and says why. Press **Ctrl+Z** to undo the typing.
10. Select the card, open **Properties**, and in **Top N and sort** type a limit, or in **Visual** choose another visual. *You should see* the page redraw and, in Advanced, only that panel's own keys changed; a visual that drops wells asks first. **Ctrl+Z** takes it back.
11. In **Passage** write `- bar: <a measure> by <a field>` (use the names Fields shows) and press **Compose**. *You should see* a Plan with the line marked bound, a bar panel on the page, and, if a name was ambiguous, a Question with up to three candidates to choose from. Change the new bar on the page (step 5) and compose again: the Passage asks **keep mine** or **take the passage**. **Ctrl+Z** takes a whole composition back as one step.
12. Press **Save**. For an old report *you should see* a new item in the same workspace named from the report, and the canvas carries on with it; the old report is unchanged. For a Sutra item the save is in place, and if a colleague saved it since you opened it the canvas says so and does not overwrite.
13. Insert a fragment from a library. In **Fields**, under the tables, search `data table` and choose **data-table** (core). *You should see* its card at the top of **Properties** with a preview. Under **Parameters** choose the table in **Rows from**, optionally press **+ Add a filter** (column, condition, value), then press **Insert data-table**. *You should see* the line "Inserted core/data-table: no problem found" and the new panel on the page, drawn with your rows. A report written at an earlier language level is raised to the fragment's (`rachana: 1.8`), and a message says so. The text now holds (a filter is written as its own data entry):

   ```yaml
   libraries: [core@1]
   data:
     trades_2: { table: trades, where: "@.desk == 'FX'" }
   panels:
     - use: core/data-table@1
       with:
         rows: $.trades_2
   ```

   A library your Drishti does not offer you is refused in the Problems dock (`RCH-2110`).

The command line has no canvas command. The conversion of a file without the UI is the migrator's, which prints the Sutra and its notes:

```
java -cp <rupaka-service classpath> com.ash.drishtiplatform.rupaka.report.migrate.MigrateReportCli --check FILE
```

![Studio's start page](img/studio-start-page.jpg)

*Step 1: the start page.*

![Properties of a selected card](img/studio-properties.jpg)

*Step 10: Properties of a card.*

![The Passage pane and its Plan](img/studio-passage-plan.jpg)

*Step 11: the Plan.*

## Part 3: how the report page hosts a panel

Ten minutes, with the Banking report *Trades overview* (or any report with a field parameter and a text) opened from the Reports list.

1. Open the report. *You should see* the page of panels, the control strip above it and, on a report whose model has a live table, the badge of a panel being asked again when the table changes.
2. Pick another field in a field parameter control. *You should see* only the panels that read that control redraw; the other panels keep their answer.
3. Click a bar. *You should see* a chip for the selection and the panels the report links asked again; clearing the chip asks them again.
4. Open the same report in the canvas (`/bi/studio/<item>`). *You should see* the same panels. A panel whose wells hold a field parameter, or that uses a word the Sutra painter does not carry, is not drawn in the preview and its note says why (for example "not drawn here yet: uses legend; the report page still draws it"); the report page draws it.
5. Select a text panel. *You should see* its words in Properties and, in Advanced, a `markdown` panel in the text.
