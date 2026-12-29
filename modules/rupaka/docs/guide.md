<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved. -->
# Rupaka: the guide

Rupaka is BI on Sutra. This page says what the module gives you, who may do what, and where each thing is. Installing and verifying the module is in the
repository's deployment guide (`docs/DEPLOYMENT_GUIDE.md`); this page is for the people who use it.

## What you can do

| You want to | Open | Needs |
|---|---|---|
| find a published report or board | **BI -> Catalogue** (`/bi/catalogue`) | `rupaka:open` |
| keep your own boards and uploads | **BI -> My workspace** and **Workspaces** (`/bi/workspaces`) | `rupaka:open` |
| make or change a report or board | **Report designer** (`/bi/designer`): canvas, passage or Sutra | `rupaka:author` |
| describe a board in words | the passage pane of the canvas (the strict form: pure code, no model needed) | `rupaka:passage` |
| move a board from test to live | **Promotion (test to live)** (`/bi/environments`) | `rupaka:author`, then `rupaka:steward` decides |
| certify a board, decide approvals | the catalogue's governance actions | `rupaka:steward` |
| see every run, change Rupaka's settings | **My runs** (`/bi/runs`), **Admin -> BI runs** | `rupaka:admin` for every user's runs |

A person who lacks a permission does not see the page: the route answers `404` and the menu leaves it out.

## Boards, models and numbers

A board is a **Sutra**. Its tables and models come from the platform (the catalogue, virtual tables and models of **Admin -> Tables**); the numbers are computed
by the server's analytics (push-down, thinning, honest caps), never in the browser. A board shows data the reader may see: row rules of the platform apply.
User Python and Java analytic functions run on the platform's pivot function contract.

## Off, and what stays

With the module off (not installed, not licensed, or switched off in **Admin -> Modules**), nothing of the list above exists: the pages and `/api/v1/bi/...`
answer `404 DRS-1025`, and a Sutra that uses the analytic profile answers `RCH-2060`. Pivots, functions, models, model queries, runs, live tables and virtual
tables stay on the platform. Switch it on or off in **Admin -> Modules**, or with `config/modules/rupaka.yaml` (`enabled: true|false`); a change takes effect at the next start.

## Migrating report files to Sutras

A report file (`*.report.yaml`) becomes a Sutra of the analytic profile with one command, run only when you ask for it; the framework build never migrates or picks up migrated files by itself:

```
java -cp <rupaka-service classpath> com.ash.drishtiplatform.rupaka.report.migrate.MigrateReportCli --out DIR FILE...
```

It writes `<name>.sutra.yaml` and `<name>.item.yaml` into DIR (`--check` writes nothing; without `--out` it prints one Sutra). Every change it made is a note in the Sutra's `notes:` and on standard error; a report it cannot migrate is refused in words (`MIG-101` to `MIG-106`) and gives no Sutra.

## What a migrated report shows

The old report builder is retired: a report on a model is served as its Sutra, with the figures computed by the server. The report page, the Studio canvas and the standalone host draw each visual with one painter, Drishti Elements' Sutra painter; the report page shows the slicers as its controls row (Elements' controls, from the page view); the canvas still draws a draft slicer as a visual. A report written in the old YAML is migrated when you open it in the canvas (or with the command above), and its notes say what changed. What the canvas shows is what the Sutra says, with these differences from the report page:

