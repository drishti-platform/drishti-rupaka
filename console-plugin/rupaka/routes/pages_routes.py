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

"""The rupaka module's pages and the calls behind them (moved from routes/rupaka_routes.py in i10 W6, unchanged): the catalogue of reports and boards,
workspaces, an item, environments, the report page, the designer and its theme designer, a run's address and Admin > BI > Runs. The shell
(``_page``, the problem shape, the ``/bi/api`` proxy) stays with the platform console (routes/rupaka_routes.py): it serves the model and table pages too."""
from __future__ import annotations

import json
from pathlib import Path
from urllib.parse import quote

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.responses import JSONResponse, RedirectResponse, Response

from core import personal_data
from core.backend import BackendError
from core.csrf import json_body
from routes.rupaka_routes import QUERY_WAIT_SECONDS, _page, _problem
from routes.common import ident, render



def _bi_switched_on(request: Request) -> None:
    """The rupaka module off on the server: no BI page exists (404). The console's own ``bi.enabled`` switch is retired (A1 S3): the module is the one switch."""
    from core import modules

    if not modules.module_on("rupaka"):
        raise HTTPException(status_code=404)


router = APIRouter(include_in_schema=False, dependencies=[Depends(_bi_switched_on)])

# The Drishti Elements the vendored Studio bundle was built against (static/studio/drishti-elements/<this>/): a dev pack until Elements tags the release that carries the canvas parts.
STUDIO_ELEMENTS = "4.2.0"
# What the canvas's two pages load from static/studio (tests/test_studio_door.py compares the list with the pages). The module's package does not hold them; tools/studio_assets.py places them.
STUDIO = Path(__file__).resolve().parent.parent / "static" / "studio"
STUDIO_FILES = (f"drishti-elements/{STUDIO_ELEMENTS}/drishti-elements.css", f"drishti-elements/{STUDIO_ELEMENTS}/drishti-elements.js", "drishti_rachana-studio.js", "js-yaml.min.js", "rachana_studio.css")


def canvas_installed() -> bool:
    """Whether the canvas can be drawn here: every file its pages load is there and not empty. The one question behind the designer's button and the two canvas addresses."""
    return all(f.is_file() and f.stat().st_size > 0 for f in (STUDIO / rel for rel in STUDIO_FILES))


def _board_as_report(item: str) -> str:
    """Since 2.4.0 a board is a report with board pages (R7): a shipped board file is the report of its name, a stored board keeps its id."""
    return "file:report:" + item[len("file:board:"):] if item.startswith("file:board:") else item


@router.get("/bi/catalogue")
async def catalogue(request: Request):
    return _page(request, "rupaka/catalogue.html", "catalogue")

@router.get("/bi/workspaces")
async def workspaces(request: Request):
    return _page(request, "rupaka/workspaces.html", "workspaces")

@router.get("/bi/w/{workspace}")
async def workspace(request: Request, workspace: str):
    return _page(request, "rupaka/workspace.html", "workspace", workspace=workspace)

@router.get("/bi/i/{item:path}")
async def item(request: Request, item: str):
    return _page(request, "rupaka/item.html", "item", item=item)

@router.get("/bi/environments")
async def environments(request: Request):
    """Environments: export a workspace as a bundle, import one (dry run first). Drawn by ``drishti_rupaka-env.js`` (phase 4)."""
    return _page(request, "rupaka/environments.html", "environments")

@router.get("/bi/r/{item}")
@router.get("/bi/r/{item}/{page}")
async def report(request: Request, item: str, page: str = ""):
    """A report, drawn by ``drishti_rupaka-report.js``: its pages are tabs, its visuals ask the server for their data one query at a time (phase 3). Every report page has
    the strict policy: no WebAssembly (wave B, ARCHITECTURE.md §28 P3: the servers compute, the browser draws).

    A report that reads a personal table (``personal:<name>``, docs/guides/DATA_GUIDE.md "Declared tables") carries a mark for its owner and, for anyone
    else, a refusal in words (core/personal_data.py): the server resolves a personal id in the reader's own catalogue alone, so to another person the
    table is simply unknown, and the page says why instead of drawing errors."""
    personal: dict = {}
    if (getattr(request.state, "bi_me", None) or {}).get("enabled"):
        try:
            backend = request.app.state.backend
            got = await backend.bi("GET", "/reports/" + quote(_board_as_report(item), safe=":"), ident(request))
            personal = await personal_data.notice(backend, ident(request), got)
        except BackendError:
            personal = {}                                                # an unreadable report is the page's own refusal to say
    return _page(request, "rupaka/report.html", "report", item=item, report_page=page, personal=personal)


