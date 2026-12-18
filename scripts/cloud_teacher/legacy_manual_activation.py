"""Prepare or activate the exact single-owner manual allowance. No paid probes."""
import fcntl
import json
import os
from pathlib import Path
import signal
import stat
import sys
import time

import legacy_https_cutover as cut

IMAGE_TAG = "72f6364be94366db7da32348effb10b6241872de"
APPROVAL = "approve-20-manual-requests-within-existing-5-usd-until-2026-12-22"
LOCK = "/run/lock/nova-brain-legacy-test.lock"
FILES = ("compose.legacy-socket.yaml", "compose.legacy-luna-disabled.yaml",
         "compose.legacy-luna-approved.yaml")
LIMIT = 22
EXPOSURE = 102029
EXPIRY = 1797897600
BOUND = 211000
CAP = 5000000
EXPECTED = {
    "NOVA_CLOUD_TEACHER_MODEL":"gpt-6-luna",
    "NOVA_CLOUD_REASONING_EFFORT":"none",
    "NOVA_CLOUD_MAX_OUTPUT_TOKENS":"1000",
    "NOVA_CLOUD_CREDIT_CYCLE":cut.CYCLE,
    "NOVA_CLOUD_CREDIT_EXPIRY":str(EXPIRY),
    "NOVA_CLOUD_MAX_REQUEST_MICRO_USD":str(BOUND),
    "NOVA_CLOUD_AUTOMATIC_APPROVED":"false",
    "NOVA_CLOUD_BUDGET_DB":"/state/budget.db",
    "NOVA_CLOUD_UNIX_SOCKET":"/run/nova-socket/brain.sock",
    "NOVA_CLOUD_BIND":"127.0.0.1",
    "NOVA_CLOUD_TEACHER_TOKEN_FILE":"/run/secrets/owner-token",
    "OPENAI_API_KEY_FILE":"/run/secrets/openai-key",
}
EXPECTED.update({key:str(CAP) for key in (
    "NOVA_CLOUD_CONFIRMED_CREDIT_MICRO_USD","NOVA_CLOUD_LIMIT_MICRO_USD",
    "NOVA_CLOUD_ANALYSIS_ALLOWANCE_MICRO_USD","NOVA_CLOUD_MONTHLY_LIMIT_MICRO_USD")})

def plan():
    return {"existing_exposure_micro_usd":EXPOSURE, "ceiling_micro_usd":CAP,
            "remaining_micro_usd":CAP-EXPOSURE,"additional_manual_requests":LIMIT-2,
            "cumulative_approval":LIMIT,"reservation_micro_usd":BOUND,
            "maximum_exposure_if_all_new_requests_uncertain_micro_usd":EXPOSURE+(LIMIT-2)*BOUND,
            "expiry_utc":"2026-12-22T00:00:00Z","automatic_analysis":False,
            "paid_probe":False}

def compose(paid, manual=True):
    command = ["env", "NOVA_IMAGE_TAG="+IMAGE_TAG, "NOVA_LEGACY_PAID_TEST=false",
               "NOVA_LEGACY_MANUAL_APPROVED="+str(paid).lower(), "docker", "compose"]
    for file in FILES + (("compose.legacy-manual.yaml",) if manual else ()):
        command.extend(("-f", str(cut.HERE/file)))
    return command

def resolved(paid, manual=True):
    return json.loads(cut.run(*compose(paid, manual), "config", "--format", "json"))

def expected_config(base, target, paid):
    # Only two values may change relative to the original paid-disabled Compose.
    import copy
    wanted = copy.deepcopy(base)
    env = wanted["services"]["teacher"]["environment"]
    cut.require(all(env.get(k)==v for k,v in EXPECTED.items())
                and env.get("NOVA_CLOUD_ANALYSIS_APPROVED")=="false"
                and env.get("NOVA_CLOUD_APPROVED_REQUEST_LIMIT")=="2",
                "Original Compose funding or credential references differ")
    env["NOVA_CLOUD_ANALYSIS_APPROVED"] = str(paid).lower()
    env["NOVA_CLOUD_APPROVED_REQUEST_LIMIT"] = str(LIMIT)
    cut.require(wanted == target, "Unexpected Compose change")

