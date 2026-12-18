"""Owner-local HTTPS cutover. No paid calls, rebuilds or ledger edits."""
import fcntl
import grp
import http.client
import json
import os
from pathlib import Path
import pwd
import re
import signal
import socket
import ssl
import stat
import subprocess
import sys
import tempfile
import time

HERE = Path(__file__).resolve().parent
HOST = "brain.jamestraynor.co.uk"
DIR = Path("/var/lib/nova-brain-legacy/socket")
SOCK = DIR / "brain.sock"
BACKUP = Path("/var/lib/nova-brain-https-cutover")
NEW = "nova-cloud-teacher-legacy-socket-teacher-1"
OLD = "nova-cloud-teacher-teacher-1"
OLD_UPSTREAM = "proxy_pass http://127.0.0.1:8787;"
NEW_UPSTREAM = f"proxy_pass http://unix:{SOCK}:;"
ROUTES = "health|guardian/(status|analyze)"
DENY_FALLBACK = "location / { return 404; }"
# Exact existing owner site observed on the VPS; do not modify its static files.
STATIC_FALLBACK = """location / {
        root /var/www/brain.jamestraynor.co.uk;
        index index.html;
        try_files $uri $uri/ =404;
    }"""
CYCLE = "nova-brain-owner-test-2026-12-18"

def require(ok, reason):
    if not ok:
        raise RuntimeError(reason)

def run(*args, data=None, timeout=120):
    p = subprocess.run(args, input=data, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout)
    require(p.returncode == 0, f"{args[0]} operation failed (details withheld)")
    return p.stdout

def canonical(s):
    return re.sub(r"\s+", " ", re.sub(r"(?m)^\s*#.*$", "", s)).strip()

def plan_config(source, template):
    require(template.count(DENY_FALLBACK) == 1, "Unexpected reviewed fallback")
    static_template = template.replace(DENY_FALLBACK, STATIC_FALLBACK)
    allowed = {
        canonical(variant)
        for fallback in (template, static_template)
        for variant in (fallback, fallback.replace(ROUTES + "|assistant/ask", ROUTES))
    }
    require(canonical(source) in allowed, "Live NGINX site differs from reviewed template; no changes")
    require(source.count(OLD_UPSTREAM) == 1, "Unexpected upstream spelling or count")
    result = source.replace(OLD_UPSTREAM, NEW_UPSTREAM + "\n        proxy_next_upstream off;\n        proxy_cache off;")
    if f"{ROUTES}|assistant/ask" not in result:
        require(result.count(ROUTES) == 1, "Unexpected route allowlist")
        result = result.replace(ROUTES, ROUTES + "|assistant/ask")
    return result

def locate_site():
    dump = run("nginx", "-T").decode()
    sections = re.split(r"(?m)^# configuration file ([^\n]+):\n", dump)
    files = dict(zip(sections[1::2], sections[2::2]))
    matches = [(Path(p), s) for p,s in files.items() if re.search(r"\bserver_name\s+" + re.escape(HOST) + r"\s*;", s)]
    require(len(matches) == 1, "Expected one dedicated active NGINX site")
    active, source = matches[0]
    target = active.resolve(strict=True)
    require((active.parent == Path("/etc/nginx/sites-enabled") and target.parent == Path("/etc/nginx/sites-available"))
            or (active.parent == Path("/etc/nginx/conf.d") and target == active),
            "Unexpected NGINX site path")
    require(all(not re.search(r":8787\b", canonical(s)) for p,s in files.items() if p != str(active)),
            "Another NGINX file references port 8787")
    require(canonical(target.read_text()) == canonical(source), "Active config changed")
    return target

def docker_info(name):
    return json.loads(run("docker", "inspect", name))[0]

def ledger():
    raw = run("docker", "exec", "-i", NEW, "python", "-", "after", data=(HERE/"luna_one_shot.py").read_bytes())
    require(json.loads(raw) == dict(analysis_enabled=False, approval_remaining=0,
        reserved_micro_usd=102029, monthly_exposure_micro_usd=102029), "Unexpected ledger or approval state")

def preflight():
    n, o = docker_info(NEW), docker_info(OLD)
    h = n["HostConfig"]
    require(n["Config"]["Image"] == "nova-cloud-teacher:72f6364be94366db7da32348effb10b6241872de"
            and n["State"]["Running"] and n["State"]["Health"]["Status"] == "healthy"
            and not h["PortBindings"] and not h["Privileged"] and h["ReadonlyRootfs"]
            and h["NetworkMode"] == "nova-cloud-teacher-legacy-socket_default"
            and "ALL" in h["CapDrop"] and "no-new-privileges:true" in h["SecurityOpt"]
            and n["Config"]["User"] == "10001:10001", "Socket container isolation mismatch")
    require(o["Config"]["Image"] == "nova-cloud-teacher:22303c0d0afd9823efea71b9f33090c960d460a9"
            and o["State"]["Running"] and o["HostConfig"]["PortBindings"] == {"8787/tcp":[{"HostIp":"127.0.0.1","HostPort":"8787"}]},
            "Original service not in expected state")
    run("docker", "exec", OLD, "python", "-c", 'import os; assert not os.environ.get("NOVA_CLOUD_CREDIT_CYCLE")')
    mounts = {m["Destination"]:m for m in n["Mounts"]}
    require(mounts["/state"]["Name"] == "nova-cloud-teacher_state"
            and mounts["/run/nova-socket"]["Source"] == str(DIR)
            and not mounts["/run/secrets"]["RW"]
            and mounts["/run/secrets"]["Source"] == "/etc/nova-cloud-teacher/secrets", "Mount mismatch")
    users = set(run("docker", "ps", "--filter", "volume=nova-cloud-teacher_state", "--format", "{{.Names}}").decode().split())
    require(users == {NEW, OLD}, "Unexpected shared ledger user")
    ledger()

