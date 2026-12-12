# Rupaka: the guide

Rupaka is BI on Sutra. This page says what the module gives you, who may do what, and where each thing is. Installing and verifying the module is in the
repository's deployment guide (`docs/DEPLOYMENT_GUIDE.md`); this page is for the people who use it.

## What you can do

| You want to | Open | Needs |
|---|---|---|
| find a published report or board | **BI -> Catalogue** (`/bi/catalogue`) | `rupaka:open` |
| keep your own boards and uploads | **BI -> My workspace** and **Workspaces** (`/bi/workspaces`) | `rupaka:open` |
| make or change a report or board | **Report designer** (`/bi/designer`): canvas, passage or Sutra | `rupaka:author` |
| describe a board in words | the passage box of the designer (BI AI; off with no model configured) | `rupaka:passage` |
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

## The canvas

Open a report in the canvas from its page in the designer (**Open in the canvas**, address `/bi/studio/<item>`). The canvas is Rachana Studio (fields on the left, the page, the properties, and the Sutra text under **Advanced**); the old designer stays one click away. What you see is always the server's: the page is the posted draft asked as you (your row rules and masks) and painted by the same words as a published report, the Check is the server's compiler, and clicking a panel selects the item of the Sutra that made it.

A report written as the old report YAML is converted when you open it (nothing is written by opening), and a note says so. **Save** writes the Sutra as a **new** item in the same workspace; the old report stays as it was. A report that is already a Sutra is saved in place, byte for byte, and if someone saved it since you opened it the save is refused and says so. A panel the canvas cannot draw yet (a panel without wells, a kind the painter does not carry) says why under the page and in the Advanced text it is unchanged.

## AI

Passage-to-board needs a model provider (**Admin -> AI**, the framework's `drishti-ai`). With none configured every AI feature is off and everything else works.