@router.get("/bi/designer")
async def designer(request: Request):
    """The designer's start: your report drafts, and a new report on a dataset."""
    return _page(request, "rupaka/designer.html", "designer")

@router.get("/bi/studio")
async def studio_start(request: Request):
    """The canvas's start page: your report drafts (opened in the canvas) and a new report on a model. Drawn by ``drishti_rupaka-studio-home.js`` with Elements' own controls.
    Without the canvas's files the page says so and leads to the report designer."""
    if not canvas_installed():
        return _page(request, "rupaka/studio_absent.html", "studio", item=None)
    return _page(request, "rupaka/studio_start.html", "studio", STUDIO_ELEMENTS=STUDIO_ELEMENTS)


@router.get("/bi/studio/{item:path}")
async def studio_canvas(request: Request, item: str):
    """The canvas (Rachana Studio, layout B) on one report item: the item's Sutra, or an old report converted when it is opened and written only when you save, as a new item. The
    old designer stays at ``/bi/design/<item>`` behind the shrink-only ``OldDesigner`` list. A bare page: Studio owns the window.
    Without the canvas's files the page says so and leads to the item in the report designer."""
    if not canvas_installed():
        return _page(request, "rupaka/studio_absent.html", "studio", item=item)
    return _page(request, "rupaka/studio_canvas.html", "studio", item=item, STUDIO_ELEMENTS=STUDIO_ELEMENTS)


@router.get("/bi/design/board/{draft:path}")
async def design_board(request: Request, draft: str):
    """A 2.3 board designer's address: a board is designed as a report with board pages (2.4.0), in the report designer."""
    return RedirectResponse("/bi/design/" + quote(_board_as_report(draft), safe=":"), status_code=307)

@router.get("/bi/design/theme/{draft:path}")
async def design_theme(request: Request, draft: str):
    """The theme designer in BI Studio (2.4.0): a theme item's colours, type and format defaults per kind of visual, with a preview; ``new`` makes one."""
    return _page(request, "rupaka/design_theme.html", "theme-designer", item=draft)

@router.get("/bi/design/{draft}")
async def design(request: Request, draft: str):
    """The report designer on one draft (a report item you may edit): the canvas, Fields, Visualizations, Filters, pages, YAML, preview and Check."""
    return _page(request, "rupaka/design.html", "designer", item=draft, canvas=canvas_installed())

