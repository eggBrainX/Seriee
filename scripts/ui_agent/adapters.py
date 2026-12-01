"""Device adapter detection and fallbacks."""

from __future__ import annotations

import shutil
import subprocess


class Adapters:
    @staticmethod
    def detect(serial: str) -> str:
        # Try to detect uiautomator2 availability quickly
        try:
            import uiautomator2  # type: ignore
        except Exception:
            # fallback to adb if adb exists
            if shutil.which("adb"):
                return "adb"
            return "adb"
        # If uiautomator2 importable, prefer it (real check would connect)
        if shutil.which("adb") is None:
            return "uiautomator2"
        # Basic heuristic: try a quick adb devices check
        try:
            res = subprocess.run(
                ["adb", "-s", serial, "get-state"],
                capture_output=True,
                text=True,
                timeout=5,
            )
            if res.returncode != 0:
                return "adb"
        except Exception:
            return "adb"
        return "uiautomator2"
