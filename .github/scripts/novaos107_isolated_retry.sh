#!/usr/bin/env bash
set -euo pipefail
umask 077
unset GH_TOKEN GITHUB_TOKEN PYTHONOPTIMIZE
wrapper="$(git rev-parse --show-toplevel)"
root="$(realpath -e "$RUNNER_TEMP")"
[[ "$root" == "$RUNNER_TEMP" && "$root" != / ]]
source="$root/nova107-isolated-source"
evidence="$root/nova107-isolated-evidence"
inputs="$root/nova107-isolated-inputs"
cert="$wrapper/.github/scripts/novaos107-owner-envelope.pem"
[[ "$(openssl x509 -in "$cert" -noout -fingerprint -sha256)" == 'sha256 Fingerprint=DC:88:9C:94:21:5E:D5:AA:87:4B:BC:D4:FA:A4:BB:DF:9C:04:32:05:C3:FD:9C:76:7F:8F:8F:36:A5:9A:7C:E2' ]]
export GITHUB_SHA=d1833589e5601be50ca503d6ca79424d26bfd96c
cd "$source"
[[ "$(git rev-parse HEAD)" == "$GITHUB_SHA" && "$(git rev-parse 'HEAD^{tree}')" == 79eff505cc205ab8d2f2ea688327dd6e2a60c364 ]]
PYTHONPATH=scripts python3 -B -c 'from run_novaos107_test_edition import CASES; print(*CASES, sep="\n")' > "$evidence/cases.txt"
work=$(mktemp -d "$root/nova107-private-journey.XXXXXXXX")
encrypt_diagnostic() {
  local status=$?
  if ((status != 0)); then
    # Only synthetic instrumentation evidence, never APKs or keys.
    if [[ -d "$work/journey" ]]; then
      tar -C "$work" -cf "$root/nova107-diagnostic.tar" journey
      openssl cms -encrypt -binary -aes-256-gcm -in "$root/nova107-diagnostic.tar" -outform DER -out "$evidence/diagnostic.cms" -recip "$cert" -keyopt rsa_padding_mode:oaep -keyopt rsa_oaep_md:sha256
      rm -f "$root/nova107-diagnostic.tar"
      python3 -B - "$work/journey" <<'PY'
import re,sys
from pathlib import Path
for p in sorted(Path(sys.argv[1]).glob("case-*.txt")):
    data=p.read_text(errors="replace")
    codes=re.findall(r"(?m)^INSTRUMENTATION(?:_STATUS)?_CODE: (-?\d+)\s*$",data)
    print(p.name,"status codes:",codes,"no tests:",bool(re.search(r'no tests|OK \(0 tests?\)',data,re.I)),"class not found:",bool(re.search(r'ClassNotFoundException|Could not find class',data)),"failure:",bool(re.search(r'FAILURES!!!|INSTRUMENTATION_FAILED',data)))
PY
    fi
  fi
}
trap encrypt_diagnostic EXIT
build() {
  bash scripts/build_novaos107_test_edition.sh "$inputs/assets" "$inputs/onnxruntime.aar" "$work/installer"
}
inventory() {
  python3 -B "$wrapper/.github/scripts/novaos107_test_dex_inventory.py" "$work/installer/instrumentation.apk" "$ANDROID_HOME/build-tools/36.0.0/dexdump" "$evidence/cases.txt"
}
build
set +e
inventory > "$evidence/baseline-dex.txt"
status=$?
set -e
cat "$evidence/baseline-dex.txt"
if [[ "$status" == 42 ]]; then
  # Evidence-triggered correction only: source set registration inside Test Edition journey conditional.
  cd "$wrapper"
  git worktree remove --force "$source"
  git worktree add --detach "$source" 2d7cb4310b1d6e04b72717d5e7d712aeeb4a4390
  cd "$source"
  [[ "$(git rev-parse 'HEAD^{tree}')" == 6c7e05dd179205d52664187a73747ac8c31474ed && "$(git show -s --format=%P HEAD)" == d1833589e5601be50ca503d6ca79424d26bfd96c ]]
  [[ "$(git diff --name-only d1833589e5601be50ca503d6ca79424d26bfd96c HEAD)" == app/build.gradle.kts ]]
  rm -rf -- "$work/installer"
  export GITHUB_SHA=2d7cb4310b1d6e04b72717d5e7d712aeeb4a4390
  build
  inventory | tee "$evidence/corrected-dex.txt"
elif [[ "$status" != 0 ]]; then
  exit "$status"
fi
adb shell pm list instrumentation > "$evidence/instrumentation-before.txt"
python3 -B scripts/run_novaos107_test_edition.py "$work/installer/NovaOS-2.6.0-Build107-Test-Edition.apk" "$work/installer/instrumentation.apk" "$inputs/onnxruntime.aar" "$work/journey"
# Independently bind successful receipt and actual APK bytes before encryption.
PYTHONPATH=scripts python3 -B - "$work" <<'PY'
import json,os,sys
from pathlib import Path
from run_novaos107_test_edition import CASES,INSTALLER_NAME,verify_builder_receipt,require
w=Path(sys.argv[1]); source=os.environ["GITHUB_SHA"]
apk,test=verify_builder_receipt(w/"installer"/INSTALLER_NAME,w/"installer"/"instrumentation.apk",source,source)
r=json.loads((w/"journey/receipt.json").read_text())
require(r["decision"]=="PASS" and r["source_sha"]==source and r["apk_sha256"]==apk and r["instrumentation_sha256"]==test and r["cases"]==list(CASES),"Exact passing receipt required")
PY
# Authenticated encryption of the verified installer only; no plaintext public artifact.
openssl cms -encrypt -binary -aes-256-gcm -in "$work/installer/NovaOS-2.6.0-Build107-Test-Edition.apk" -outform DER -out "$evidence/verified-test-edition.apk.cms" -recip "$cert" -keyopt rsa_padding_mode:oaep -keyopt rsa_oaep_md:sha256
sha256sum "$evidence/verified-test-edition.apk.cms" > "$evidence/envelope-sha256.txt"
