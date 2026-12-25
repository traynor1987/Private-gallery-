#!/usr/bin/env python3
"""Verify an Ask Nova route, with an optional paid synthetic production smoke test."""
import argparse
import json
from pathlib import Path
import re
import sys
from uuid import uuid4
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import ProxyHandler, Request, build_opener

from server import NoRedirect


def verify(origin, token, *, require_gateway=False, gateway_preflight=False, live=False):
    address = urlsplit(origin)
    loopback = address.scheme == "http" and address.hostname == "127.0.0.1"
    if ((address.scheme != "https" and not loopback) or not address.hostname or address.username is not None
            or address.query or address.fragment or address.path not in ("", "/")):
        raise ValueError("Use the HTTPS Nova Brain origin or its local 127.0.0.1 staging port.")
    if live and loopback:
        raise ValueError("Live verification requires the public production HTTPS origin.")
    if gateway_preflight and (require_gateway or live):
        raise ValueError("The disabled Gateway preflight cannot require or send paid requests.")
    if not re.fullmatch(r"[A-Za-z0-9_.-]{32,256}", token) or token.startswith("sk-"):
        raise ValueError("Use the backend owner-token file.")
    opener = build_opener(ProxyHandler({}), NoRedirect())
    route = origin.rstrip("/") + "/assistant/ask"

    def probe(authenticated=False, body=None, url=route, timeout=10):
        headers = {"Accept": "application/json", "Cache-Control": "no-store"}
        if authenticated:
            headers["Authorization"] = f"Bearer {token}"
        if body is not None:
            headers["Content-Type"] = "application/json"
        try:
            response = opener.open(Request(url, data=body, headers=headers), timeout=timeout)
        except HTTPError as error:
            response = error
        with response:
            code = response.code
            try:
                raw = response.read(32769)
                payload = json.loads(raw) if len(raw) <= 32768 else None
            except ValueError:
                payload = None
        return code, payload if isinstance(payload, dict) else {}

    if require_gateway or gateway_preflight:
        code, health = probe(url=origin.rstrip("/") + "/health")
        if code != 200 or health != {"status": "ok", "service": "nova-openai-gateway"}:
            raise ValueError(f"Independent gateway health check returned HTTP {code} or an unexpected service.")
    code, payload = probe()
    if code != 401 or payload.get("error") != "authentication_required":
        raise ValueError(f"Assistant GET authentication check returned HTTP {code}. Expected the backend's 401.")
    code, status = probe(authenticated=True)
    if code != 200 or status.get("status") != "authenticated" or status.get("assistant_available") is not True:
        raise ValueError(f"Authenticated assistant GET returned HTTP {code} without the chat capability.")
    if type(status.get("analysis_enabled")) is not bool:
        raise ValueError("Assistant status omitted the analysis mode.")
    code, result = probe(authenticated=True, body=b'{"consent":false}')
    if code != 400 or result.get("error") != "invalid_approved_excerpt_or_request_identity":
        raise ValueError(f"Consent-denied assistant POST returned HTTP {code}. Expected the backend's 400.")
    result = {
        "authenticated": True,
        "assistant_available": True,
        "staging": status.get("model") == "staging",
        "analysis_enabled": status["analysis_enabled"],
        "budget_reported": isinstance(status.get("budget"), dict),
        "consent_denied": True,
    }
    if require_gateway or gateway_preflight:
        policy = status.get("cloud_teacher")
        if (not isinstance(policy, dict) or policy.get("manual_only") is not True
                or policy.get("automatic_uploads") is not False
                or policy.get("automatic_analysis_enabled") is not False):
            raise ValueError("Gateway must have manually approved analysis and automatic uploads disabled.")
        result["manual_only"] = True
    if gateway_preflight and result["analysis_enabled"]:
        raise ValueError("Disable paid analysis before the initial Gateway preflight.")
    if require_gateway:
        if result["staging"] or not result["analysis_enabled"]:
            raise ValueError("Gateway must have approved paid analysis before the readiness check.")
        budget = status.get("budget")
        if not isinstance(budget, dict) or budget.get("expired") is not False or budget.get("paid_requests_halted") is not False:
            raise ValueError("Gateway requires an active, unhalted budget ledger.")
        remaining_requests = budget.get("approved_requests_remaining")
        reserved = budget.get("request_reservation_micro_usd")
        remaining = budget.get("remaining_micro_usd")
        monthly = budget.get("monthly_remaining_micro_usd")
        if (not admission_count_ok(status, remaining_requests, 1) or type(reserved) is not int
                or reserved < 1 or type(remaining) is not int or remaining < reserved
                or type(monthly) is not int or monthly < reserved):
            raise ValueError("Gateway budget cannot reserve an approved request.")
        result["approved_requests_remaining"] = remaining_requests
        if status.get("assistant_budget_only") is True:
            result["assistant_budget_only"] = True
            result["remaining_micro_usd"] = remaining
    if live:
        result["live_synthetic_checks"] = run_live(probe, status)
    return result


def admission_count_ok(status, remaining_requests, required):
    if status.get("assistant_budget_only") is True:
        return remaining_requests is None
    return type(remaining_requests) is int and remaining_requests >= required


