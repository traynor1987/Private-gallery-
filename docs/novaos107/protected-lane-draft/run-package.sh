#!/usr/bin/env bash
# Protected hosted/local package-only sidecar. Never upload or retain an APK.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
export PYTHONDONTWRITEBYTECODE=1
product=aa51b3ae8709ebbb1d8a100d296e1c18a390d39a
candidate=799a1b713c107163f93e6278f05e18a84d20952c
wrapper=b42e50a85bec56138805bf14c25174ff3632bd75
[[ ${NOVAOS_UNSIGNED_PACKAGE_REVIEW_APPROVED:-} == "$product" ]]
root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$root" == "$RUNNER_TEMP" && "$root" != / ]]
repo=$(git rev-parse --show-toplevel)
here="$repo/docs/novaos107/protected-lane-draft"
[[ $# == 4 ]]
pin=$(realpath -e "$1"); expected=$(realpath -e "$2"); producer=$(realpath -e "$3"); receipt=$(realpath -e "$4")
[[ "$receipt" == "$root/"* && -d "$receipt" && ! -L "$4" && -z $(ls -A "$receipt") ]]
for key in PRIVATE_GALLERY_STORE_FILE PRIVATE_GALLERY_STORE_PASSWORD PRIVATE_GALLERY_KEY_ALIAS PRIVATE_GALLERY_KEY_PASSWORD; do
  [[ ! -v "$key" && ! -v "ORG_GRADLE_PROJECT_$key" ]]
done
[[ $(git rev-parse "$product^{tree}") == 9ef0e27af040aaec84fa1bfaa14caed56abd32de ]]
# No retrieval until literal independently reviewed manifest and model producer pins are bound.
PYTHONPATH="$repo/scripts" python3 -B - "$here" "$pin" "$expected" "$producer" <<'PY'
import importlib.util,json,sys
from pathlib import Path
here,pin,expected,producer=map(Path,sys.argv[1:])
spec=importlib.util.spec_from_file_location("r",here/"verify-reviewed-manifest.py")
mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod)
mod.review(pin,expected)
assert json.loads(producer.read_bytes())["status"]=="INDEPENDENTLY_REVIEWED_EXACT_PRODUCER"
PY
tmp=$(mktemp -d "$root/nova107-package-reuse.XXXXXXXX")
work="$tmp/wrapper"
trap 'if [[ -d "$work" ]]; then git -C "$repo" worktree remove --force "$work"; fi; rm -rf -- "$tmp"' EXIT
mkdir -m 700 "$tmp/preflight" "$tmp/producer-evidence"
# Token is scoped to exact artifact retrieval subprocesses, never Gradle.
PYTHONPATH="$repo/scripts" python3 -B "$here/verify-reviewed-manifest.py" "$pin" "$expected" "$tmp/preflight" "$producer" > "$tmp/preflight-auth.json"
PYTHONPATH="$repo/scripts" python3 -B "$repo/scripts/qualification_producer_receipt.py" "$tmp/admitted-inputs" "$tmp/producer-evidence" "$producer"
unset GH_TOKEN GITHUB_TOKEN
# Source tree and candidate are separate siblings. Keep fetched exact objects reachable.
git fetch --no-tags origin refs/heads/review/novaos107-v20-unsigned-candidate
[[ $(git rev-parse FETCH_HEAD) == "$candidate" ]]
git fetch --no-tags origin refs/heads/review/novaos107-v20-unsigned-qualification
[[ $(git rev-parse FETCH_HEAD) == "$wrapper" ]]
[[ $(git rev-parse "$wrapper^{tree}") == f4be8607d933c7c5af6befda4a6795f97f85d9ad ]]
[[ $(git rev-parse "$candidate^{tree}") == 84086cfd0e285a52f6179a338cafd13139b72a0d ]]
git worktree add --detach "$work" "$wrapper"
manifest_sha=$(sha256sum "$expected" | cut -d' ' -f1)
cd "$work"
NOVAOS_MANIFEST_EVIDENCE_APPROVED="$product" NOVAOS_MANIFEST_REVIEW_APPROVED="$manifest_sha" \
  bash docs/novaos107/protected-lane-draft/run-unsigned-qualification.sh package \
  "$tmp/admitted-inputs/assets" "$tmp/admitted-inputs/onnxruntime.aar" \
  "$root/novaos100-compose-seed.gradle" "$expected" "$manifest_sha" > "$tmp/package.stdout"
# Candidate runner emits its receipt as final JSON line after all checks and disposes its APK.
python3 -B - "$tmp" "$receipt" "$pin" <<'PY'
import json,sys
from pathlib import Path
tmp,out,pin=map(Path,sys.argv[1:]); reviewed=json.loads(pin.read_bytes())
data=json.loads((tmp/"package.stdout").read_text().splitlines()[-1])
assert data["status"]=="unsigned-candidate-verified-not-retained"
assert data["product_commit"]==reviewed["product"] and data["derivative_commit"]==reviewed["candidate"]
assert data["identity"]["signed"] is False and data["apk_retained"] is False
assert data["identity"]["expected_manifest_sha256"]==reviewed["expected_decoded_manifest_sha256"]
assert data["checks"]==["compile","lint","classpath-and-assets","merged-manifest","unsigned-zip","no-signer",
 "backup-exclusions","pinned-model-and-runtime","Tor-native","OCR-two-64-bit-ABI","16KiB-alignment"]
for name,source in [("unsigned-package-receipt.json",json.dumps(data,sort_keys=True)+"\n"),
 ("unsigned-preflight-auth.json",(tmp/"preflight-auth.json").read_text()),
 ("unsigned-producer-reuse.json",(tmp/"producer-evidence/producer-reuse.json").read_text())]:
    with (out/name).open("x") as f:f.write(source)
print("Exact unsigned package identity verified; APK disposed; text receipts only")
PY