@router.get("/bi/api/runs/events")
async def run_events(request: Request):
    """The person's runs as they change (ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 3.5): the server's SSE ``GET /api/v1/bi/runs/events`` relayed, ``hello`` then ``run`` events and
    the ``status`` heartbeat. The Runs tab, a run card and the rail's count listen to it; one stream per browser tab."""
    from fastapi.responses import StreamingResponse
    backend, me = request.app.state.backend, ident(request)

    async def events():
        try:
            async for event, data in backend.sse("/bi/runs/events", me):
                if await request.is_disconnected():
                    break
                yield f"event: {event}\ndata: {data}\n\n"
        except BackendError as e:
            yield f"event: gone\ndata: {json.dumps({'code': e.code, 'detail': e.detail})}\n\n"

    return StreamingResponse(events(), media_type="text/event-stream", headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"})

@router.post("/bi/api/runs/{run_id}/export")
async def run_export(request: Request, run_id: str):
    """A run's result as a file (CSV, Excel, Parquet, PDF), made by the server from the stored result: the bytes and their name passed through unchanged."""
    body = await json_body(request)
    try:
        content, headers = await request.app.state.backend.bi_file("POST", f"/runs/{quote(run_id, safe='')}/export", ident(request), body, wait=QUERY_WAIT_SECONDS)
    except BackendError as e:
        return _problem(e)
    kept = {k: v for k, v in headers.items() if k.lower() == "content-disposition"}
    kept["Cache-Control"] = "no-store"
    return Response(content, media_type=headers.get("content-type", "application/octet-stream"), headers=kept)

@router.get("/bi/run/{run_id}")
async def open_run(request: Request, run_id: str):
    """Where a run opens (the inbox's notice, Open in the Runs tab): a report's run on its report with ``?run=<id>`` (the visual drawn from the stored result), any
    other in the Runs tab with its drawer open. A run the person may not see opens the Runs tab, which says so."""
    me = getattr(request.state, "bi_me", None) or {}
    if not me.get("enabled"):
        return render(request, "rupaka/denied.html", status_code=403, screen="bi", bi_page="workspace")
    fallback = "/bi/w/me?tab=runs&run=" + quote(run_id, safe="")
    try:
        run = await request.app.state.backend.bi("GET", "/runs/" + quote(run_id, safe=""), ident(request))
    except BackendError:
        return RedirectResponse(fallback, status_code=303)
    href = str(((run or {}).get("source") or {}).get("href") or "")
    # a report's page with ?run=, never a full URL; the server's href of an MQ or SQL run (/bi/runs/<id>, the result grid of ARCHITECTURE.md §28 7.3)
    # is not a console page yet, so such a run opens in the Runs tab with its drawer (BIR-02)
    ok = href.startswith("/bi/r/") and "//" not in href
    return RedirectResponse(href if ok else fallback, status_code=303)

@router.get("/admin/bi/runs")
async def runs_admin(request: Request):
    """Admin → BI → Runs (ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 17.2): the gate now, what runs and waits, the result store, how honest the estimates are, how often the inline wait
    was enough. Drawn by ``drishti_rupaka-runs-admin.js`` from ``GET /api/v1/bi/admin/runs``; bi-admin only. State, sizes and nodes, never a value."""
    me = getattr(request.state, "bi_me", None) or {}
    if "bi-admin" not in (me.get("powers") or []):
        return render(request, "admin/forbidden.html", status_code=403)
    return render(request, "rupaka/runs_admin.html", screen="admin")

@router.get("/bi/api/admin/runs")
@router.post("/bi/api/admin/runs/{run_id}/cancel")
async def runs_admin_api(request: Request, run_id: str = ""):
    """The two administrator calls of Admin → BI → Runs, passed on as the signed-in user (the server checks bi-admin)."""
    params = {k: v for k, v in request.query_params.items() if k in ("node", "state", "user")}
    path = "/admin/runs" + (f"/{quote(run_id, safe='')}/cancel" if run_id else "")
    try:
        answer = await request.app.state.backend.bi(request.method, path, ident(request), {} if run_id else None, **params)
    except BackendError as e:
        return _problem(e)
    return JSONResponse(answer, status_code=202 if run_id else 200, headers={"Cache-Control": "no-store"})

@router.post("/bi/api/admin/runs/suggestions/{suggestion_id}/{verb}")
async def runs_suggestion(request: Request, suggestion_id: str, verb: str):
    """Accept or dismiss a rollup suggestion of Admin → BI → Runs (ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 8.3a), passed on as the signed-in user (the server checks bi-admin):
    accepting adds the drafted rollup to the model's draft, for review."""
    if verb not in ("accept", "dismiss"):
        return JSONResponse({"code": "DRS-9001", "detail": "no such BI path"}, status_code=404)
    try:
        answer = await request.app.state.backend.bi("POST", f"/admin/runs/suggestions/{quote(suggestion_id, safe='')}/{verb}", ident(request), {})
    except BackendError as e:
        return _problem(e)
    return JSONResponse(answer, headers={"Cache-Control": "no-store"})

@router.get("/bi/api/catalogue-tabs")
async def catalogue_tabs(request: Request):
    """The catalogue for one of its tabs (Reports · Boards · Models · Datasets · Python · All) with every tab's count (core/rupaka_catalogue_tabs.py)."""
    from plugins.rupaka.rupaka_catalogue_tabs import tabbed
    try:
        answer = await tabbed(request.app.state.backend, ident(request), dict(request.query_params))
    except BackendError as e:
        return _problem(e)
    return JSONResponse(answer, headers={"Cache-Control": "no-store"})
