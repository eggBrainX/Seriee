"""Seeding helpers for the uitest package via adb/run-as."""

from __future__ import annotations

import subprocess
from pathlib import Path
from typing import Optional

from . import config


def _run_adb(serial: str, *args: str) -> subprocess.CompletedProcess:
    cmd = ["adb"]
    if serial:
        cmd += ["-s", serial]
    cmd += list(args)
    return subprocess.run(cmd, capture_output=True, text=True)


def seed(serial: str, name: Optional[str] = None, fixture_path: Optional[Path] = None) -> None:
    """Seed app data for the uitest package.
    If fixture_path is provided, push it into the app files dir via run-as and a temp copy.
    If name is provided, look up scripts/ui_agent/fixtures/<name>.json (or .xml) and push/copy appropriately.
    This is a best-effort helper for the Python harness.
    """
    config.assert_safe_package(config.TEST_PACKAGE)
    if name is None and fixture_path is None:
        return
    if fixture_path is None:
        # try common extensions
        base = Path(__file__).resolve().parent / "fixtures" / str(name)
        if base.with_suffix(".json").exists():
            fixture_path = base.with_suffix(".json")
        elif base.with_suffix(".xml").exists():
            fixture_path = base.with_suffix(".xml")
        elif base.exists():
            fixture_path = base
        else:
            raise FileNotFoundError(f"No fixture found for name={name!r} in scripts/ui_agent/fixtures")
    fixture_path = Path(fixture_path)
    if not fixture_path.exists():
        raise FileNotFoundError(str(fixture_path))
    # Push to /data/local/tmp then copy into app files dir via run-as
    remote_tmp = f"/data/local/tmp/seriee_ui_seed_{fixture_path.name}"
    cp = _run_adb(serial, "push", str(fixture_path), remote_tmp)
    if cp.returncode != 0:
        raise RuntimeError(f"adb push failed: {cp.stderr}")
    # Copy into files dir
    dest = f"files/{fixture_path.name}"
    cp2 = _run_adb(serial, "shell", "run-as", config.TEST_PACKAGE, "sh", "-c", f"cp {remote_tmp} {dest}")
    if cp2.returncode != 0:
        # Try alternative: write via cat
        cp3 = _run_adb(serial, "shell", "run-as", config.TEST_PACKAGE, "sh", "-c", f"cat {remote_tmp} > {dest}")
        if cp3.returncode != 0:
            raise RuntimeError(f"run-as copy failed: {cp2.stderr} / {cp3.stderr}")
    # cleanup
    _run_adb(serial, "shell", "rm", "-f", remote_tmp)
