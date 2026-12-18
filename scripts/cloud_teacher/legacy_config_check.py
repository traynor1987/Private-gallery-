"""Reject unsafe legacy Compose settings without printing values."""
import json
import sys

def validate(document):
    service = document["services"]["teacher"]
    env = service["environment"]
    if (service.get("ports") or service.get("network_mode") not in (None, "", "none")
            or env.get("NOVA_CLOUD_BIND") != "127.0.0.1"
            or env.get("NOVA_CLOUD_AUTOMATIC_APPROVED") != "false"
            or env.get("NOVA_CLOUD_ANALYSIS_APPROVED") not in ("false", "true")):
        raise ValueError
    if env["NOVA_CLOUD_ANALYSIS_APPROVED"] == "true":
        if (not env.get("NOVA_CLOUD_CREDIT_CYCLE")
                or int(env["NOVA_CLOUD_APPROVED_REQUEST_LIMIT"]) != 1
                or not 0 < int(env["NOVA_CLOUD_CONFIRMED_CREDIT_MICRO_USD"]) <= 5_000_000
                or not 0 < int(env["NOVA_CLOUD_ANALYSIS_ALLOWANCE_MICRO_USD"]) <= 5_000_000
                or not 0 < int(env["NOVA_CLOUD_LIMIT_MICRO_USD"]) <= 5_000_000
                or not 0 < int(env["NOVA_CLOUD_MONTHLY_LIMIT_MICRO_USD"]) <= 5_000_000):
            raise ValueError

if __name__ == "__main__":
    try:
        validate(json.load(sys.stdin))
    except (ValueError, KeyError, TypeError):
        sys.exit("Legacy configuration rejected; keep analysis disabled and review host/ledger policy.")