| Old report | Migrated Sutra | Note |
|---|---|---|
| a rule's hex colour (`#c0392b`) in a table, a metric or a gauge | the nearest **tone word** of the theme (`bad`, `warn`, `ok`, `pos`, `neg`, `accent` or `link`); a grey draws no tone | `MIG-003`, naming the colour that was written |
| data bars, a gradient rule, an icon rule on a column | the column's `bar`, `heat` and `icon`; on a matrix each figure's own `bar`, `heat` (one figure), `tone` and `icon` | none (carried) |
| a card's or a KPI's icon rule | the metric's `valueIcon` (the icon beside the figure; `icon` stays the panel's header icon) | `MIG-003` names the rule |
| a Perspective grid, pivot or chart (`perspective-grid`, `-pivot`, `-chart`) | a `grid` panel of every column of the answer with the explorer's `pivot` (rows, columns and values of the wells; a chart opens bar, line or heatmap by `format.plugin`) | the explorer regroups the **window** the server answered (at most 5,000 rows), never the whole table; a Perspective chart plugin other than a bar, a line or a heatmap opens as a bar |
| a python, Vega-Lite, entity-view or image visual, a board tile | one host panel of the module's own host kind (`rupaka.python`, `rupaka.vega-lite`, `rupaka.entity-view`, `rupaka.image`, `rupaka.tile`, `rupaka.decomposition` for the decomposition tree); the page registers the painter of each | none (drawn as before) |
| a button | a `markdown` panel with one action; its host effects `goto-page` and `apply-bookmark` are run by the page | none |
| a sunburst's or icicle's colour well | the tree's `toneBy`: each node's tone is `bad` from `badAt` (default 1), `warn` from `warnAt` (default 0.9), else `ok` | none |
| a matrix in the tabular layout with subtotals | `subtotalsAt: bottom`: a group's figures on a line under its rows | none |
| a table's totals row | `table.totalFrom`: the engine's own row of totals over the `total: true` columns | none |
| a KPI's delta, target line and sparkline | a metric's `goodWhen`, `spark` and its caption | the KPI's `axis` has no form in a metric panel yet: dropped, `MIG-001` |
| a gauge's minimum, value and colour | the gauge's `min`, `show: value`, `max` and `tone: link` | none |
| a histogram's bins | `from`, `to` and `count`; the server bins. A `values` well holding a numeric **field** bins the rows of that field and the panel has a drag brush (`interact: { as: filter, brush: x, by: [<field>] }`: a range on that field); a **measure** bins the per-member figure and keeps click selection only | none |
| a chart's looks (label density and position, label style, value and category axes, legend, colours, small multiples) | the panel's own words (`labelDensity`, `labelPosition`, `labelStyle`, `valueAxis`, `categoryAxis`, `legend`, `tones`, `split`); a colour is its nearest tone word (a grey draws none) and a bar's rules or conditional colour become each row's tone | `MIG-003` names a colour that was written. `colour`, `seriesColours`, `legend` and `labelStyle` are drawn on the chart types that carry them (bar, column, line, area, combo, pie, donut, funnel, calendar, heatmap; each type its own subset); on scatter, bubble, waterfall, treemap, histogram and gauge the theme draws them |
| a matrix whose colour scale spans several figures | each figure carries its own `heat` and scale (one colour scale per figure, not one over all of them) | none |
| a map | a `map` panel: the shade of each place (ISO country code, English name or ISO 3166-2 region code) or its points; a click on a shaded country zooms to its regions unless the format says `drill: false` | places the shapes do not know are counted in the shade's note |
| a box plot | a `box` chart over the server's summary (`min q1 median q3 max`, `count`, `outliers`) | none |
| a sort by a field parameter | `sort: { by: { param: <control id> } }` | none |
| the plain number format | the format `amount` | none |
| a slicer | a **control** in the control strip, with its own scope | `MIG-005` (its grid place is not carried), `MIG-007` (its interactions are left out) |
| a place off the 12-column grid | the nearest cell | `MIG-003` |
| the palette `default` | not written: the host theme's series colours apply | `MIG-003` |

The colour change is the one you can see: a rule that was a particular red is now the tone word `bad`, drawn in the theme's red, and it follows the theme (Simple, Simple Dark, the old ones) instead of staying one fixed colour. To keep a figure's meaning and change its look, change the theme or write another tone word; a Sutra never holds a colour for a figure.

The notes you may meet:

| Code | Meaning |
|---|---|
| `MIG-001` | a key the Sutra has no place for was dropped |
| `MIG-002` | a name or id was made lower-case kebab (the old name is kept in the item record) |
| `MIG-003` | something was moved to the nearest the Sutra has: a grid place, a palette, a hex colour |
| `MIG-004` | a visual was migrated as another kind (an image is the host kind `rupaka.image`) |
| `MIG-005`, `MIG-007` | a slicer became a control (place and interactions not carried) |
| `MIG-006` | a range slicer's kind was guessed from the field's name: check it |
| `MIG-008` | a format was carried as written although the format schema refuses it |
| `MIG-101` to `MIG-106` | the report cannot be migrated (a visual type the profile has no kind for, a dataset that is not a table, a reserved type, a report that does not read, a well the kind cannot take, a missing option of a host kind); no Sutra is made and the words say what to change |

