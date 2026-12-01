"""Client and catalog helpers for the UI agent harness."""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from . import config


@dataclass
class UiNode:
    text: str
    resource_id: str
    content_desc: str
    bounds: str
    clickable: bool
    enabled: bool


def load_catalog(catalog_path: Path | None = None) -> list[dict[str, Any]]:
    path = Path(catalog_path) if catalog_path is not None else Path(config.CATALOG_PATH)
    if not path.exists():
        # Try relative to repo root if running from elsewhere
        alt = Path.cwd() / path
        if alt.exists():
            path = alt
    with path.open("r", encoding="utf-8") as f:
        return json.load(f)


class Client:
    def __init__(self, serial: str | None = None, catalog_path: Path | None = None):
        self.serial = serial
        self.catalog_path = Path(catalog_path) if catalog_path is not None else Path(config.CATALOG_PATH)
        self._adapter_name = None

    @classmethod
    def connect(cls, serial: str | None = None, catalog: Path | None = None) -> "Client":
        c = cls(serial=serial, catalog_path=catalog)
        return c

    def reset(self, fixture_name: str | None = None) -> None:
        """Clear and seed the uitest app (hook for @Before)."""
        config.assert_safe_package(config.TEST_PACKAGE)
        # Optionally call seeding hooks here if needed
        try:
            from . import seeding
            if fixture_name:
                seeding.seed(self.serial or "", name=fixture_name)
        except Exception:
            # best effort in scaffold
            pass

    def dump(self) -> list[UiNode]:
        # Minimal stub: real implementation would call adb/u2
        return []

    def tap(self, node: UiNode) -> None:
        raise NotImplementedError("tap not implemented in this stub")

    def swipe(self, a: UiNode, b: UiNode) -> None:
        raise NotImplementedError("swipe not implemented in this stub")

    def input(self, node: UiNode, text: str) -> None:
        raise NotImplementedError("input not implemented in this stub")

    def screenshot(self, tag: str) -> Path:
        from . import report as _report
        run_id = "manual"
        out_dir = Path(config.ARTIFACTS_DIR) / run_id / "agent"
        out_dir.mkdir(parents=True, exist_ok=True)
        p = out_dir / f"{tag}.png"
        p.write_bytes(b"")
        return p