def worker():
    pairs = set()
    for line in run("ps", "-eo", "euid,egid,args").decode().splitlines():
        fields = line.split(None, 2)
        if len(fields) == 3 and fields[2] == "nginx: worker process":
            pairs.add(tuple(map(int, fields[:2])))
    require(len(pairs) == 1, "Cannot identify unique NGINX worker identity")
    uid,gid = pairs.pop()
    require(uid != 0 and gid != 0, "Refusing privileged NGINX worker")
    return pwd.getpwuid(uid).pw_name, grp.getgrgid(gid).gr_name, gid

def socket_permissions(group, mode):
    for p in (DIR, SOCK):
        require(not p.is_symlink() and p.stat().st_uid == 10001, "Unexpected socket ownership")
    require(stat.S_ISDIR(DIR.stat().st_mode) and stat.S_ISSOCK(SOCK.stat().st_mode), "Unexpected socket type")
    os.chown(DIR, -1, group)
    os.chmod(DIR, mode)
    os.chown(SOCK, -1, group)
    os.chmod(SOCK, 0o660)

def atomic_site(path, data, original):
    fd, tmp = tempfile.mkstemp(prefix=".nova-cutover-", dir=path.parent)
    try:
        with os.fdopen(fd, "wb") as f:
            f.write(data)
            f.flush()
            os.fsync(f.fileno())
            os.fchown(f.fileno(), original.st_uid, original.st_gid)
            os.fchmod(f.fileno(), stat.S_IMODE(original.st_mode))
        os.replace(tmp, path)
    finally:
        if os.path.exists(tmp):
            os.unlink(tmp)

def reload():
    run("nginx", "-t")
    run("systemctl", "reload", "nginx")
    time.sleep(2)

def status_ok(d):
    b, p = d["budget"], d["cloud_teacher"]
    return (d["status"] == "authenticated" and d["model"] == "gpt-6-luna"
        and d["assistant_available"] is True and d["analysis_enabled"] is False
        and p["manual_only"] is True and p["automatic_uploads"] is False and p["automatic_analysis_enabled"] is False
        and b["cycle"] == CYCLE and b["expires_at"] == 1797897600
        and b["approved_request_limit"] == 2 and b["approved_requests_remaining"] == 0
        and b["request_reservation_micro_usd"] == 211000
        and b["reserved_upper_bound_micro_usd"] == b["monthly_exposure_micro_usd"] == 102029
        and all(b[k] == 5000000 for k in ("funded_allowance_micro_usd", "configured_spending_limit_micro_usd",
                "configured_ceiling_micro_usd", "monthly_spending_limit_micro_usd")))

def https_get(path, token=None, local=True, deny_consent=False):
    con = http.client.HTTPSConnection(HOST, timeout=12, context=ssl.create_default_context())
    if local:
        con._create_connection = lambda address, timeout, source_address: socket.create_connection(("127.0.0.1",443), timeout, source_address)
    headers = {"Cache-Control":"no-store", "Connection":"close"}
    if token:
        headers["Authorization"] = "Bearer " + token
    try:
        if deny_consent:
            headers["Content-Type"] = "application/json"
            con.request("POST", path, '{"message":"Fictional verification only","consent":false}', headers)
        else:
            con.request("GET", path, headers=headers)
        r = con.getresponse()
        payload = r.read(65537)
        require(len(payload) <= 65536, "Oversized HTTPS response")
        return r.status, json.loads(payload)
    finally:
        con.close()

def verify():
    token = Path("/etc/nova-cloud-teacher/secrets/owner-token").read_text().strip()
    require(bool(re.fullmatch(r"[0-9a-f]{64}", token)), "Unexpected credential format")
    require(https_get("/health") == (200, {"status":"ok"}), "Local TLS health failed")
    require(https_get("/assistant/ask")[0] == 401, "Authentication not enforced")
    code, d = https_get("/assistant/ask", token)
    require(code == 200 and status_ok(d), "Local TLS status mismatch")
    code, d = https_get("/assistant/ask", token, deny_consent=True)
    require(code == 400 and d.get("error") == "invalid_approved_excerpt_or_request_identity", "Consent denial failed")
    # DNS/TLS path without bypassing certificate checks. No redirects or retries.
    require(https_get("/assistant/ask", local=False)[0] == 401, "DNS HTTPS authentication failed")
    code, d = https_get("/assistant/ask", token, local=False)
    require(code == 200 and status_ok(d), "DNS HTTPS status mismatch")
    ledger()