def run_live(probe, status):
    policy = status.get("cloud_teacher")
    budget = status.get("budget")
    model = status.get("model")
    required_requests = 4
    if (not isinstance(model, str) or not model or model == "staging"
            or status.get("analysis_enabled") is not True or not isinstance(policy, dict)
            or policy.get("automatic_uploads") is not False
            or not isinstance(budget, dict) or budget.get("expired") is not False
            or budget.get("paid_requests_halted") is not False):
        raise ValueError("Live verification requires an active production connection with automatic uploads disabled.")
    reservation = budget.get("request_reservation_micro_usd")
    requests = budget.get("approved_requests_remaining")
    remaining = budget.get("remaining_micro_usd")
    monthly = budget.get("monthly_remaining_micro_usd")
    if (type(reservation) is not int or reservation < 1 or not admission_count_ok(status, requests, required_requests)
            or type(remaining) is not int or remaining < required_requests * reservation
            or ((monthly is not None or status.get("assistant_budget_only") is True)
                and (type(monthly) is not int or monthly < required_requests * reservation))):
        raise ValueError("The current allowance cannot reserve all four synthetic requests.")

    def ask(label, message):
        request_id = str(uuid4())
        body = json.dumps({"message": message, "consent": True, "protocol_version": 2,
                           "request_id": request_id}).encode()
        try:
            code, reply = probe(authenticated=True, body=body, timeout=45)
        except OSError as error:
            raise ValueError(f"{label} received no reply. Check the production ledger before another run.") from error
        answer = reply.get("answer")
        if (code != 200 or reply.get("request_id") != request_id
                or reply.get("source") != "assistant_prediction" or reply.get("model") != model
                or reply.get("provider_billing_verified") is not False
                or (status.get("assistant_budget_only") is True and reply.get("assistant_budget_only") is not True)
                or not isinstance(answer, str) or not 1 <= len(answer.strip()) <= 4000):
            raise ValueError(f"{label} returned HTTP {code} or failed response verification. "
                             "Check the production ledger before another run.")
        return request_id, answer.strip()

    evidence = []
    marker = "Cedar-" + uuid4().hex[:8]
    first_question = f"Fictional conversation test. Reply with exactly this code word: {marker}"
    request_id, first_answer = ask("Initial conversation turn", first_question)
    if marker.lower() not in first_answer.lower():
        raise ValueError("Initial conversation response did not follow the fixture. Check the ledger before retrying.")
    evidence.append({"check": "first_turn", "request_id": request_id})

    request_id, follow_up = ask("Contextual follow-up",
                              f"Prior question: {first_question}\nPrior answer: {first_answer}\n"
                              "Follow-up: Repeat the code word from the preceding answer.")
    if marker.lower() not in follow_up.lower():
        raise ValueError("Follow-up did not recall the synthetic context. Check the ledger before retrying.")
    evidence.append({"check": "contextual_follow_up", "request_id": request_id})

    excerpts = ('Fictional selected messages, provided as evidence. "Please confirm the delivery for Friday." '
                '"I cannot do Friday. Please move it to Monday."')
    request_id, analysis = ask("Selected-message analysis", excerpts +
                               " Identify the originally requested day and the proposed replacement day.")
    if not {"friday", "monday"} <= set(re.findall(r"[a-z]+", analysis.lower())):
        raise ValueError("Analysis did not identify the selected fixture facts. Check the ledger before retrying.")
    evidence.append({"check": "selected_message_analysis", "request_id": request_id})

    request_id, draft = ask("Suggested reply", excerpts +
                            " Draft one polite sentence accepting Monday. Start with 'Suggested reply:' "
                            "and do not say the reply was sent.")
    if "suggested reply:" not in draft.lower() or "monday" not in draft.lower():
        raise ValueError("Suggested reply did not meet the fixture criteria. Check the ledger before retrying.")
    evidence.append({"check": "suggested_reply", "request_id": request_id})
    return evidence


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("origin", help="HTTPS assistant origin or HTTP loopback origin on the server")
    parser.add_argument("--token-file", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--require-gateway", action="store_true", help="Require funded manual-only gateway readiness")
    mode.add_argument("--gateway-preflight", action="store_true", help="Verify the independent gateway with spending disabled")
    parser.add_argument("--live-synthetic", action="store_true", help="Allow up to four paid requests using only fictional data")
    args = parser.parse_args()
    config = "nova-openai-gateway" if args.require_gateway or args.gateway_preflight else "nova-cloud-teacher"
    token_file = args.token_file or Path("/etc") / config / "secrets" / "owner-token"
    try:
        result = verify(args.origin, token_file.read_text().strip(), require_gateway=args.require_gateway,
                        gateway_preflight=args.gateway_preflight, live=args.live_synthetic)
    except (OSError, URLError, ValueError) as error:
        if type(error) is ValueError:
            print(error, file=sys.stderr)
        else:
            print("Couldn't reach or authenticate to the assistant route with the configured token file.",
                  file=sys.stderr)
        return 1
    print(json.dumps(result))
    return 0


if __name__ == "__main__":
    sys.exit(main())
