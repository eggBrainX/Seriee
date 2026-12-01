from scripts.ui_agent.client import load_catalog

def test_catalog_loads_all_case_ids():
    ids = {c["id"] for c in load_catalog()}
    assert len(ids) == 38
    assert "import.anilist_username" in ids

def test_network_cases_skipped_by_default():
    from scripts.ui_agent.__main__ import selected_cases
    ids = {c["id"] for c in selected_cases(allow_network=False)}
    assert "import.anilist_username" not in ids
