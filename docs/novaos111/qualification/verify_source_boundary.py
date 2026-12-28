#!/usr/bin/env python3
"""Verify the inactive review draft's exact Git source boundary, NOT certification."""
import argparse
import json
import pathlib
import subprocess
import sys


def git(repo, *arguments):
    return subprocess.check_output(["git", "-C", str(repo), *arguments])


def fail(condition, message):
    if not condition:
        raise ValueError(message)


def entries(repo, ref):
    result = {}
    for record in git(repo, "ls-tree", "-rz", ref).split(b"\0"):
        if not record:
            continue
        header, name = record.split(b"\t", 1)
        mode, kind, sha = header.decode("ascii").split()
        path = name.decode("utf-8", errors="strict")
        fail(path not in result, f"duplicate tree path: {path}")
        result[path] = {"mode": mode, "type": kind, "sha": sha}
    return result


def source_boundary(repo, record):
    fail(record["status"] == "INACTIVE_PENDING_EXACT_FOCUSED_ANDROID_AND_UNSIGNED_PACKAGE",
         "this draft must remain inactive")
    baseline = record["baseline"]
    product = record["product"]
    for item in (baseline, product):
        commit = item["commit"]
        fail(git(repo, "rev-parse", commit + "^{commit}").decode().strip() == commit,
             f"wrong commit: {commit}")
        fail(git(repo, "rev-parse", commit + "^{tree}").decode().strip() == item["tree"],
             f"wrong tree: {commit}")
    fail(git(repo, "rev-parse", baseline["certifiedProduct"] + "^{tree}").decode().strip()
         == baseline["tree"], "baseline tree differs from the certified Build 110 product")
    # Baseline main is a merge of the certified product and may not be an ancestor
    # of the unreleased candidate; require the certified product's actual ancestry.
    subprocess.run(["git", "-C", str(repo), "merge-base", "--is-ancestor",
                    baseline["certifiedProduct"], product["commit"]], check=True)
    before, after = entries(repo, baseline["commit"]), entries(repo, product["commit"])
    actual = {path: {"baseline": before.get(path), "product": after.get(path)}
              for path in before.keys() | after.keys() if before.get(path) != after.get(path)}
    fail(actual == record["changedEntries"], "record does not match the entire exact source delta")
    fail(all(change["product"] is not None for change in actual.values()),
         "unexpected deletion in product candidate")
    # These two prior protected entries changed. Check both original and replacement bytes.
    fail({p:actual[p] for p in ['.github/workflows/fast-development.yml', 'app/src/main/AndroidManifest.xml']} == {'.github/workflows/fast-development.yml': {'baseline': {'mode': '100644', 'type': 'blob', 'sha': '47621e4188ed7bcafac7018711de7a7c72d14a9a'}, 'product': {'mode': '100644', 'type': 'blob', 'sha': 'ea38a9ac5304f5816d0d4afb81564edbc08e95d6'}}, 'app/src/main/AndroidManifest.xml': {'baseline': {'mode': '100644', 'type': 'blob', 'sha': '9915a31535c4106d171ed7645fa3a0358f249c4e'}, 'product': {'mode': '100644', 'type': 'blob', 'sha': '2be5205fe72983f899ad0324428179bc7c98e58b'}}}, "Changed protected paths differ")
    for path, entry in record["unchangedProtectedEntries"].items():
        fail(before.get(path) == entry == after.get(path), f"protected entry differs: {path}")
    print(f"Verified exact source boundary: {len(actual)} changed entries; "
          f"{len(record['unchangedProtectedEntries'])} protected entries unchanged.")
    print("INACTIVE: not evidence of device tests, release package, model admission, "
          "runtime inventory or authority to dispatch.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=pathlib.Path, default=pathlib.Path.cwd())
    parser.add_argument("--record", type=pathlib.Path,
                        default=pathlib.Path(__file__).with_name("source-boundary.json"))
    args = parser.parse_args()
    try:
        source_boundary(args.repo, json.loads(args.record.read_text(encoding="utf-8")))
    except (ValueError, KeyError, OSError, subprocess.CalledProcessError) as error:
        print(f"INACTIVE BOUNDARY CHECK FAILED: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
