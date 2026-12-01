"""Case runner for the UI agent harness."""

from __future__ import annotations

from typing import Any, Dict


STEP_VERBS = {
    "find",
    "tap",
    "swipe",
    "input",
    "wait",
    "assert_text",
    "assert_visible",
    "assert_absent",
}


def _find_node(client: Any, step: Dict[str, Any]):
    # Try common key styles
    by = step.get("by") or step.get("selector_by") or step.get("selectorBy")
    value = step.get("value") or step.get("text") or step.get("desc") or step.get("content_desc") or step.get("id")
    if by is None and value is not None:
        # default to text if not specified
        by = "text"
    if by is None or value is None:
        raise ValueError(f"find/tap/wait/assert step missing selector: {step}")
    nodes = client.dump() if hasattr(client, "dump") else []
    by_l = str(by).lower()
    for n in nodes:
        if by_l in ("text",):
            if (getattr(n, "text", None) or "") == str(value):
                return n
        elif by_l in ("desc", "contentdesc", "content-desc"):
            if (getattr(n, "content_desc", None) or "") == str(value):
                return n
        elif by_l in ("id", "resource_id", "resource-id"):
            if (getattr(n, "resource_id", None) or "") == str(value):
                return n
        else:
            raise ValueError(f"Unsupported selector by='{by}'")
    return None


def run_case(case: Dict[str, Any], client: Any) -> Dict[str, Any]:
    cid = case.get("id", "unknown")
    steps = case.get("steps") or []
    if len(steps) == 0:
        return {"id": cid, "status": "skipped", "reason": "not yet implemented", "failed_step": None, "screenshot": None}

    for idx, step in enumerate(steps):
        verb = (step.get("verb") or "").strip()
        try:
            if verb not in STEP_VERBS:
                raise ValueError(f"Unknown verb: {verb!r}")

            if verb == "assert_visible":
                node = _find_node(client, step)
                if node is None:
                    raise AssertionError(f"Node not visible for step {idx}: {step}")
            elif verb == "assert_text":
                node = _find_node(client, step)
                if node is None:
                    raise AssertionError(f"Node not found for assert_text step {idx}: {step}")
                expected = step.get("expected") or step.get("value") or step.get("text")
                if expected is not None and (getattr(node, "text", None) != str(expected)):
                    raise AssertionError(f"Text mismatch at step {idx}: got {getattr(node,'text',None)!r}, expected {expected!r}")
            elif verb == "assert_absent":
                node = _find_node(client, step)
                if node is not None:
                    raise AssertionError(f"Expected absent but found node at step {idx}: {step}")
            elif verb == "tap":
                node = _find_node(client, step)
                if node is None:
                    raise AssertionError(f"Cannot tap; node not found at step {idx}: {step}")
                if hasattr(client, "tap"):
                    client.tap(node)
            elif verb == "input":
                node = _find_node(client, step)
                if node is None:
                    raise AssertionError(f"Cannot input; node not found at step {idx}: {step}")
                text = step.get("text") or step.get("value") or ""
                if hasattr(client, "input"):
                    client.input(node, str(text))
            elif verb == "wait":
                # Best-effort wait: try a few times
                import time
                timeout_ms = int(step.get("timeout_ms") or step.get("timeout") or 5000)
                deadline = time.time() + (timeout_ms / 1000.0)
                found = None
                while time.time() < deadline:
                    found = _find_node(client, step)
                    if found is not None:
                        break
                    time.sleep(0.2)
                if found is None:
                    raise AssertionError(f"Timeout waiting for node at step {idx}: {step}")
            elif verb == "find":
                node = _find_node(client, step)
                if node is None:
                    raise AssertionError(f"Not found at step {idx}: {step}")
            elif verb == "swipe":
                # Minimal: need from/to selectors
                from_node = _find_node(client, {**step, "by": step.get("from_by", step.get("by")), "value": step.get("from_value", step.get("value"))})
                to_node = _find_node(client, {**step, "by": step.get("to_by", step.get("by")), "value": step.get("to_value")})
                if from_node is None or to_node is None:
                    raise AssertionError(f"Swipe nodes not found at step {idx}")
                if hasattr(client, "swipe"):
                    client.swipe(from_node, to_node)
            else:
                raise ValueError(f"Unknown verb: {verb!r}")
        except AssertionError:
            shot = None
            if hasattr(client, "screenshot"):
                try:
                    shot = str(client.screenshot(f"fail_step{idx}"))
                except Exception:
                    shot = None
            return {"id": cid, "status": "failed", "failed_step": idx, "screenshot": shot}
        except Exception as e:
            shot = None
            if hasattr(client, "screenshot"):
                try:
                    shot = str(client.screenshot(f"fail_step{idx}"))
                except Exception:
                    shot = None
            # Unknown verbs or other errors -> record failing index per brief ("unknown verbs raise and record the failing index")
            return {"id": cid, "status": "failed", "failed_step": idx, "screenshot": shot, "error": str(e)}

    return {"id": cid, "status": "passed", "failed_step": None, "screenshot": None}
