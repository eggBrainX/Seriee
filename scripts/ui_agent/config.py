"""Shared configuration and safety guard for the UI agent harness."""

from pathlib import Path

TEST_PACKAGE = "com.seriee.app.uitest"
PRODUCTION_PACKAGE = "com.seriee.app"
CATALOG_PATH = Path("app/src/androidTest/assets/case-catalog.json")
ARTIFACTS_DIR = Path("artifacts/ui-agent")


def assert_safe_package(package: str) -> None:
    """Refuse to operate on anything but the isolated uiTest package."""
    if package != TEST_PACKAGE:
        raise ValueError(
            f"Refusing package {package!r}; only {TEST_PACKAGE!r} is safe to clear or install over"
        )
