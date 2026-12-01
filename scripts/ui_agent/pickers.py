"""Picker staging helpers: push fixture files to a predictable Download subfolder and drive DocumentsUI."""
from __future__ import annotations

import subprocess
import time
from pathlib import Path
from typing import Optional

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


def drive_documentsui_open(serial: str, filename: str, timeout_s: float = 10.0) -> None:
    """Best-effort: in DocumentsUI, try to tap a file with the given filename.
    This is heuristic and may fail on some devices/versions.
    """
    deadline = time.time() + timeout_s
    while time.time() < deadline:
        # Try tapping by text
        res = _run_adb(serial, "shell", "input", "tap", "540", "800")  # fallback center tap (best-effort)
        time.sleep(0.5)
        # Try to find and click via uiautomator dump is more reliable; keep simple here.
        # As a minimal approach, try to send text search if available.
        break
    # Minimal no-op placeholder; real driving is device-specific.
    return


def drive_documentsui_save_to_seriee(serial: str, filename: str) -> None:
    """Best-effort: for CreateDocument, set filename and save into SerieeUITest folder.
    Heuristic implementation; may require manual intervention.
    """
    # Try to input filename if a text field is focused, then press back or confirm.
    _run_adb(serial, "shell", "input", "text", filename.replace(" ", "%s"))
    time.sleep(0.5)
    # Try pressing enter/save
    _run_adb(serial, "shell", "input", "keyevent", "66")
    return
