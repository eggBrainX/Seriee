def test_run_case_reports_failed_step():
    from scripts.ui_agent.cases import run_case

    class FakeClient:
        def __init__(self, nodes):
            self.nodes = nodes

        def dump(self):
            return self.nodes

    case = {
        "id": "onboarding.first_run",
        "steps": [{"verb": "assert_visible", "value": "Welcome"}],
    }
    fake = FakeClient(nodes=[])
    result = run_case(case, fake)
    assert result["id"] == "onboarding.first_run"
    assert result["status"] == "failed"
    assert result["failed_step"] == 0
