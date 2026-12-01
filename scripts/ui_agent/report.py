"""Write run reports (results.json + markdown summary)."""

from __future__ import annotations

import json
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from . import config


class Report:
    @staticmethod
    def write(run_id: str | None, results: list[dict[str, Any]]) -> Path:
        if not run_id:
            run_id = datetime.now(timezone.utc).strftime("%Y%m%d-%H%M%S")
        out_dir = Path(config.ARTIFACTS_DIR) / run_id / "agent"
        out_dir.mkdir(parents=True, exist_ok=True)
        results_path = out_dir / "results.json"
        with results_path.open("w", encoding="utf-8") as f:
            json.dump({"run_id": run_id, "results": results}, f, indent=2)
        # markdown summary
        passed = sum(1 for r in results if r.get("status") == "passed")
        failed = sum(1 for r in results if r.get("status") == "failed")
        skipped = sum(1 for r in results if r.get("status") == "skipped")
        md_lines = [
            f"# UI Agent Report ({run_id})",
            "",
            f"- passed: {passed}",
            f"- failed: {failed}",
            f"- skipped: {skipped}",
            "",
            "## Results",
        ]
        for r in results:
            md_lines.append(f"- {r.get('id', 'unknown')}: {r.get('status', 'unknown')}")
        (out_dir / "summary.md").write_text("\n".join(md_lines) + "\n", encoding="utf-8")
        return results_path
