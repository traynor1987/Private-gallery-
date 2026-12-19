"""Build a reviewed, disposable historical-source harness overlay; never change release guards."""
import hashlib
import json
from pathlib import Path
import re
from shard_benchmark import require

CONTROL = Path(__file__).resolve().parent
GUARD = 'bash .diagnostic/scripts/benchmarks/novaos107/diagnostic_guard.sh shard || exit 1'

def one(text, before, after):
    require(text.count(before)==1, "Historical adapter anchor drift")
    return text.replace(before,after,1)

def block(text, start, end, replacement):
    require(text.count(start)==1,"Historical adapter block drift")
    i=text.index(start); j=text.index(end,i)+len(end)
    return text[:i]+replacement+text[j:]

def transform(name,text):
    if name=="run_novaos_security_shard.sh":
        result=block(text,'case "${1:-}" in\n    build|host_checks|discover)', '    *) exit 2 ;;\nesac',
                     'case "${1:-}" in\n    fixture_tools|run_shard|remove_fixtures) '+GUARD+' ;;\n    *) exit 2 ;;\nesac')
        # Failure-only observations from AGP's retained per-case files.
        # Preserve original status, and never emit raw reports or change test inputs.
        return one(result, '        if ((status != 0)); then broad_status=1; fi',
                   '''        if ((status != 0)); then
            broad_status=1
            python3 -B .diagnostic/scripts/benchmarks/novaos107/diagnostic_failure_summary.py "$dest" || echo "Failure observations unavailable"
        fi''')
    if name=="run_novaos_security_connected.sh":
        return block(text,'case "${GITHUB_JOB:-}" in','esac',GUARD)
    if name in ("setup_hidden_vpn_fixture1762.sh","cleanup_hidden_vpn_fixture1762.sh","cleanup_evidence179_routes.sh"):
        return block(text,'if [[ "${GITHUB_REF:-}"','\nfi',GUARD)
    if name=="run_hidden_space_routes.sh":
        return block(text,'full_driver=false','\nfi',GUARD+'\nfull_driver=true')
    if name=="run_evidence179.sh":
        result=block(text,'if [[ "${GITHUB_REF:-}"','\nfi',GUARD)
        # Test provenance is the historical source; actual CI metadata is never overwritten.
        return result.replace('GITHUB_SHA','NOVAOS_BENCHMARK_TESTED_SOURCE')
    if name=="ci_emulator_storage.py":
        require(text.count("'GITHUB_SHA'")==2,"Historical storage source drift")
        return text.replace("'GITHUB_SHA'","'NOVAOS_BENCHMARK_TESTED_SOURCE'")
    if name=="evidence179_processes.py":
        # Only registration may wait for a transient procfs access denial.
        # Discard the whole scan; never accept a partially observed process set.
        return one(text,
                   '        matches=[v for pid in descendants(parent) if matching(v:=inventory(pid),executable,arguments,outputs)]',
                   """        try:
            matches=[v for pid in descendants(parent) if matching(v:=inventory(pid),executable,arguments,outputs)]
        except PermissionError as error:
            previous=None
            if time.monotonic()>=deadline:
                raise RuntimeError('Cannot establish fixture ownership: procfs access denied') from error
            time.sleep(min(.05, max(0, deadline-time.monotonic())))
            continue""")
    if name=="ci_onion_probe.py":
        return block(text,'    if os.environ.get("GITHUB_ACTIONS")','        subprocess.run(["bash", "scripts/verify_novaos_fixture_context.sh", "onion"], check=True)',
                     '    subprocess.run(["bash", ".diagnostic/scripts/benchmarks/novaos107/diagnostic_guard.sh", "shard"], check=True)')
    if name in ("archive_evidence179_routes.py", "drain_evidence179_vpn.py"):
        result=block(text,"    legacy = os.environ.get('GITHUB_ACTIONS')","        subprocess.run(['bash', 'scripts/verify_novaos_fixture_context.sh', 'evidence'], check=True)",
                     '    subprocess.run(["bash", ".diagnostic/scripts/benchmarks/novaos107/diagnostic_guard.sh", "shard"], check=True)')
        return result.replace("GITHUB_SHA","NOVAOS_BENCHMARK_TESTED_SOURCE")
    if name=="novaos_security_shard_runtime.py":
        result=block(text,'def context(mode):','    return os.environ["GITHUB_SHA"], tree, os.environ["GITHUB_RUN_ID"]',
                     'def context(mode):\n    require(mode == "shard", "Diagnostic runtime only admits shard jobs")\n    subprocess.run(["bash", ".diagnostic/scripts/benchmarks/novaos107/diagnostic_guard.sh", "shard"], check=True)\n    return os.environ["NOVAOS_BENCHMARK_TESTED_SOURCE"], "e845310dd643eb05b8a1f10762f30ff1b8bb8e4f", os.environ["GITHUB_RUN_ID"]')
        result=one(result,'require(1 <= shard <= 8, "Invalid shard number")','require(len(plan["shards"]) == 16 and 1 <= shard <= 16, "Invalid diagnostic shard number")')
        result=one(result,'STAGE = Path("security-inputs")','STAGE = Path("benchmark-inputs")')
        result=one(result,'SHARD_EVIDENCE = Path("security-shard-evidence")','SHARD_EVIDENCE = Path("benchmark-shard-evidence")')
        result=block(result,'    write_json(SHARD_EVIDENCE / "receipt.json", {','    })',
          '''    from hashlib import sha256
    write_json(SHARD_EVIDENCE / "receipt.json", {
        "mode": "benchmark-only", "result": "PASS", "shard": shard, "attempt": attempt,
        "arm": 16, "source": plan["source"], "tree": plan["tree"],
        "app_sha256": plan["app_sha256"], "instrumentation_sha256": plan["instrumentation_sha256"],
        "toolchain_sha256": plan["toolchain_sha256"], "plan_sha256": sha256_file(shared / "plan.json"),
        "historical_plan_sha256": plan["historical_plan_sha256"],
        "workflow_sha256": sha256_file(Path(".diagnostic/.github/workflows/novaos107-shard-benchmark.yml")),
        "head_sha": os.environ["GITHUB_SHA"], "run_id": int(os.environ["GITHUB_RUN_ID"]),
        "cases": sorted(actual), "files": artifact_manifest(SHARD_EVIDENCE),
    })''')
        result=one(result,'    args = parser.parse_args()','    args = parser.parse_args()\n    require(args.operation in ("verify-toolchain", "install", "select", "retain-shard"), "Diagnostic runtime cannot prepare certification")')
        return result
    raise ValueError("Unexpected adapter: "+name)