A report the migrator refuses is an error in words. It is never drawn by an old builder: there is none.

## The canvas

**The canvas comes with Rūpaka's console part.** Where a site installed that part without the canvas's files, the designer shows no **Open in the canvas** button, `/bi/studio` says so in words, and reports are made and changed in the **Report designer** (`/bi/designer`).

Open a report in the canvas from its page in the designer (**Open in the canvas**, address `/bi/studio/<item>`). The canvas is Rachana Studio, hosted by Rupaka. What you see is always the server's: the page is the posted draft asked as you (your row rules and masks) and painted by the same words as a published report, the Check is the server's compiler, and what you edit is the one Sutra text.

### The start page

`/bi/studio` is where the canvas starts. It lists **your drafts**: the reports of every workspace where you may add items, in one list; a click opens the report in the canvas (`/bi/studio/<item>`). **New report** asks for a title, the model or dataset it reads and the workspace, files a first Sutra with no panels on that model (`rachana: 1.7`, `version: 1`, `model:`, an empty page) and opens it. The report designer (`/bi/designer`) stays beside it.

![Studio's start page: the person's report drafts and the form for a new report on a model](img/studio-start-page.jpg)

*The start page: your drafts on the left, a new report on a model on the right.*

### The panes and the three layouts

| Pane | What it is |
|---|---|
| **Fields** | the tables and models you may read, as a tree (masked columns are marked; a personal table says so), then the library fragments the person is offered (one heading per library with its count, one search box); choosing one shows its card at the top of **Properties**: what it is for, when to use it, a small preview, its parameters with "Only rows where" filters, and **Insert** (when the fragment is written for a later language level than the report, Insert raises the report's `rachana:` line to it in the same step, which one Undo puts back, and says so; never lowered, never above the level the server reads); **Add data** opens the same drawer as My data |
| **Passage** | the place for describing a board in words, one line per panel (`- bar: Notional by Desk`); [the flow](#describing-a-board-in-words) below. Needs `rupaka:passage`; no model is involved |
| **Page** | the board as it will be published, on the 12-column grid |
| **Properties** | edits the selected panel, its page and the report ([below](#properties)) |
| **Advanced** | the Sutra text itself with the Check's problems; shown under the columns when you switch **Advanced** on |

The same panes come in three arrangements, chosen from the header: **A** (passage and page as tabs), **B** (the passage beside the page; the default) and **C** (the page with a command line; the passage opens as a dock). On a tablet Fields and Properties become drawers (one open at a time; Escape closes it); on a phone one of Passage and Page shows (a two-button switch in the tools bar) and Fields and Properties are bottom sheets opened from the tools bar. **F6** and **Shift+F6** go round the panes.

### Selecting

Click a panel on the page, or press **Up** and **Down** on the page to select the previous or next panel. The selection is shown by the painter's own mark; Properties and the lines of the Advanced text follow it, and a click in the Advanced text selects the panel it belongs to. A panel made by a library fragment selects the fragment's `use:` item. The Problems dock lists the Check's problems; a click goes to the panel, or to the line.

### Editing the page

Every edit is one step that patches only the lines it touches (comments, key order and line endings stay as written) and can be undone with **Ctrl+Z** and redone with **Ctrl+Y** (or **Ctrl+Shift+Z**), 200 steps deep. After an edit the changed panel is selected; undo gives back the text and the selection.

| To | Button | Key (the page has the focus) |
|---|---|---|
| move the panel earlier or later | **Earlier**, **Later** | **Alt+Up**, **Alt+Down**, or **Left**, **Right** |
| one column narrower or wider | **Narrower**, **Wider** | **Alt+Left**, **Alt+Right**, or **Shift+Left**, **Shift+Right** |
| one row shorter or taller | **Shorter**, **Taller** | **Alt+Shift+Up**, **Alt+Shift+Down**, or **Shift+Up**, **Shift+Down** |
| copy the panel | **Duplicate** | **Ctrl+D** |
| delete the panel | **Delete** | **Delete** |
| add a panel | **Add a panel** (metric, table, bar, line or pie chart, text) | |
| add or delete a page | **Add page** | |

A move or a resize snaps to whole grid cells inside the 12 columns, and panels it now covers are pushed down. Dragging a panel onto another panel of the same list takes its place (the pointer way of Earlier and Later); the selected panel also has a frame with three handles (right, bottom, corner) that resize it by whole columns and rows, the same step as the buttons. A text that is written in flow style (`{ }`, `[ ]`) or with anchors cannot be patched safely: the edit is refused in words and you change it in **Advanced**.

### Dropping a field

Drag a field from **Fields** onto the page, or select it and press **Enter** (or its **Add to the page** button): the server suggests the best visual for it (`POST /api/v1/bi/studio/suggest`) and a new panel is added with its wells filled. Measures alone make a card (one) or a multi-row card (several); one non-measure field with measures makes a line when the field is a date and a bar otherwise; two fields (the first not a date) with measures make a matrix; fields alone make a table; any other mix suggests nothing and the canvas says so. Dropped **onto a panel**, the field joins that panel's wells and the panel is asked again with its old fields and the new one. The canvas never joins or aggregates: it writes the Sutra, the server computes.

### Opening an old report

A report written as the old report YAML is converted when you open it: nothing is written by opening, and a banner says so, with the migration's notes (`MIG-...`, above). **Save** writes the Sutra as a **new** item in the same workspace and the canvas carries on with that item; the old report stays as it was, never converted in place. A report that is already a Sutra is saved in place, byte for byte, and if someone saved it since you opened it the save is refused and says so. The old report page (`/bi/r/`) and the old designer, asked for an item whose body is a Sutra, answer in words and name the canvas; so do the report routes that serve a report page (`POST /api/v1/bi/reports/{id}/pages/{page}/view` and `/query`): a `4xx` with a `DRS-` code and the words "this is a Sutra, made in the canvas" and the canvas address, never an empty page. Fragment rows on the report page itself come with the one-paint page builder (i13).

A panel the canvas cannot draw yet (a panel without wells, a kind the painter does not carry) says why under the page; in the Advanced text it is unchanged.

### Properties

Properties edits whatever is selected, and every change is one step like the edits above (patching only its own key). **Name** renames the panel and follows the id wherever the report uses it (a page's phone and tablet lists, a brush's targets, a tooltip, a drill-through); a place it cannot follow stops the rename in words. **Visual** is the picker of visuals the server offers (`GET /api/v1/bi/studio/visuals`); changing it asks before it drops wells or format keys the new visual does not take. **Wells** are chips you add, remove and reorder; **Top N and sort**, **Format** (generated from the visual's format family, `GET /api/v1/bi/studio/format-schemas`), **Filters** at report, page and panel, **Controls**, **Interactions** (how the panels link) and **Page** (title, layout, tooltip page and the page's phone and tablet display: order, hide, wide, span) follow. A field parameter in a well is shown and edited in Advanced.

**Drill.** Under Fields the panel's **hierarchy** is chosen from the model's hierarchies, and **drill-to** names a page of the report and the field it carries.

**Measures** lists the report's own measures. **Try it** checks and previews a measure on a copy of the text; nothing is written until you add it. A name the model already has is refused (`DRS-9154`); a report measure worth keeping goes into the model: **Move to the model** opens the model's page (`/build/tables?kind=model&item=<id>`) where the measure is defined once for every report.

![Studio with a card selected and its Properties](img/studio-properties.jpg)

*Properties of a selected card.*

### Describing a board in words

In **Passage** write one line per panel in the strict form and press **Compose**. The page reads the lines against **the names you may see** (a masked or hidden field is not on offer, so it cannot be named) and answers a **Plan** (each row bound, inferred with a **Confirm** button, or a question) and **Questions** (a name that matches nothing or two things has up to three candidates, never a guess). Answering and confirming write the panels as one step you can undo. A panel you changed on the canvas after the passage made it asks, when the passage is composed again, whether to **keep mine** or **take the passage**. The words and the codes (`RMK-808`, `RMK-810`, `RMK-813`, `RMK-814`) are in the Rachana guide (*Writing Sutras*, Rachana Studio, *The passage pane*), and the route is `POST /api/v1/bi/studio/passage` (the framework's API reference, *Rupaka Studio routes*).

![The Passage pane with its Plan](img/studio-passage-plan.jpg)

*The Passage pane and its Plan.*

### Saving, copies and review

**Save** (Ctrl+S) writes the Sutra. A shipped sample and an item you may not edit open read-only: Save is off and **Save a copy** writes a new report in your own workspace (a sample is never written). Where the workspace needs a review, the header has **Propose**: it asks for a note to the reviewer and files the change for approval (`POST /propose`); where it does not, the button is **Publish**. After proposing, the button waits until the reviewer decides.

## The report page

A published report is a page of panels painted by Elements from the server's answer; the page does no arithmetic of its own. What it does for the reader:

- **Cross-filter and brush.** A click on a bar, a slice or a table row, or a brush dragged across a time axis, filters the other panels of the page that the report links (`interact`); a chip names each selection and clearing a chip clears it. The page asks again only the panels the change touches, and one panel is never asked twice for one state.
- **First N of M.** When a visual's row limit left rows out, the answer says so and the panel shows *only the first N of M rows are shown* with the reason (the row cap); nothing is cut quietly. The server computes it, the page only shows it. A masked, partial or stale panel says so the same way.
- **Live.** A report on a live table is refreshed as the table changes (a badge shows a panel being asked again); it needs no reload. Every chart and table of an open report is one live query (the same question on two visuals, or in two tabs, is one), all of a person's on one stream from the server; one person may hold 100 at once: past that a visual still shows its figures but says *Too many live queries: close a tab* and no longer follows the table. The server's setting is `drishti.model.mq.max-subscriptions-per-user`.
- **Slicers: the controls row.** The page's slicers are one row of controls above the grid (a list or dropdown slicer is a multi-select of its values, a range slicer a from-to pair, a relative-date slicer a list of windows); a slicer takes no place on the grid, and the rows only slicers held are left out. A slicer of a sync group is one control on every page of the group, so a choice holds as you change page. A bookmark and **Reset** set the row to the bookmark's choices (or none), and the row then shows the values the server answered. Each visual then asks once and draws the answer to its newest question; an answer to an older question of the same visual is never drawn over it, and a newest question the server cancelled as replaced is asked once more.
- **Tooltip cards and bookmarks.** A tap or Enter on a mark whose visual names a tooltip page opens one card with that page's visuals asked with the mark carried; **Drill through** opens the target page with the mark's field. The report's bookmarks are one star menu in its header.
- **The matrix.** A matrix visual (rows, columns, values, subtotals and totals) is drawn by the Sutra painter's pivot panel from the server's figures. A Sutra written by hand may also use the pivot panel's matrix words (`values`, `across`, `agg: none` with `totalsFrom`, `stepped`, `valuesOn`, `rowSubtotals`, `columnSubtotals`; the Rachana key reference), where the server works every figure out.

![A report page after a click on a bar: the chip trade.DESK DESK-RATES and the cards re-asked](img/report-cross-filter.jpg)

*A click on a bar filters the rest of the page; the chip says so and its x removes it.*

![A table limited to eight rows of 58 with Show all beside the count](img/report-first-n.jpg)

*A table with `limit: 8`: "first 8 of 58" and Show all.*

![A matrix of desks by currency](img/report-matrix.jpg)

*The matrix: desks down, currencies across, the server's figures in the cells.*

![The tooltip card of a mark: two cards of the Desk card page, Drill through and Close](img/report-tooltip-card.jpg)

*A click on a mark opens its tooltip page as a card, with Drill through when the panel names a page.*

![The star menu listing the bookmarks FX desk only and Rates desk only](img/report-star-menu.jpg)

*The star opens the report's bookmarks.*

### How the report page hosts Sutra panels

The report page is a host of the panels of the report's Sutra; it adds no arithmetic and no second drawing route.

- **One panel, one answer, one view.** Each visual of the page is a panel of the Sutra. The server asks the panel's question of the model with the reader's role, the page's selections and the report's filters; the answer's rows are the panel's `rows` entry; Rachana binds the ViewModel. With the default `drishti.rupaka.report.painter: old` the answer names `old:<TYPE>` and the page draws the visual as 0.9.0 did; with `sutra` (a preview on the report page; the Studio canvas always draws this way) Drishti Elements paints the ViewModel and the answer says `paintedBy: sutra`, except a matrix whose colour scale spans several figures (the release notes name the words of the F list). A chart's looks (label density and position, the axes, the legend, label style, tones, small multiples, the tone of a bar by a rule) are words of its panel, which says `old:<TYPE>` and keeps its `format` keys exactly as written.
- **Field parameters.** A control of kind field parameter lets the reader pick the field a panel reads. A well or a sort that holds `{ param: <control id> }` (in the migrated text, `param.<control id>`) is filled with the picked field by the host before the question is asked, and the panel is drawn from the answer for that field. Picking a field asks again only the panels whose wells or sort name the control; the other panels are not asked and are not redrawn. The canvas's preview draws a panel from its own wells, so a panel whose wells hold a parameter is not drawn there; its note says why and the report page draws it.
- **Text.** A `text` visual is a `markdown` panel written into the page's answer; it asks no question, so it has no rows and no marks, and the theme owns its type.
- **Live.** A report on a live table keeps its panels current through the console's live hub: the hub tells the page that the table changed and the page asks again the panels that read it. The painted view takes the new answer in place (a chart is updated, not drawn again, so a click that began on a mark still lands on it) and a badge shows a panel being asked again.
- **One page, one ViewModel (the page view).** `POST /api/v1/bi/reports/{id}/pages/{page}/view` answers one page as ONE ViewModel: every visual of the page asked by the same answer builder as the per-visual `/query` (so a panel's rows are the same either way), its panel in the page's view, the panels' rows in one `datasets` map, the page's 12-column grid as a picture of areas (`layout.areas`, one area per visual), and the page's slicers as the view's **controls row**. A slicer is a control there: `list` and `dropdown` a `multi-select` of its values, `range` a `number-range` or `date-range` by the field's type, `relative-date` a `dropdown` of the server's window names (the server works the window out into days). Its id is the Sutra's control id, and the slicers of one sync group share one id. The body is `{state, controls, visuals, panels}`: `controls` is what the painter's bind sends (the reader's values by control id), `visuals` each visual's own part of the state (drill path, rows, limit), `panels` the ids of the visuals to answer (none: all of them; `[]`: the controls row only, as the report page asks it while its visuals are asked one by one through runs). The slicers are always answered, and a control's `reads` names only the panels answered. A visual that cannot be answered is one panel in words; the others are drawn. The answer also carries each visual's answer without its view (`answers`: the model query, the marks, the live state) and the slicers' choices it was asked under. Nothing is kept between calls.
- **The slicers' state is the server's.** A pick in the controls row goes, with every value the reader has set, to the page view with `panels: []` (the controls row only: no visual is answered there). The answer's `slicers` (typed values, sync groups applied, relative windows as the server wrote them) is the one state of the slicers: the page keeps the last answer whole and sends it as `state.slicers` with every visual's own question (`/query`, so runs and the inline wait work as before), with an export, a subscription, an alert link and a tooltip page. The page never makes a slicer value itself. A failed answer is said in the row in words, and the visuals keep what they drew.
- **The same rows either way.** A slicer's choice given as its control's value on the page view answers the same rows as the same choice given as the slicer's state on `/query` (a list, two values, a closed and an open range, a window; a sync group set as one). The server test `SlicerReportsParityTest` holds this for every slicer of the shipped slicer reports (the migrator's table `rupaka/migrator/slicer-controls.tsv`), as two readers, on every data visual of every page.
- **Controls, selections and links.** Controls, the chips of the reader's selections and the links between panels (`interact`) belong to the page; the panels only say how they take part (a click or a brush), and the page turns a selection into a filter of the panels that listen.

## AI

The passage in its strict form (one line per panel, names as offered) needs no model: it is pure code. Free-prose planning is not part of this release. Every other AI feature needs a model provider (**Admin -> AI**, the framework's `drishti-ai`); with none configured those are off and everything else works.
