#!/usr/bin/env bash
# Inactive isolated derivative only. No artifact upload, production credentials or model acquisition.
set -euo pipefail
unset PYTHONOPTIMIZE
umask 077
[[ $# == 1 && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:-}" == 1374324372 && "${GITHUB_ACTOR_ID:-}" == 16270479 && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
[[ "${GITHUB_REF:-}" == refs/heads/diagnostic/novaos107-restore-only-v4-once && "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_RUN_ATTEMPT:-}" == 1 ]]
cd "$(git rev-parse --show-toplevel)"
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
[[ -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_FILE:-}${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_PASSWORD:-}${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_ALIAS:-}${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_PASSWORD:-}${PRIVATE_GALLERY_STORE_FILE:-}${PRIVATE_GALLERY_STORE_PASSWORD:-}${PRIVATE_GALLERY_KEY_ALIAS:-}${PRIVATE_GALLERY_KEY_PASSWORD:-}" ]]
unset GH_TOKEN GITHUB_TOKEN
out=$(realpath -m "$1")
[[ "$out" == "${RUNNER_TEMP:?}/nova107-restore-only" && ! -e "$out" && ! -L "$out" ]]
[[ -f "$RUNNER_TEMP/novaos100-compose-seed.gradle" ]]
[[ ! -e app/build/outputs/apk/restoreEdition && ! -e app/build/outputs/apk/androidTest/restoreEdition ]]
python3 -B - <<'PY'
import json
from pathlib import Path
record=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
assert record["status"]=="pending" and record["approval"] is None
PY
temp=$(mktemp -d "$RUNNER_TEMP/nova107-restore-build.XXXXXXXX")
success=false
trap 'rm -rf -- "$temp"; if [[ "$success" != true ]]; then rm -rf -- "$out"; fi' EXIT
args=(-PnovaosRestoreOnly=true --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8' -Pkotlin.compiler.execution.strategy=in-process)
# Prove the ordinary production/rehearsal entry points are absent, not merely skipped.
./gradlew :app:tasks --all "${args[@]}" > "$temp/tasks.txt"
if grep -Eq '^(assembleRelease|assembleRehearsalEdition|packageRelease|packageRehearsalEdition)( |$)' "$temp/tasks.txt"; then exit 1; fi
./gradlew :app:assembleRestoreEdition :app:assembleRestoreEditionAndroidTest "${args[@]}" 2>&1 | tee "$temp/assemble.log"
shopt -s nullglob
apps=(app/build/outputs/apk/restoreEdition/*.apk)
tests=(app/build/outputs/apk/androidTest/restoreEdition/*.apk)
[[ "${#apps[@]}" == 1 && "${#tests[@]}" == 1 ]]
# Inspect the actual unsigned assembled package before lint or any test signing.
"$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" manifest print "${apps[0]}" > "$temp/unsigned-manifest.xml"
PYTHONPATH=scripts python3 -B - "$temp/unsigned-manifest.xml" <<'PYMANIFEST'
import sys
from xml.etree import ElementTree as ET
from verify_novaos107_restore_only_probe import ANDROID, check
root=ET.parse(sys.argv[1]).getroot()
print("Unsigned merged manifest permissions:", sorted(str(n.get(ANDROID+"name")) for n in root if n.tag.startswith("uses-permission")))
print("Unsigned merged manifest telephony features:", [dict(n.attrib) for n in root.findall("uses-feature") if n.get(ANDROID+"name")=="android.hardware.telephony"])
check(sys.argv[1])
PYMANIFEST
set +e
./gradlew :app:lintRestoreEdition "${args[@]}" > "$temp/lint.log" 2>&1
status=$?
set -e
cat "$temp/assemble.log" "$temp/lint.log" > "$temp/build-and-lint.log"
python3 -B scripts/verify_novaos107_restore_only_probe.py --lint app/build/reports/lint-results-restoreEdition.xml "$temp/build-and-lint.log" "$status"

tools="$ANDROID_HOME/build-tools/36.0.0"
export NOVA_RESTORE_KEY_PASS="$(openssl rand -hex 32)"
keytool -genkeypair -noprompt -storetype PKCS12 -keystore "$temp/test.p12" -storepass:env NOVA_RESTORE_KEY_PASS -alias nova-restore -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=NovaOS Restore Only Diagnostic" >/dev/null 2>&1
mkdir -m 700 "$out"
python3 -B - "$out/lint-receipt.json" "$status" "$temp/build-and-lint.log" <<'PYLINT'
import hashlib,json,sys
from pathlib import Path
p,status,log=sys.argv[1:]
Path(p).write_text(json.dumps({"policy":"existing restricted edition lint policy, distinct task names only", "decision":"PASS", "gradle_status":int(status), "log_sha256":hashlib.sha256(Path(log).read_bytes()).hexdigest()},sort_keys=True)+"\n")
PYLINT
for label in app tests; do
  if [[ "$label" == app ]]; then src="${apps[0]}"; dst="$out/NovaOS-2.6.0-Build107-Restore-Only.apk"; else src="${tests[0]}"; dst="$out/instrumentation.apk"; fi
  "$tools/zipalign" -P 16 -f 4 "$src" "$temp/aligned-$label.apk"
  "$tools/apksigner" sign --ks "$temp/test.p12" --ks-pass env:NOVA_RESTORE_KEY_PASS --key-pass env:NOVA_RESTORE_KEY_PASS --ks-key-alias nova-restore --out "$dst" "$temp/aligned-$label.apk"
  "$tools/apksigner" verify --verbose --print-certs "$dst"
done
unset NOVA_RESTORE_KEY_PASS
(cd "$out" && sha256sum NovaOS-2.6.0-Build107-Restore-Only.apk instrumentation.apk >SHA256SUMS)
python3 -B scripts/run_novaos107_restore_only_probe.py "$out"
success=true
printf '%s\n' 'RESTORE ONLY diagnostic journey passed; no upload or production release.'
