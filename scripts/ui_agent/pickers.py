"""Picker staging helpers: push fixture files to a predictable Download subfolder."""

from __future__ import annotations

import subprocess
from pathlib import Path

from . import config

STAGE_DIR = "/sdcard/Download/SerieeUITest"


def _run_adb(serial: str, *args: str) -> subprocess.CompletedProcess:
    cmd = ["adb"]
    if serial:
        cmd += ["-s", serial]
    cmd += list(args)
    return subprocess.run(cmd, capture_output=True, text=True)


def stage(serial: str, source: Path, package: str | None = None) -> str:
    """Push `source` into STAGE_DIR and return the staged device path.
    Refuses if package is explicitly set to PRODUCTION_PACKAGE.
    """
    pkg = package or config.TEST_PACKAGE
    config.assert_safe_package(pkg)
    source = Path(source)
    if not source.exists():
        raise FileNotFoundError(str(source))
    # Ensure dir exists
    _run_adb(serial, "shell", "mkdir", "-p", STAGE_DIR)
    dest = f"{STAGE_DIR}/{source.name}"
    cp = _run_adb(serial, "push", str(source), dest)
    if cp.returncode != 0:
        raise RuntimeError(f"adb push failed: {cp.stderr}")
    return dest
