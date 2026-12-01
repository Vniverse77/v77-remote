#!/usr/bin/env python3
"""Read-only probe of `agy acp` (Google Antigravity CLI): handshake + session/new only.

NEVER sends session/prompt (Google allows only human-driven prompts; no quota use).
Records every frame, optionally tries set_config_option/set_model/set_mode ONLY if advertised,
then shuts down. Usage: python3 scripts/probe-agy-acp.py [workdir]
Env: V77_AGY_BIN (default `agy`), PROBE_SECONDS (default 6).
"""
import json, os, shutil, subprocess, sys, tempfile, threading, time

AGY = os.environ.get("V77_AGY_BIN") or "agy"
CWD = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else tempfile.mkdtemp(prefix="agy-acp-probe-")
os.makedirs(CWD, exist_ok=True)
LOG = os.path.join(CWD, "agy-acp-probe-%d.jsonl" % time.time())
log = open(LOG, "w", encoding="utf-8")
HARD_TIMEOUT = 90
SETTLE = float(os.environ.get("PROBE_SECONDS", "6"))

proc = subprocess.Popen([AGY, "acp"], cwd=CWD, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                        stderr=open(os.path.join(CWD, "stderr.log"), "w"), text=True,
                        encoding="utf-8", errors="replace", bufsize=1)
results, events, nid = {}, [], 0


def send(obj):
    line = json.dumps(obj, ensure_ascii=False)
    log.write(">>> " + line + "\n"); log.flush()
    proc.stdin.write(line + "\n"); proc.stdin.flush()


def reader():
    for line in proc.stdout:
        line = line.strip()
        if not line:
            continue
        log.write("<<< " + line + "\n"); log.flush()
        try:
            msg = json.loads(line)
        except Exception:
            continue
        events.append(msg)
        if "id" in msg and "method" not in msg:
            results[msg["id"]] = msg
        elif "id" in msg and "method" in msg:  # server->client request: refuse, never grant
            send({"jsonrpc": "2.0", "id": msg["id"], "error": {"code": -32601, "message": "probe: unsupported"}})


threading.Thread(target=reader, daemon=True).start()
T0 = time.time()


def call(method, params, timeout=40):
    global nid
    nid += 1
    rid = nid
    assert method != "session/prompt", "probe must never prompt"
    send({"jsonrpc": "2.0", "id": rid, "method": method, "params": params})
    end = time.time() + timeout
    while time.time() < end and time.time() - T0 < HARD_TIMEOUT:
        if rid in results:
            return results[rid]
        time.sleep(0.05)
    return {"error": {"message": "TIMEOUT"}}


def show(t, o):
    print("\n=== %s\n%s" % (t, json.dumps(o, ensure_ascii=False, indent=2)[:6000]))


findings = {}
try:
    init = call("initialize", {"protocolVersion": 1,
                               "clientCapabilities": {"fs": {"readTextFile": False, "writeTextFile": False}}})
    show("initialize", init); findings["initialize"] = init
    new = call("session/new", {"cwd": CWD, "mcpServers": []})
    show("session/new", new); findings["session/new"] = new
    res = new.get("result") or {}
    sid = res.get("sessionId")
    time.sleep(SETTLE)  # collect trailing notifications
    findings["notifications"] = [e for e in events if "method" in e]
    show("notifications after session/new", findings["notifications"])
    if sid:
        for opt in res.get("configOptions") or []:
            vals = [o.get("value") for o in (opt.get("options") or []) if isinstance(o, dict) and "value" in o]
            cur = opt.get("currentValue")
            if opt.get("id") in ("model", "effort", "reasoning_effort", "mode") and vals:
                # re-set the CURRENT value: proves switchability without changing anything
                r = call("session/set_config_option", {"sessionId": sid, "configId": opt["id"], "value": cur})
                show("set_config_option(%s=%s)" % (opt["id"], cur), r)
                findings["set_%s" % opt["id"]] = r
        caps = (res.get("models") or {}), (res.get("modes") or {})
        if caps[0].get("currentModelId"):
            r = call("session/set_model", {"sessionId": sid, "modelId": caps[0]["currentModelId"]})
            show("set_model(current)", r); findings["set_model"] = r
        if caps[1].get("currentModeId"):
            r = call("session/set_mode", {"sessionId": sid, "modeId": caps[1]["currentModeId"]})
            show("set_mode(current)", r); findings["set_mode"] = r
        call("session/close", {"sessionId": sid}, timeout=5)
finally:
    try: proc.stdin.close()
    except Exception: pass
    try: proc.wait(timeout=5)
    except Exception: proc.kill()
    with open(os.path.join(CWD, "findings.json"), "w") as f:
        json.dump(findings, f, ensure_ascii=False, indent=2)
    log.close()
    print("\nlog:", LOG, "\nworkdir:", CWD)