def restore(site, original, old_stat, restart_old=False):
    if restart_old and not docker_info(OLD)["State"]["Running"]:
        run("docker", "start", OLD)
    # Confirm the old health endpoint before rewiring the public site. GET only.
    for attempt in range(10):
        try:
            if json.loads(run("curl","--silent","--show-error","--fail","--max-time","3","http://127.0.0.1:8787/health")) == {"status":"ok"}:
                break
        except (RuntimeError, ValueError):
            pass
        time.sleep(1)
    else:
        raise RuntimeError("Original service health not restored")
    atomic_site(site, original, old_stat)
    reload()
    socket_permissions(0, 0o2700)

def apply():
    require(not BACKUP.exists(), "Existing cutover backup; inspect before repeating")
    preflight()
    site = locate_site()
    original = site.read_bytes()
    replacement = plan_config(original.decode(), (HERE/"nginx-brain.conf").read_text()).encode()
    st = site.stat()
    require(st.st_uid == 0 and not st.st_mode & 0o022, "Unexpected NGINX file permissions")
    require(not DIR.is_symlink() and not SOCK.is_symlink()
            and (DIR.stat().st_uid, DIR.stat().st_gid, stat.S_IMODE(DIR.stat().st_mode)) == (10001,0,0o2700)
            and (SOCK.stat().st_uid, SOCK.stat().st_gid, stat.S_IMODE(SOCK.stat().st_mode)) == (10001,0,0o660),
            "Socket not in original private state")
    user, group, gid = worker()
    BACKUP.mkdir(mode=0o700)
    (BACKUP/"original.conf").write_bytes(original)
    (BACKUP/"replacement.conf").write_bytes(replacement)
    (BACKUP/"metadata.json").write_text(json.dumps({"site":str(site), "uid":st.st_uid, "gid":st.st_gid,
        "mode":stat.S_IMODE(st.st_mode)}))
    site_written = False
    try:
        socket_permissions(gid, 0o2750)
        require(json.loads(run("runuser","-u",user,"-g",group,"--","curl","--silent","--show-error",
                "--fail","--max-time","5","--unix-socket",str(SOCK),"http://localhost/health")) == {"status":"ok"},
                "NGINX identity cannot access socket")
        require(site.read_bytes() == original, "Site changed concurrently")
        atomic_site(site, replacement, st)
        site_written = True
        reload()
        verify()
        run("docker", "stop", OLD)
        require(not docker_info(OLD)["State"]["Running"], "Old TCP service still running")
        ledger()
    except BaseException:
        try:
            if site_written:
                require(site.read_bytes() == replacement, "Site changed concurrently; refusing overwrite")
                restore(site, original, st, restart_old=True)
            else:
                socket_permissions(0, 0o2700)
        except BaseException:
            raise RuntimeError("Automatic rollback incomplete; leave socket service running; inspect root-only backup") from None
        raise RuntimeError("Cutover failed; original site restored, paid analysis remains disabled") from None
    print("HTTPS PASS: TLS, auth, consent, GPT-6 Luna, ledger 102029, zero approvals; old TCP container stopped.")

def rollback():
    require(BACKUP.is_dir() and not BACKUP.is_symlink() and BACKUP.stat().st_uid == 0
            and stat.S_IMODE(BACKUP.stat().st_mode) == 0o700, "Invalid backup")
    m = json.loads((BACKUP/"metadata.json").read_text())
    site = Path(m["site"])
    original = (BACKUP/"original.conf").read_bytes()
    require(site.read_bytes() == (BACKUP/"replacement.conf").read_bytes(), "Site has changed; refusing overwrite")
    require(docker_info(OLD)["Config"]["Image"] == "nova-cloud-teacher:22303c0d0afd9823efea71b9f33090c960d460a9", "Old image changed")
    ledger()
    restore(site, original, site.stat(), restart_old=True)
    print("Original HTTPS configuration restored; prior TCP exposure restored; ledger untouched.")

def main():
    require(os.geteuid() == 0 and sys.argv[1:] in (["apply"], ["rollback"]), "Usage: sudo python3 legacy_https_cutover.py apply|rollback")
    os.umask(0o077)
    run("bash", "-c", '. "$1"; host_preflight legacy', "bash", str(HERE/"host-policy.sh"))
    with open("/run/lock/nova-brain-legacy-test.lock","a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        signal.signal(signal.SIGTERM, lambda *_: (_ for _ in ()).throw(KeyboardInterrupt()))
        (apply if sys.argv[1] == "apply" else rollback)()

if __name__ == "__main__":
    try:
        main()
    except RuntimeError as e:
        sys.exit(str(e))
    except BaseException:
        sys.exit("Cutover stopped; details withheld. Inspect backup/state before repeating.")
