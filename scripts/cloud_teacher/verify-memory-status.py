#!/usr/bin/env python3
"""Read-only VPS memory admission verifier; run by the owner on the authorised host.

This script performs GET only. The bearer is read from a private local file,
used only against the already documented Nova Brain HTTPS origin or its private
loopback backend, never printed, and never follows redirects/proxies. It does
not send any memory, perform POST, grant approval, or check paid analysis.
"""
import argparse
import json
import os
from pathlib import Path
import ssl
import stat
import sys
from urllib.error import HTTPError
from urllib.request import HTTPRedirectHandler, HTTPSHandler, ProxyHandler, Request, build_opener

ORIGINS = ("http://127.0.0.1:8787", "https://brain.jamestraynor.co.uk")
CAPABILITY = {"status": "authenticated", "service": "nova-memory-sync",
              "protocol": 1, "enabled": True, "sealed_only": True, "paid_ai": False}


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def private_token(path):
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW)
    with os.fdopen(fd, "r", encoding="ascii") as handle:
        info = os.fstat(handle.fileno())
        if not stat.S_ISREG(info.st_mode) or info.st_mode & 0o077 or info.st_size > 258:
            raise ValueError("Token must be an owner-only regular file")
        value = handle.read(259).strip()
    if not 32 <= len(value) <= 256 or value.startswith("sk-") or not all(33 <= ord(c) <= 126 for c in value):
        raise ValueError("Invalid independent token")
    return value


def unique_fields(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("Duplicate capability field")
        result[key] = value
    return result


def exact_capability(value):
    return (type(value) is dict and value.keys() == CAPABILITY.keys()
            and all(type(value[key]) is type(expected) and value[key] == expected
                    for key, expected in CAPABILITY.items()))


def get(opener, origin, token=None):
    headers = {"Accept": "application/json", "Cache-Control": "no-store"}
    if token is not None:
        headers["Authorization"] = "Bearer " + token
    req = Request(origin + "/memory/status", method="GET", headers=headers)
    try:
        response = opener.open(req, timeout=8)
    except HTTPError as failure:
        response = failure
    with response:
        status = response.code
        body = response.read(2049)
        if len(body) > 2048:
            raise ValueError("Oversized capability")
        if status == 200:
            value = json.loads(body, object_pairs_hook=unique_fields)
        else:
            value = None
        return status, value


def verify(origin, token_file, expected):
    if origin not in ORIGINS or expected not in ("enabled", "disabled"):
        raise ValueError("Unexpected verifier destination or expectation")
    opener = build_opener(ProxyHandler({}), NoRedirect(),
                          HTTPSHandler(context=ssl.create_default_context()))
    anonymous, _ = get(opener, origin)
    if expected == "disabled" and anonymous == 404:
        # A missing proxy route is unavailable, not evidence of authenticated
        # backend state. No token was read or sent.
        return {"expected": "disabled", "route_reachable": False, "authenticated": False,
                "capability_enabled": False, "memory_sent": False}
    if anonymous != 401:
        raise ValueError("Unauthenticated route not denied")
    token = private_token(token_file)
    status, capability = get(opener, origin, token)
    if expected == "enabled" and status == 200 and exact_capability(capability):
        return {"expected": "enabled", "route_reachable": True, "authenticated": True,
                "capability_enabled": True, "memory_sent": False}
    if expected == "disabled" and status == 404:
        return {"expected": "disabled", "route_reachable": True, "authenticated": True,
                "capability_enabled": False, "memory_sent": False}
    raise ValueError("Capability did not match expectation")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--origin", choices=ORIGINS, default=ORIGINS[0])
    parser.add_argument("--token-file", type=Path,
                        default=Path("/etc/nova-cloud-teacher/secrets/owner-token"))
    parser.add_argument("--expect", choices=("enabled", "disabled"), default="disabled")
    args = parser.parse_args()
    try:
        print(json.dumps(verify(args.origin, args.token_file, args.expect), sort_keys=True))
    except Exception:
        print("Memory status was not verified; no memory sent; details withheld.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
