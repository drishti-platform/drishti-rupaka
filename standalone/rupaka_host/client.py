# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The one client of a Drishti server's published API (HTTP, JSON, `Authorization: Bearer <personal API token>`) for this host.

The host holds no copy of the data and asks nothing a second way: the catalogue is `GET /api/v1/bi/catalogue`, a model query `POST /api/v1/bi/mq`, and the panels of
a Sutra `POST /api/v1/bi/sutra/ask`, the server's own LoweredHost (the function the fold proof runs), so every figure is the server's, as the person the token names, with
their row rules and masks. The token is read per call from the environment variable named in the configuration and goes nowhere but the Authorization header."""
from __future__ import annotations

import json
import urllib.error
import urllib.request
from typing import Any, Optional

from .config import Config


class DrishtiError(Exception):
    """Drishti did not answer, or refused: `status` (0 for no answer), `code` (a DRS code when the server gave one) and a message in words."""

    def __init__(self, status: int, message: str, code: str = ""):
        super().__init__(message)
        self.status = status
        self.code = code


class DrishtiClient:
    def __init__(self, config: Config):
        self.config = config

    def _call(self, method: str, path: str, body: Optional[dict] = None) -> Any:
        token = self.config.token()
        if not token:
            raise DrishtiError(0, f"no token: set the environment variable {self.config.token_env} to a personal API token (drk_...) of the Drishti user this host reads as")
        data = None if body is None else json.dumps(body).encode("utf-8")
        req = urllib.request.Request(self.config.url + path, data=data, method=method,
                                     headers={"Authorization": "Bearer " + token, "Accept": "application/json", **({"Content-Type": "application/json"} if data else {})})
        try:
            with urllib.request.urlopen(req, timeout=self.config.timeout) as r:
                return json.loads(r.read().decode("utf-8") or "null")
        except urllib.error.HTTPError as e:
            detail, code = "", ""
            try:
                doc = json.loads(e.read().decode("utf-8"))
                detail, code = str(doc.get("detail") or doc.get("title") or ""), str(doc.get("code") or "")
            except (ValueError, OSError):
                pass
            raise DrishtiError(e.code, detail or f"Drishti answered {e.code} for {path}", code) from None
        except (urllib.error.URLError, OSError, TimeoutError) as e:
            raise DrishtiError(0, f"Drishti at {self.config.url} did not answer: {getattr(e, 'reason', e)}") from None

    def catalogue(self) -> dict:
        """The BI catalogue as the token's user sees it: `{total, items: [...]}`."""
        return self._call("GET", "/api/v1/bi/catalogue")

    def item(self, item_id: str) -> dict:
        return self._call("GET", "/api/v1/bi/items/" + urllib.request.quote(item_id, safe=":"))

    def mq(self, query: dict) -> dict:
        """One model query (the model query language) answered by the server as the token's user."""
        return self._call("POST", "/api/v1/bi/mq", query)

    def values(self, sutra: str, control: str, controls: Optional[dict] = None, date: Optional[str] = None) -> list:
        """The values a control of a Sutra lists for the token's user: the server's own list (`POST /api/v1/bi/sutra/values`, the query a report's slicer lists through: the control's field,
        the document's filters, every other control as a slot). This host writes no query."""
        body: dict = {"sutra": sutra, "control": control}
        if controls:
            body["controls"] = controls
        if date:
            body["date"] = date
        return list(self._call("POST", "/api/v1/bi/sutra/values", body).get("values", []))

    def ask(self, sutra: str, panels: Optional[list] = None, controls: Optional[dict] = None, date: Optional[str] = None) -> dict:
        """The answers of the panels of a Sutra: `{sutra, panels: [{id, kind, columns, rows, marks, mq} | {id, error}]}`."""
        body: dict = {"sutra": sutra}
        if panels:
            body["panels"] = list(panels)
        if controls:
            body["controls"] = controls
        if date:
            body["date"] = date
        return self._call("POST", "/api/v1/bi/sutra/ask", body)

    def status(self) -> dict:
        """`{configured, ok, message}` for the page banner: a configured Drishti that does not answer is never silent."""
        if not self.config.token():
            return {"configured": False, "ok": False, "message": f"set {self.config.token_env} to a personal API token of the Drishti user"}
        try:
            n = self.catalogue().get("total", 0)
            return {"configured": True, "ok": True, "message": f"reading {self.config.url}: {n} catalogue items"}
        except DrishtiError as e:
            return {"configured": True, "ok": False, "message": str(e)}