NAMES=("run_novaos_security_shard.sh","run_novaos_security_connected.sh",
       "setup_hidden_vpn_fixture1762.sh","cleanup_hidden_vpn_fixture1762.sh",
       "cleanup_evidence179_routes.sh","run_hidden_space_routes.sh","run_evidence179.sh",
       "ci_emulator_storage.py","evidence179_processes.py","ci_onion_probe.py","archive_evidence179_routes.py","drain_evidence179_vpn.py","novaos_security_shard_runtime.py")

def digest(data):return hashlib.sha256(data).hexdigest()

def build_manifest(root):
    return {f"scripts/{name}": {"original":digest((root/"scripts"/name).read_bytes()),
              "adapted":digest(transform(name,(root/"scripts"/name).read_text()).encode())} for name in NAMES}

def apply(root,manifest):
    require(set(manifest)=={f"scripts/{name}" for name in NAMES},"Overlay scope mismatch")
    require(build_manifest(root)==manifest,"Overlay original or adapted digest mismatch")
    for name in NAMES:
        p=root/"scripts"/name
        p.write_text(transform(name,p.read_text()))

if __name__=="__main__":
    import argparse
    p=argparse.ArgumentParser()
    p.add_argument("root",type=Path);p.add_argument("operation",choices=["manifest","apply"])
    a=p.parse_args()
    if a.operation=="manifest":print(json.dumps(build_manifest(a.root),indent=2,sort_keys=True))
    else:apply(a.root,json.loads((CONTROL/"diagnostic_overlay_manifest.json").read_text()))
