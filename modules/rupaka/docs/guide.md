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

The old report builder and the old report painter are retired: a report on a model is served as its Sutra, and every visual is painted from the Sutra's ViewModel by Drishti Elements, with the figures computed by the server. A report written in the old YAML is migrated when you open it in the canvas (or with the command above), and its notes say what changed. What you see on the page is what the Sutra says, with these differences from the old painter:

| Old report | Migrated Sutra | Note |
|---|---|---|
| a rule's hex colour (`#c0392b`) in a table, a metric or a gauge | the nearest **tone word** of the theme (`bad`, `warn`, `ok`, `pos`, `neg`, `accent` or `link`); a grey draws no tone | `MIG-003`, naming the colour that was written |
| data bars, a gradient rule, an icon rule on a column | the column's `bar`, `heat` and `icon` | none (carried) |
| a table's totals row | `table.totalFrom`: the engine's own row of totals over the `total: true` columns | none |
| a KPI's delta, target line and sparkline | a metric's `goodWhen`, `spark` and its caption | the KPI's `axis` has no form in a metric panel yet: dropped, `MIG-001` |
| a gauge's minimum, value and colour | the gauge's `min`, `show: value`, `max` and `tone: link` | none |
| a histogram's bins | `from`, `to` and `count`; the server bins | none |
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

Open a report in the canvas from its page in the designer (**Open in the canvas**, address `/bi/studio/<item>`). The canvas is Rachana Studio, hosted by Rupaka. What you see is always the server's: the page is the posted draft asked as you (your row rules and masks) and painted by the same words as a published report, the Check is the server's compiler, and what you edit is the one Sutra text.

### The panes and the three layouts

| Pane | What it is |
|---|---|
| **Fields** | the tables and models you may read, as a tree (masked columns are marked; a personal table says so), then the library fragments; **Add data** opens the same drawer as My data |
| **Passage** | the place for describing a board in words, one line per panel (`- bar: Notional by Desk`). The page reads it against **the names you may see** (a masked or hidden field is not on offer, so it cannot be named) and answers a plan and questions; a name that matches nothing or two things is a question with up to three candidates, never a guess. Needs `rupaka:passage`; no model is involved |
| **Page** | the board as it will be published, on the 12-column grid |
| **Properties** | what is written about the selected panel, and the form of a fragment |
| **Advanced** | the Sutra text itself with the Check's problems; shown under the columns when you switch **Advanced** on |

The same panes come in three arrangements, chosen from the header: **A** (passage and page as tabs), **B** (the passage beside the page; the default) and **C** (the page with a command line; the passage opens as a dock). On a tablet Fields and Properties become drawers (one open at a time; Escape closes it); on a phone every pane is stacked. **F6** and **Shift+F6** go round the panes.

### Selecting

Click a panel on the page, or press **Up** and **Down** on the page to select the previous or next panel. The selection is shown by the painter's own mark; Properties and the lines of the Advanced text follow it, and a click in the Advanced text selects the panel it belongs to. A panel made by a library fragment selects the fragment's `use:` item. The Problems dock lists the Check's problems; a click goes to the panel, or to the line.

### Editing the page

Every edit is one step that patches only the lines it touches (comments, key order and line endings stay as written) and can be undone with **Ctrl+Z** and redone with **Ctrl+Y** (or **Ctrl+Shift+Z**), 200 steps deep. After an edit the changed panel is selected; undo gives back the text and the selection.

| To | Button | Key (the page has the focus) |
|---|---|---|
| move the panel earlier or later | **Earlier**, **Later** | **Alt+Up**, **Alt+Down** |
| one column narrower or wider | **Narrower**, **Wider** | **Alt+Left**, **Alt+Right** |
| one row shorter or taller | **Shorter**, **Taller** | **Alt+Shift+Up**, **Alt+Shift+Down** |
| copy the panel | **Duplicate** | **Ctrl+D** |
| delete the panel | **Delete** | **Delete** |
| add a panel | **Add a panel** (metric, table, bar, line or pie chart, text) | |
| add or delete a page | **Add page** | |

A move or a resize snaps to whole grid cells inside the 12 columns, and panels it now covers are pushed down. Dragging a panel onto another panel of the same list takes its place (the pointer way of Earlier and Later). A text that is written in flow style (`{ }`, `[ ]`) or with anchors cannot be patched safely: the edit is refused in words and you change it in **Advanced**.

### Dropping a field

Drag a field from **Fields** onto the page, or select it and press **Enter** (or its **Add to the page** button): the server suggests the best visual for it (`POST /api/v1/bi/studio/suggest`) and a new panel is added with its wells filled. Measures alone make a card (one) or a multi-row card (several); one non-measure field with measures makes a line when the field is a date and a bar otherwise; two fields (the first not a date) with measures make a matrix; fields alone make a table; any other mix suggests nothing and the canvas says so. Dropped **onto a panel**, the field joins that panel's wells and the panel is asked again with its old fields and the new one. The canvas never joins or aggregates: it writes the Sutra, the server computes.

### Opening an old report

A report written as the old report YAML is converted when you open it: nothing is written by opening, and a banner says so, with the migration's notes (`MIG-...`, above). **Save** writes the Sutra as a **new** item in the same workspace and the canvas carries on with that item; the old report stays as it was, never converted in place. A report that is already a Sutra is saved in place, byte for byte, and if someone saved it since you opened it the save is refused and says so. The old report page (`/bi/r/`) and the old designer, asked for an item whose body is a Sutra, answer in words and name the canvas.

A panel the canvas cannot draw yet (a panel without wells, a kind the painter does not carry) says why under the page; in the Advanced text it is unchanged. The panel's own visual choices (the picker, wells, format) are edited in **Advanced** for now; the Properties pane shows what is written.

## AI

The passage in its strict form (one line per panel, names as offered) needs no model: it is pure code. Free-prose planning is not part of this release. Every other AI feature needs a model provider (**Admin -> AI**, the framework's `drishti-ai`); with none configured those are off and everything else works.
