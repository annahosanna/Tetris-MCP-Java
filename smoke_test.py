#!/usr/bin/env python3
"""
Python 3.9.6 smoke test for the stateless Tetris MCP server.
Uses only the Python standard library (urllib, json, sys).
"""

import json
import sys
import urllib.error
import urllib.request
from typing import Any, Dict, Optional

MCP_URL = "http://localhost:8080/mcp"


def rpc_call(
    method: str, params: Optional[Dict[str, Any]], req_id: int
) -> Dict[str, Any]:
    """Send a single JSON-RPC 2.0 POST request to the MCP server."""
    payload: Dict[str, Any] = {
        "jsonrpc": "2.0",
        "id": req_id,
        "method": method,
    }
    if params is not None:
        payload["params"] = params

    body = json.dumps(payload).encode("utf-8")
    request = urllib.request.Request(
        MCP_URL,
        data=body,
        headers={
            "Content-Type": "application/json",
            "Accept": "application/json, text/event-stream",
        },
        method="POST",
    )

    try:
        with urllib.request.urlopen(request, timeout=10) as response:
            raw = response.read().decode("utf-8")
            return json.loads(raw)
    except urllib.error.HTTPError as exc:
        err_body = exc.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"HTTP {exc.code} from {MCP_URL}: {err_body}") from exc
    except urllib.error.URLError as exc:
        raise RuntimeError(f"Failed to connect to {MCP_URL}: {exc.reason}") from exc


def call_tool(name: str, arguments: Dict[str, Any], req_id: int) -> Dict[str, Any]:
    """Invoke an MCP tool via tools/call and return its result payload."""
    response = rpc_call(
        "tools/call",
        {"name": name, "arguments": arguments},
        req_id=req_id,
    )
    if "error" in response:
        raise RuntimeError(f"JSON-RPC error calling {name}: {response['error']}")
    return response["result"]


def print_tool_output(step_label: str, result: Dict[str, Any]) -> str:
    """Print the MCP server response and extract the updated state token."""
    print("=" * 72)
    print(f"STEP: {step_label}")
    print(f"isError: {result.get('isError')}")

    structured = result.get("structuredContent") or {}
    if structured:
        print("Structured Output:")
        print(f"  current_piece_type : {structured.get('current_piece_type')}")
        print(f"  rotation           : {structured.get('rotation')}")
        print(
            f"  piece_x, piece_y   : ({structured.get('piece_x')}, {structured.get('piece_y')})"
        )
        print(f"  score              : {structured.get('score')}")
        print(f"  lines_cleared      : {structured.get('lines_cleared')}")
        print(f"  turn               : {structured.get('turn')}")
        print(f"  game_over          : {structured.get('game_over')}")
        print(f"  state (truncated)  : {str(structured.get('state', ''))[:48]}...")
        print("Gameboard:")
        print(structured.get("gameboard", ""))
    else:
        for item in result.get("content", []):
            if item.get("type") == "text":
                print(item.get("text", ""))

    state_token = structured.get("state", "")
    if not state_token and not result.get("isError"):
        raise AssertionError(
            f"Expected non-empty 'state' token in structuredContent for {step_label}"
        )
    return state_token


def main() -> int:
    # 1. Verify tools/list includes help and all gameplay tools
    tools_resp = rpc_call("tools/list", {}, req_id=1)
    tool_names = [t["name"] for t in tools_resp.get("result", {}).get("tools", [])]
    print(f"Discovered MCP tools: {tool_names}")
    expected = {
        "help",
        "get_gameboard",
        "current_piece_type",
        "rotate_piece",
        "drop_piece",
    }
    missing = expected - set(tool_names)
    if missing:
        raise AssertionError(f"Missing expected tools: {missing}")

    # 2. Call help tool and validate instructions output
    help_res = call_tool("help", {}, req_id=2)
    assert not help_res.get("isError"), "help tool failed"
    help_structured = help_res.get("structuredContent") or {}
    instructions = help_structured.get("instructions", "")
    assert "OBJECTIVE:" in instructions and "GAME OVER CRITERIA:" in instructions, (
        "help tool missing expected sections"
    )
    print("=" * 72)
    print("STEP: 0. help")
    print(f"isError: {help_res.get('isError')}")
    print(f"Reported tools: {help_structured.get('tools')}")
    print(instructions.strip())

    # 3. Initialize game with get_gameboard (no state passed)
    init_res = call_tool("get_gameboard", {}, req_id=3)
    assert not init_res.get("isError"), "get_gameboard failed"
    state = print_tool_output("1. get_gameboard (new game)", init_res)

    # 4. Query current_piece_type using returned state token
    piece_res = call_tool("current_piece_type", {"state": state}, req_id=4)
    assert not piece_res.get("isError"), "current_piece_type failed"
    state = print_tool_output("2. current_piece_type", piece_res)

    # 5. Rotate piece clockwise
    rotate_res = call_tool(
        "rotate_piece",
        {"state": state, "direction": "clockwise"},
        req_id=5,
    )
    assert not rotate_res.get("isError"), "rotate_piece failed"
    state = print_tool_output("3. rotate_piece (clockwise)", rotate_res)

    # 6. Drop piece (shift left 2 columns and hard drop)
    drop_res = call_tool(
        "drop_piece",
        {"state": state, "delta_x": -2, "hard_drop": True},
        req_id=6,
    )
    assert not drop_res.get("isError"), "drop_piece failed"
    state = print_tool_output("4. drop_piece (delta_x=-2, hard_drop=True)", drop_res)

    # 7. Verify HMAC-SHA256 tamper detection rejects altered tokens
    tampered = ("A" if state[0] != "A" else "B") + state[1:]
    tamper_res = call_tool("rotate_piece", {"state": tampered}, req_id=7)
    print("=" * 72)
    print("STEP: 5. Tamper check (modified HMAC payload)")
    print(f"isError: {tamper_res.get('isError')}")
    print(f"content: {tamper_res.get('content')}")
    assert tamper_res.get("isError") is True, "Server accepted a tampered state token!"

    print("=" * 72)
    print("Smoke test passed.")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        print(f"SMOKE TEST FAILED: {exc}", file=sys.stderr)
        sys.exit(1)
