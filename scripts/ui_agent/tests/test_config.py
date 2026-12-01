import pytest
from scripts.ui_agent import config

def test_test_package_is_isolated():
    assert config.TEST_PACKAGE == "com.seriee.app.uitest"

def test_refuses_production_package():
    with pytest.raises(ValueError):
        config.assert_safe_package("com.seriee.app")

def test_accepts_test_package():
    config.assert_safe_package("com.seriee.app.uitest")
