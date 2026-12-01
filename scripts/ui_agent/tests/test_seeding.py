import pytest
from unittest.mock import patch, MagicMock
from pathlib import Path

from scripts.ui_agent import pickers, config


def test_stage_builds_exact_adb_command(tmp_path):
    src = tmp_path / "backup-v4.json"
    src.write_text('{"version":4}')
    fake_result = MagicMock()
    fake_result.returncode = 0
    fake_result.stderr = ""
    with patch("scripts.ui_agent.pickers.subprocess.run", return_value=fake_result) as mock_run:
        dest = pickers.stage("992f872", src)
    assert dest == "/sdcard/Download/SerieeUITest/backup-v4.json"
    # Should have called adb shell mkdir -p ... and adb push ...
    calls = [c.args[0] for c in mock_run.call_args_list]
    assert ["adb", "-s", "992f872", "shell", "mkdir", "-p", pickers.STAGE_DIR] in calls
    assert ["adb", "-s", "992f872", "push", str(src), "/sdcard/Download/SerieeUITest/backup-v4.json"] in calls


def test_stage_refuses_production_package(tmp_path):
    src = tmp_path / "x.json"
    src.write_text("{}")
    with pytest.raises(ValueError):
        pickers.stage("992f872", src, package=config.PRODUCTION_PACKAGE)