def runtime(paid, limit):
    n = cut.docker_info(cut.NEW)
    h = n["HostConfig"]
    cfg = n["Config"]
    expected_id = cut.run("docker","image","inspect","--format","{{.Id}}",
                          "nova-cloud-teacher:"+IMAGE_TAG).decode().strip()
    cut.require(cfg["Image"] == "nova-cloud-teacher:"+IMAGE_TAG and n["Image"]==expected_id
                and n["State"]["Running"] and n["State"]["Health"]["Status"]=="healthy"
                and not h["PortBindings"] and h["NetworkMode"]=="nova-cloud-teacher-legacy-socket_default"
                and not h["Privileged"] and h["ReadonlyRootfs"] and "ALL" in h["CapDrop"]
                and "no-new-privileges:true" in h["SecurityOpt"] and cfg["User"]=="10001:10001"
                and h["LogConfig"]["Type"]=="none", "Runtime isolation or image mismatch")
    cut.require(not cut.docker_info(cut.OLD)["State"]["Running"], "Original TCP service running")
    mounts = {m["Destination"]:m for m in n["Mounts"]}
    cut.require(set(mounts)=={"/state","/run/secrets","/run/nova-socket"}
                and mounts["/state"]["Name"]=="nova-cloud-teacher_state"
                and mounts["/run/secrets"]["Source"]=="/etc/nova-cloud-teacher/secrets"
                and not mounts["/run/secrets"]["RW"]
                and mounts["/run/nova-socket"]["Source"]==str(cut.DIR),
                "Unexpected mounts")
    users = cut.run("docker","ps","--filter","volume=nova-cloud-teacher_state","--format","{{.Names}}").decode().split()
    cut.require(users==[cut.NEW], "Unexpected shared ledger user")
    env = dict(item.split("=",1) for item in cfg["Env"])
    cut.require(all(env.get(k)==v for k,v in EXPECTED.items())
                and env.get("NOVA_CLOUD_ANALYSIS_APPROVED")==str(paid).lower()
                and env.get("NOVA_CLOUD_APPROVED_REQUEST_LIMIT")==str(limit), "Runtime policy mismatch")
    _,_,gid = cut.worker()
    for p, mode, kind in ((cut.DIR,0o2750,stat.S_ISDIR),(cut.SOCK,0o660,stat.S_ISSOCK)):
        s = p.lstat()
        cut.require(kind(s.st_mode) and s.st_uid==10001 and s.st_gid==gid
                    and stat.S_IMODE(s.st_mode)==mode,"Socket permissions changed")
    return env

def verify_site():
    b = cut.BACKUP
    s = b.lstat()
    cut.require(stat.S_ISDIR(s.st_mode) and s.st_uid==0 and stat.S_IMODE(s.st_mode)==0o700,
                "Invalid cutover backup")
    site = cut.locate_site()
    meta = json.loads((b/"metadata.json").read_text())
    original = (b/"original.conf").read_text()
    replacement = (b/"replacement.conf").read_bytes()
    expected = cut.plan_config(original, (cut.HERE/"nginx-brain.conf").read_text()).encode()
    cut.require(str(site)==meta["site"] and site.read_bytes()==replacement==expected,
                "HTTPS cutover configuration changed")

def status_valid(d, paid, limit):
    b, p = d["budget"], d["cloud_teacher"]
    return (d["status"]=="authenticated" and d["model"]=="gpt-6-luna"
        and d["assistant_available"] is True and d["analysis_enabled"] is paid
        and p["manual_only"] is True and p["automatic_uploads"] is False
        and p["automatic_analysis_enabled"] is False and b["cycle"]==cut.CYCLE
        and b["expires_at"]==EXPIRY and b["approved_request_limit"]==limit
        and b["request_reservation_micro_usd"]==BOUND
        and all(b[k]==CAP for k in ("funded_allowance_micro_usd","configured_spending_limit_micro_usd",
                                   "configured_ceiling_micro_usd","monthly_spending_limit_micro_usd"))
        and EXPOSURE<=b["reserved_upper_bound_micro_usd"]<=CAP
        and b["monthly_exposure_micro_usd"]>=EXPOSURE
        and 0<=b["approved_requests_remaining"]<=limit-2
        and (not paid or (b["expired"] is False and b["paid_requests_halted"] is False)))

def verify_original_reservations():
    code = """import sqlite3
with sqlite3.connect('file:/state/budget.db?mode=ro',uri=True) as db:
    rows=db.execute("SELECT id,state,bound,actual FROM request_reservations WHERE cycle=?",("nova-brain-owner-test-2026-12-18",)).fetchall()
    assert ("604978e5-319d-4637-9d2e-0d36cc5c9218","uncertain",102000,None) in rows
    assert ("24c9cd3a-c4b0-4d95-91f6-43811efc8afb","settled",211000,29) in rows
"""
    cut.run("docker","exec",cut.NEW,"python","-c",code)

