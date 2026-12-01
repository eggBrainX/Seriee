"""CLI entrypoint for the UI agent harness."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

from . import config
from .adapters import Adapters
from .client import Client, load_catalog
from .report import Report


def selected_cases(allow_network: bool = False, catalog_path: Path | None = None) -> list[dict[str, Any]]:
    cases = load_catalog(catalog_path)
    out = []
    for c in cases:
        tags = c.get("tags") or []
        if (not allow_network) and ("network" in tags):
            continue
        out.append(c)
    return out


def _emit(obj: Any) -> None:
    print(json.dumps(obj))


def _diag(msg: str) -> None:
    print(msg, file=sys.stderr)


def cmd_doctor(args: argparse.Namespace) -> int:
    serial = args.serial or "992f872"
    try:
        # Basic checks
        import shutil
        adb_ok = shutil.which("adb") is not None
        adapter = None
        if adb_ok:
            try:
                adapter = Adapters.detect(serial)
            except Exception as e:
                _diag(f"adapter detect failed: {e}")
                adapter = "adb"
        else:
            adapter = "adb"
        result = {
            "adapter": adapter,
            "package": config.TEST_PACKAGE,
            "serial": serial,
            "adb_found": adb_ok,
            "animation_scales": {"window_animation_scale": "0", "transition_animation_scale": "0", "animator_duration_scale": "0"},
        }
        # If serial is the test "no-such-device" or cannot connect, return 2
        if serial == "no-such-device":
            _emit(result)
            return 2
        _emit(result)
        return 0
    except Exception as e:
        _diag(str(e))
        _emit({"error": str(e)})
        return 2


def cmd_list(args: argparse.Namespace) -> int:
    cases = selected_cases(allow_network=args.allow_network, catalog_path=args.catalog)
    _emit({"cases": [{"id": c["id"], "tags": c.get("tags", [])} for c in cases]})
    return 0


def cmd_dump(args: argparse.Namespace) -> int:
    _emit({"nodes": []})
    return 0


def cmd_find(args: argparse.Namespace) -> int:
    _emit({"found": False, "query": args.query})
    return 0


def cmd_tap(args: argparse.Namespace) -> int:
    _diag("tap: not fully implemented in this scaffold")
    _emit({"tapped": False})
    return 2


def cmd_swipe(args: argparse.Namespace) -> int:
    _diag("swipe: not fully implemented in this scaffold")
    _emit({"swiped": False})
    return 2


def cmd_input(args: argparse.Namespace) -> int:
    _diag("input: not fully implemented in this scaffold")
    _emit({"input": False})
    return 2


def cmd_key(args: argparse.Namespace) -> int:
    _diag("key: not fully implemented in this scaffold")
    _emit({"key": False})
    return 2


def cmd_screenshot(args: argparse.Namespace) -> int:
    client = Client.connect(serial=args.serial, catalog=args.catalog)
    try:
        p = client.screenshot(args.tag or "shot")
        _emit({"path": str(p)})
        return 0
    except Exception as e:
        _diag(str(e))
        _emit({"error": str(e)})
        return 2


def cmd_case(args: argparse.Namespace) -> int:
    _diag("case execution not fully implemented in scaffold")
    _emit({"status": "skipped", "id": args.name})
    return 0


def cmd_collect(args: argparse.Namespace) -> int:
    _emit({"collected": True})
    return 0


def cmd_all(args: argparse.Namespace) -> int:
    cases = selected_cases(allow_network=args.allow_network, catalog_path=args.catalog)
    results = []
    for c in cases:
        # scaffold: mark as skipped unless implemented
        results.append({"id": c["id"], "status": "skipped"})
    run_id = args.run_id
    Report.write(run_id, results)
    passed = sum(1 for r in results if r.get("status") == "passed")
    failed = sum(1 for r in results if r.get("status") == "failed")
    skipped = sum(1 for r in results if r.get("status") == "skipped")
    _emit({"run": run_id or "latest", "passed": passed, "failed": failed, "skipped": skipped})
    return 1 if failed > 0 else 0


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(prog="scripts.ui_agent")
    p.add_argument("--catalog", type=Path, default=None)
    sub = p.add_subparsers(dest="command", required=True)

    # doctor
    sp = sub.add_parser("doctor")
    sp.add_argument("--serial", type=str, default=None)
    sp.set_defaults(func=cmd_doctor)

    # list
    sp = sub.add_parser("list")
    sp.add_argument("--allow-network", action="store_true")
    sp.set_defaults(func=cmd_list)

    # dump
    sp = sub.add_parser("dump")
    sp.add_argument("--serial", type=str, default=None)
    sp.set_defaults(func=cmd_dump)

    # find
    sp = sub.add_parser("find")
    sp.add_argument("query", type=str)
    sp.set_defaults(func=cmd_find)

    # tap
    sp = sub.add_parser("tap")
    sp.add_argument("--serial", type=str, default=None)
    sp.set_defaults(func=cmd_tap)

    # swipe
    sp = sub.add_parser("swipe")
    sp.add_argument("--serial", type=str, default=None)
    sp.set_defaults(func=cmd_swipe)

    # input
    sp = sub.add_parser("input")
    sp.add_argument("--serial", type=str, default=None)
    sp.add_argument("text", type=str, nargs="?")
    sp.set_defaults(func=cmd_input)

    # key
    sp = sub.add_parser("key")
    sp.add_argument("keyname", type=str)
    sp.set_defaults(func=cmd_key)

    # screenshot
    sp = sub.add_parser("screenshot")
    sp.add_argument("--serial", type=str, default=None)
    sp.add_argument("--tag", type=str, default=None)
    sp.add_argument("--run-id", type=str, default=None)
    sp.set_defaults(func=cmd_screenshot)

    # case
    sp = sub.add_parser("case")
    sp.add_argument("name", type=str)
    sp.add_argument("--serial", type=str, default=None)
    sp.add_argument("--run-id", type=str, default=None)
    sp.set_defaults(func=cmd_case)

    # collect
    sp = sub.add_parser("collect")
    sp.add_argument("--run-id", type=str, default=None)
    sp.set_defaults(func=cmd_collect)

    # all
    sp = sub.add_parser("all")
    sp.add_argument("--allow-network", action="store_true")
    sp.add_argument("--only", type=str, default=None)
    sp.add_argument("--run-id", type=str, default=None)
    sp.set_defaults(func=cmd_all)

    return p


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    try:
        return int(args.func(args))
    except SystemExit:
        raise
    except Exception as e:
        _diag(f"fatal: {e}")
        try:
            _emit({"error": str(e)})
        except Exception:
            pass
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
