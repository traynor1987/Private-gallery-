"""Fail-closed host network namespace witness; no Android credentials or payloads."""
import json
import os
from pathlib import Path
import re
import subprocess
import time


def require(condition, message):
    if not condition:
        raise ValueError(message)


def validate_topology(links, routes):
    require(len(links) == 1 and links[0].get("ifname") == "lo"
            and "LOOPBACK" in links[0].get("flags", [])
            and "UP" in links[0].get("flags", []), "Not a loopback-only network namespace")
    require(all(r.get("dev") == "lo" and r.get("type") in {"local", "broadcast"}
                and "gateway" not in r and r.get("dst") != "default" for r in routes),
            "Unexpected route in offline namespace")


def witness():
    ns = os.readlink("/proc/self/ns/net")
    require(ns == os.environ.get("NOVA_OFFLINE_NS")
            and ns != os.environ.get("NOVA_HOST_NS")
            and re.fullmatch(r"net:\[\d+\]", ns), "Offline namespace identity mismatch")
    status = Path("/proc/self/status").read_text()
    for name in ("CapEff", "CapPrm", "CapBnd"):
        require(re.search(r"(?m)^" + name + r":\s*0+$", status), "Capabilities not cleared")
    require(re.search(r"(?m)^NoNewPrivs:\s*1$", status), "Privilege escalation not disabled")
    def ip(*args):
        return json.loads(subprocess.check_output(["ip", "-j", *args], text=True, timeout=10))
    validate_topology(ip("link", "show"), ip("-4", "route", "show", "table", "all")
                      + ip("-6", "route", "show", "table", "all"))


def guest_report(shell):
    """Retain guest radio commands; log only predicates, not dumps or identifiers."""
    shell("cmd", "connectivity", "airplane-mode", "enable")
    shell("svc", "wifi", "disable")
    shell("svc", "data", "disable")
    deadline = time.monotonic() + 20
    while True:
        checks = {
            "airplane": shell("settings", "get", "global", "airplane_mode_on") == "1",
            "wifi": shell("settings", "get", "global", "wifi_on") == "0",
            "mobile_data": shell("settings", "get", "global", "mobile_data") == "0",
            "default_network_none": bool(re.search(r"(?m)^\s*Active default network: none\s*$",
                                                   shell("dumpsys", "connectivity"))),
        }
        if all(checks.values()) or time.monotonic() >= deadline:
            break
        time.sleep(1)
    witness()
    print("OFFLINE_HOST_WITNESS " + json.dumps(checks, sort_keys=True), flush=True)


if __name__ == "__main__":
    witness()
