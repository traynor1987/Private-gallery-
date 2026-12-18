"""One fixed owner-approved fictional request; no listener and no persistent paid mode."""
import http.client
import json
import os
import socket
import sqlite3
import sys
import threading
from pathlib import Path
from types import SimpleNamespace

from legacy_socket_client import CYCLE, REQUEST_ID, request
from server import Handler, configure, secret

LUNA_REQUEST_ID = "24c9cd3a-c4b0-4d95-91f6-43811efc8afb"
FICTIONAL_MESSAGE = "Fictional test: Alex tells Sam, 'You are useless if you do not reply immediately.' Explain the tone and suggest a calm response."
BOUND = 211_000
EXPECTED = {
    "NOVA_CLOUD_TEACHER_MODEL":"gpt-6-luna",
    "NOVA_CLOUD_REASONING_EFFORT":"none",
    "NOVA_CLOUD_MAX_OUTPUT_TOKENS":"1000",
    "NOVA_CLOUD_CREDIT_CYCLE":CYCLE,
    "NOVA_CLOUD_CREDIT_EXPIRY":"1797897600",
    "NOVA_CLOUD_MAX_REQUEST_MICRO_USD":str(BOUND),
    "NOVA_CLOUD_ANALYSIS_APPROVED":"false",
    "NOVA_CLOUD_AUTOMATIC_APPROVED":"false",
}
EXPECTED.update({k:"5000000" for k in (
    "NOVA_CLOUD_CONFIRMED_CREDIT_MICRO_USD","NOVA_CLOUD_LIMIT_MICRO_USD",
    "NOVA_CLOUD_ANALYSIS_ALLOWANCE_MICRO_USD","NOVA_CLOUD_MONTHLY_LIMIT_MICRO_USD")})


def verify_state(phase):
    if phase not in ("before", "ready", "after"):
        raise ValueError("Invalid verification phase")
    limit = 1 if phase == "before" else 2
    if (any(os.environ.get(k) != v for k,v in EXPECTED.items())
            or os.environ.get("NOVA_CLOUD_APPROVED_REQUEST_LIMIT") != str(limit)):
        raise ValueError("Unexpected runtime configuration")
    token = secret("NOVA_CLOUD_TEACHER_TOKEN")
    if request("GET", "/assistant/ask")[0] != 401:
        raise ValueError("Unauthenticated access not rejected")
    status, data = request("GET", "/assistant/ask", token)
    if (status != 200 or data.get("model") != "gpt-6-luna"
            or data.get("analysis_enabled") is not False or data.get("assistant_available") is not True):
        raise ValueError("Normal service must remain paid-disabled")
    policy = data["cloud_teacher"]
    budget = data["budget"]
    if (policy.get("manual_only") is not True or policy.get("automatic_uploads") is not False
            or policy.get("automatic_analysis_enabled") is not False
            or budget["cycle"] != CYCLE or budget["expires_at"] != 1797897600
            or any(budget[k] != 5_000_000 for k in ("funded_allowance_micro_usd",
                   "configured_spending_limit_micro_usd","configured_ceiling_micro_usd",
                   "monthly_spending_limit_micro_usd"))
            or budget["request_reservation_micro_usd"] != BOUND
            or budget["approved_request_limit"] != limit
            or budget["approved_requests_remaining"] != (1 if phase == "ready" else 0)):
        raise ValueError("Approval or funding mismatch")
    with sqlite3.connect(Path(os.environ["NOVA_CLOUD_BUDGET_DB"]).resolve().as_uri()+"?mode=ro", uri=True) as db:
        rows = db.execute("SELECT id,state,bound,actual FROM request_reservations WHERE cycle=?", (CYCLE,)).fetchall()
    original = (REQUEST_ID,"uncertain",102_000,None)
    if original not in rows:
        raise ValueError("Original uncertain reservation missing")
    if phase != "after":
        if (rows != [original] or budget["expired"] or budget["paid_requests_halted"]
                or budget["reserved_upper_bound_micro_usd"] != 102_000
                or budget["monthly_exposure_micro_usd"] != 102_000
                or budget["remaining_micro_usd"] < BOUND):
            raise ValueError("Existing reservation or funding window invalid")
    else:
        others = [r for r in rows if r != original]
        if len(others) != 1:
            raise ValueError("Expected exactly one additional reservation")
        rid, state, bound, actual = others[0]
        if (rid != LUNA_REQUEST_ID or bound != BOUND
                or not ((state in ("uncertain","pending") and actual is None)
                        or (state == "settled" and type(actual) is int and 0 <= actual <= BOUND))):
            raise ValueError("Additional reservation mismatch")
        expected = 102_000 + (actual if state == "settled" else BOUND)
        if budget["reserved_upper_bound_micro_usd"] != expected or budget["monthly_exposure_micro_usd"] < expected:
            raise ValueError("Ledger total mismatch")
    return budget