def verify_https(paid, limit):
    token = Path("/etc/nova-cloud-teacher/secrets/owner-token").read_text().strip()
    cut.require(len(token)==64 and all(c in "0123456789abcdef" for c in token), "Unexpected token format")
    cut.require(cut.https_get("/assistant/ask",local=False)[0]==401,"Unauthenticated access not rejected")
    for path in ("/assistant/ask","/guardian/status"):
        code, d = cut.https_get(path,token,local=False)
        cut.require(code==200 and status_valid(d,paid,limit),"HTTPS policy verification failed")
    code, result = cut.https_get("/assistant/ask",token,local=False,deny_consent=True)
    cut.require(code==400 and result.get("error")=="invalid_approved_excerpt_or_request_identity","Consent not rejected")
    verify_original_reservations()
    return d["budget"]

def recreate(paid,manual=True):
    cut.run(*compose(paid,manual),"up","-d","--no-build","--pull","never","--no-deps",
            "--wait","--wait-timeout","90","teacher",timeout=120)

def disabled(manual=True):
    # Emergency rollback never restores a previous ledger, cycle, or TCP service.
    if cut.docker_info(cut.NEW)["State"]["Running"]:
        cut.run("docker","stop",cut.NEW)
    try:
        if manual:
            expected_config(resolved(False,False),resolved(False),False)
        recreate(False,manual)
        runtime(False,LIMIT if manual else 2)
        verify_https(False,LIMIT if manual else 2)
    except BaseException:
        cut.run("docker","stop",cut.NEW)
        raise RuntimeError("Disabled recreation failed; socket service stopped; ledger retained") from None

def check_funded_window():
    token = Path("/etc/nova-cloud-teacher/secrets/owner-token").read_text().strip()
    cut.require(len(token)==64 and all(c in "0123456789abcdef" for c in token), "Unexpected token format")
    code, d = cut.https_get("/assistant/ask",token)
    cut.require(code==200 and status_valid(d,False,2), "Current disabled status mismatch")
    b=d["budget"]
    cut.require(b["expired"] is False and b["paid_requests_halted"] is False
                and b["approved_requests_remaining"]==0
                and b["remaining_micro_usd"]==CAP-EXPOSURE
                and b["monthly_remaining_micro_usd"]==CAP-EXPOSURE,
                "Existing funded window has changed")
    verify_original_reservations()

def activate():
    cut.require(time.time()<EXPIRY,"Existing funding window expired; owner review required")
    verify_site()
    env = runtime(False,2)
    cut.ledger()
    check_funded_window()
    base, enabled, off = resolved(False,False), resolved(True), resolved(False)
    expected_config(base,enabled,True)
    expected_config(base,off,False)
    cut.require(all(env.get(k)==str(v) for k,v in base["services"]["teacher"]["environment"].items()),
                "Running environment differs from resolved configuration")
    # No paid operation is requested by this utility itself.
    try:
        recreate(True)
        runtime(True,LIMIT)
        verify_https(True,LIMIT)
    except BaseException:
        disabled()
        raise RuntimeError("Activation failed; restored paid-disabled service; ledger retained") from None
    print("Manual activation verified. No paid probe sent; automatic analysis disabled.")

def main():
    args=sys.argv[1:]
    if args==["plan"]:
        print(json.dumps(plan(),indent=2))
        return
    cut.require(os.geteuid()==0 and args in (["activate",APPROVAL],["disable"]),
                "Usage: plan | activate with exact owner approval | disable")
    os.umask(0o077)
    cut.run("bash","-c",'. "$1"; host_preflight legacy',"bash",str(cut.HERE/"host-policy.sh"))
    with open(LOCK,"a") as lock:
        fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
        signal.signal(signal.SIGTERM,lambda *_: (_ for _ in ()).throw(KeyboardInterrupt()))
        if args[0]=="activate":
            activate()
        else:
            n = cut.docker_info(cut.NEW)
            env = dict(item.split("=",1) for item in n["Config"]["Env"])
            limit = env.get("NOVA_CLOUD_APPROVED_REQUEST_LIMIT")
            if limit not in ("2",str(LIMIT)):
                if n["State"]["Running"]:
                    cut.run("docker","stop",cut.NEW)
                raise RuntimeError("Unknown approval count; stopped service instead of changing the ledger policy")
            disabled(manual=limit==str(LIMIT))
            print("Paid analysis disabled; existing HTTPS and ledger retained.")

if __name__=="__main__":
    try:
        main()
    except RuntimeError as exc:
        sys.exit(str(exc))
    except BaseException:
        sys.exit("Operation stopped; inspect service state; no automatic paid retry.")
