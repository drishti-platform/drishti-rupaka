# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL. See the LICENSE file at the root of this repository.
"""The host's settings: config/rupaka.yaml, overridden by RUPAKA_* environment variables. The token is never a setting: only the NAME of its variable is."""
from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path
from typing import Mapping, Optional

import yaml

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_CONFIG = ROOT / "config" / "rupaka.yaml"
SECRET_KEYS = ("token", "secret", "password", "apikey", "api_key")


class ConfigError(Exception):
    """The configuration cannot be used; the message says what to change."""


@dataclass(frozen=True)
class Config:
    product: str
    copyright: str
    host: str
    port: int
    url: str
    token_env: str
    timeout: float
    dashboards: Path
    data: Path
    source: Path

    @property
    def run_dir(self) -> Path:
        return self.data / "run"

    @property
    def log_dir(self) -> Path:
        return self.data / "logs"

    def token(self, env: Optional[Mapping[str, str]] = None) -> str:
        """The personal API token from the environment, "" when it is not set. Never logged, never returned to a page."""
        return str((os.environ if env is None else env).get(self.token_env) or "").strip()


def _secret_keys(node, path=""):
    if isinstance(node, dict):
        for k, v in node.items():
            here = f"{path}.{k}" if path else str(k)
            if str(k).lower() in SECRET_KEYS and v not in (None, ""):
                yield here
            yield from _secret_keys(v, here)


def load(path: Optional[Path] = None, env: Optional[Mapping[str, str]] = None) -> Config:
    env = os.environ if env is None else env
    p = Path(path or env.get("RUPAKA_CONFIG") or DEFAULT_CONFIG).expanduser().resolve()
    if not p.is_file():
        raise ConfigError(f"no configuration at {p}: copy standalone/config/rupaka.yaml and pass it with --config")
    doc = yaml.safe_load(p.read_text(encoding="utf-8")) or {}
    bad = list(_secret_keys(doc))
    if bad:
        raise ConfigError(f"{p} holds a secret in {', '.join(bad)}: put the token in the environment variable named by drishti.token_env, never in a file")
    d = doc.get("drishti") or {}
    base = p.parent.parent

    def anchored(name: str, default: str) -> Path:
        q = Path(str(doc.get(name) or default)).expanduser()
        return q if q.is_absolute() else base / q

    url = str(env.get("RUPAKA_DRISHTI_URL") or d.get("url") or "").rstrip("/")
    if not url.startswith(("http://", "https://")):
        raise ConfigError("drishti.url (or RUPAKA_DRISHTI_URL) must be the address of a Drishti server, such as http://127.0.0.1:18480")
    try:
        port = int(env.get("RUPAKA_PORT") or doc.get("port") or 18990)
    except ValueError as e:
        raise ConfigError("port must be a number") from e
    return Config(
        product=str(doc.get("product") or "Drishti Rupaka"),
        copyright=str(doc.get("copyright") or ""),
        host=str(env.get("RUPAKA_HOST") or doc.get("host") or "127.0.0.1"),
        port=port,
        url=url,
        token_env=str(d.get("token_env") or "RUPAKA_DRISHTI_TOKEN"),
        timeout=float(d.get("timeout_seconds") or 60),
        dashboards=anchored("dashboards", "dashboards"),
        data=anchored("data", "data"),
        source=p,
    )
