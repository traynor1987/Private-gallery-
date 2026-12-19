#!/usr/bin/env bash
set -euo pipefail
umask 077

root="${RUNNER_TEMP:?}/novaos106-intake"
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
mode=${1:?Expected hosted build or runtime mode}
[[ $# == 1 && ( "$mode" == build || "$mode" == runtime ) ]]
[[ -d "$root" && ! -L "$root" && -s "$root/intake.json" && ! -L "$root/intake.json" ]]

PYTHONPATH=scripts python3 -B - "$root" "$mode" <<'PY'
import os
from pathlib import Path
import subprocess
import sys

from novaos_build100_intake import commit_tree, git, require
from novaos_build101_receipts import parse
from novaos_build106_production_inputs import preparation_context
from novaos_build106_production_runtime import hosted_context
from prepare_novaos_build106_rehearsal_fixture import BASELINE, BASELINE_TREE

root, mode = Path(sys.argv[1]), sys.argv[2]
authority = parse((root / "intake.json").read_bytes())
(preparation_context if mode == "build" else hosted_context)(os.environ, authority)
source = authority["build_source"]
require(commit_tree(Path.cwd(), source) == authority["tree"]
        and commit_tree(Path.cwd(), BASELINE) == BASELINE_TREE, "Reviewed product or baseline tree differs")
git(Path.cwd(), "merge-base", "--is-ancestor", BASELINE, source)
subprocess.run(["git", "worktree", "add", "--detach", str(root / "source"), source], check=True, timeout=90)
if mode == "build":
    subprocess.run(["git", "worktree", "add", "--detach", str(root / "baseline-source"), BASELINE],
                   check=True, timeout=90)
PY

mkdir -- "$root/baseline"
base_url=https://github.com/traynor1987/Private-gallery-/releases/download/v2.4.0
for name in private-gallery-release.apk private-gallery-release.apk.sha256 private-gallery-release.metadata.json; do
    curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
        --max-time 240 --output "$root/baseline/$name" "$base_url/$name"
done

python3 -B scripts/verify_android17_sdk.py "$ANDROID_HOME" "$root/sdk.json"
PYTHONPATH=scripts python3 -B - "$root/baseline" "$tools" <<'PY'
from pathlib import Path
import sys

from novaos_build106_release_assets import BASELINE_SHA256, verify_assets

verify_assets(Path(sys.argv[1]), Path(sys.argv[2]), BASELINE_SHA256, baseline=True)
PY
python3 -B scripts/verify_backup_exclusions.py --project "$root/source"
