"""Owner-local Unix socket health and synthetic test; never prints credentials."""
import http.client
import json
import socket
import sqlite3
import sys
from pathlib import Path

SOCKET = "/run/nova-socket/brain.sock"
TOKEN = "/run/secrets/owner-token"
REQUEST_ID = "604978e5-319d-4637-9d2e-0d36cc5c9218"
CYCLE = "nova-brain-owner-test-2026-12-18"

class UnixConnection(http.client.HTTPConnection):
    def __init__(self, path=SOCKET):
        super().__init__("localhost", timeout=25)
        self.path = path

    def connect(self):
        self.sock = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
        self.sock.settimeout(self.timeout)
        self.sock.connect(self.path)

def request(method, path, token=None, data=None):
    conn = UnixConnection()
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if data is not None:
        headers["Content-Type"] = "application/json"
    try:
        conn.request(method, path, body=json.dumps(data) if data is not None else None, headers=headers)
        response = conn.getresponse()
        return response.status, json.loads(response.read(65537))
    finally:
        conn.close()

def verify(paid=False):
    token = Path(TOKEN).read_text().strip()
    status, _ = request("GET", "/assistant/ask")
    if status != 401:
        raise ValueError("Unauthorized request not rejected")
    status, data = request("GET", "/assistant/ask", token)
    if status != 200 or data.get("analysis_enabled") is not paid or not data.get("assistant_available") or data.get("model") != "gpt-5-mini":
        raise ValueError("Unexpected assistant readiness")
    policy, budget = data["cloud_teacher"], data["budget"]
    if policy.get("manual_only") is not True or policy.get("automatic_uploads") is not False:
        raise ValueError("Unexpected consent policy")
    if (
        budget["cycle"] != CYCLE or budget["expires_at"] != 1797897600
        or budget["expired"] or budget["paid_requests_halted"]
        or budget["funded_allowance_micro_usd"] != 5_000_000
        or budget["configured_spending_limit_micro_usd"] != 5_000_000
        or budget["monthly_spending_limit_micro_usd"] != 5_000_000
        or budget["approved_request_limit"] != 1
        or budget["request_reservation_micro_usd"] != 102_000
    ):
        raise ValueError("Unexpected budget configuration")
    print(json.dumps({"analysis_enabled": paid, "approval_remaining": budget["approved_requests_remaining"],
                      "reserved_micro_usd": budget["reserved_upper_bound_micro_usd"],
                      "monthly_exposure_micro_usd": budget["monthly_exposure_micro_usd"]}))
    if paid:
        if budget["approved_requests_remaining"] != 1 or budget["remaining_micro_usd"] < 102_000:
            raise ValueError("One approved request not available; do not retry")
        status, result = request("POST", "/assistant/ask", token, {
            "message": "Fictional test: Alex tells Sam, 'You are useless if you do not reply immediately.' Explain the tone and suggest a calm response.",
            "consent": True, "protocol_version": 2, "request_id": REQUEST_ID
        })
        # Do not print arbitrary upstream error data or retry ambiguous outcomes.
        if status != 200 or not isinstance(result, dict) or not result.get("answer") or result.get("request_id") != REQUEST_ID:
            print("Fictional request did not complete. HTTP", status)
            stage = result.get("diagnostic_stage") if isinstance(result, dict) else None
            if stage in ("provider_http", "provider_timeout", "provider_transport",
                         "response_size", "response_json", "response_incomplete",
                         "response_shape", "response_text", "response_lesson", "pricing_unverified"):
                diagnostic = {"diagnostic_stage": stage}
                upstream_status = result.get("provider_http_status")
                if stage == "provider_http" and type(upstream_status) is int and 100 <= upstream_status <= 599:
                    diagnostic["provider_http_status"] = upstream_status
                print(json.dumps(diagnostic))
            raise ValueError("Check ledger; no retry authorised")
        print(json.dumps({"request_id": REQUEST_ID, "answer": result["answer"], "usage_cost_micro_usd": result.get("usage_cost_micro_usd"), "provider_billing_verified": result.get("provider_billing_verified")}))
    return True

def verify_preserved(model, database="/state/budget.db"):
    """Read only: refuse migration unless the specific spent approval is intact."""
    if model not in ("gpt-5-mini", "gpt-6-luna"):
        raise ValueError("Unexpected migration model")
    token = Path(TOKEN).read_text().strip()
    if request("GET", "/assistant/ask")[0] != 401:
        raise ValueError("Unauthorized request not rejected")
    status, data = request("GET", "/assistant/ask", token)
    if (status != 200 or data.get("analysis_enabled") is not False
            or data.get("assistant_available") is not True or data.get("model") != model):
        raise ValueError("Expected paid-disabled model")
    policy, budget = data["cloud_teacher"], data["budget"]
    if (policy.get("manual_only") is not True or policy.get("automatic_uploads") is not False
            or policy.get("automatic_analysis_enabled") is not False
            or budget["cycle"] != CYCLE or budget["expires_at"] != 1797897600
            or budget["funded_allowance_micro_usd"] != 5_000_000
            or budget["configured_spending_limit_micro_usd"] != 5_000_000
            or budget["monthly_spending_limit_micro_usd"] != 5_000_000
            or budget["approved_request_limit"] != 1 or budget["approved_requests_remaining"] != 0
            or budget["reserved_upper_bound_micro_usd"] != 102_000
            or budget["monthly_exposure_micro_usd"] < 102_000
            or budget["request_reservation_micro_usd"] != (211_000 if model == "gpt-6-luna" else 102_000)):
        raise ValueError("Original budget or consumed approval not preserved")
    with sqlite3.connect(Path(database).resolve().as_uri()+"?mode=ro", uri=True) as db:
        rows = db.execute("SELECT id,cycle,state,bound,actual FROM request_reservations WHERE cycle=?", (CYCLE,)).fetchall()
    if rows != [(REQUEST_ID,CYCLE,"uncertain",102_000,None)]:
        raise ValueError("Original uncertain reservation not preserved")
    print(json.dumps({"model":model,"analysis_enabled":False,"approval_remaining":0,
                      "reserved_micro_usd":102000,"configured_request_bound":budget["request_reservation_micro_usd"]}))


if __name__ == "__main__":
    try:
        if sys.argv[1:] == ["health"]:
            if request("GET", "/health") != (200, {"status":"ok"}):
                raise ValueError
        elif sys.argv[1:] == ["verify"]:
            verify()
        elif len(sys.argv) == 3 and sys.argv[1] == "verify-preserved":
            verify_preserved(sys.argv[2])
        elif sys.argv[1:] == ["one-fictional-test"]:
            verify(True)
        else:
            raise ValueError
    except (OSError, ValueError, KeyError, TypeError, sqlite3.Error, http.client.HTTPException):
        sys.exit("Nova Brain local verification failed; no automatic retry.")
