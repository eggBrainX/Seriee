import subprocess, sys

def test_doctor_reports_exit_code_on_missing_device():
    out = subprocess.run([sys.executable, "-m", "scripts.ui_agent", "doctor",
                          "--serial", "no-such-device"], capture_output=True, text=True)
    assert out.returncode == 2
    assert out.stdout.strip().startswith("{")