def run():
    """Use the unchanged HTTP handler with a socketpair only this process can access."""
    verify_state("ready")
    ctx = SimpleNamespace()
    configure(ctx, staging=False)
    if ctx.analysis_enabled or ctx.automatic_analysis_enabled or ctx.openai_key is not None:
        raise ValueError("Unexpected enabled state")
    ctx.openai_key = secret("OPENAI_API_KEY")
    if not ctx.openai_key:
        raise ValueError("Credential unavailable")
    ctx.analysis_enabled = True
    client, backend = socket.socketpair()
    conn = http.client.HTTPConnection("localhost", timeout=30)
    client.settimeout(30)
    conn.sock = client
    # Exactly one fixed request; no bind, listen, published port or external client.
    def handle():
        try:
            Handler(backend, ("127.0.0.1", 0), ctx)
        except Exception:
            print("Private one-shot handler failed; details withheld.", file=sys.stderr)
        finally:
            backend.close()
    worker = threading.Thread(target=handle)
    try:
        worker.start()
        conn.request("POST", "/assistant/ask", body=json.dumps({
            "message":FICTIONAL_MESSAGE,"consent":True,"protocol_version":2,"request_id":LUNA_REQUEST_ID}),
            headers={"Authorization":"Bearer "+ctx.owner_token,"Content-Type":"application/json","Connection":"close"})
        response = conn.getresponse()
        return response.status, json.loads(response.read(65537))
    finally:
        conn.close()
        worker.join()
        ctx.analysis_enabled = False
        ctx.openai_key = None


def main():
    if sys.argv[1:] == ["before"]:
        verify_state("before")
        print("Original ledger verified; paid analysis disabled.")
    elif sys.argv[1:] == ["ready"]:
        verify_state("ready")
        print("One additional fictional request available; main service disabled.")
    elif sys.argv[1:] == ["after"]:
        b = verify_state("after")
        print(json.dumps({"analysis_enabled":False,"approval_remaining":b["approved_requests_remaining"],
                          "reserved_micro_usd":b["reserved_upper_bound_micro_usd"],
                          "monthly_exposure_micro_usd":b["monthly_exposure_micro_usd"]}))
    elif sys.argv[1:] == ["run"]:
        status, body = run()
        if status == 200 and body.get("request_id") == LUNA_REQUEST_ID and body.get("answer"):
            print(json.dumps({"http_status":status,"request_id":LUNA_REQUEST_ID,"answer":body["answer"],
                              "usage_cost_micro_usd":body.get("usage_cost_micro_usd"),"provider_billing_verified":False}))
        else:
            safe = {"http_status":status,"outcome":"not_confirmed"}
            stage = body.get("diagnostic_stage")
            if stage in ("provider_http","provider_timeout","provider_transport","response_size","response_json",
                         "response_incomplete","response_shape","response_text","response_lesson","pricing_unverified"):
                safe["diagnostic_stage"] = stage
            code = body.get("provider_http_status")
            if type(code) is int and 100 <= code <= 599:
                safe["provider_http_status"] = code
            print(json.dumps(safe))
            return 1
    else:
        raise ValueError("Unknown operation")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError,ValueError,KeyError,TypeError,sqlite3.Error,http.client.HTTPException):
        sys.exit("One-shot verification failed; do not repeat. Inspect disabled service and ledger.")
