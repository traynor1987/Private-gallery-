#!/usr/bin/env bash
# Explicit disposable emulator-only diagnostic. Never publish/retain APKs.
set -euo pipefail
if [[ $# != 3 || ! $1 =~ ^[0-9a-f]{40}$ ]]; then
  echo "Usage: $0 <exact reviewed source SHA> <verified diagnostic asset root> <exact owned runtime AAR>" >&2
  exit 2
fi
source_sha=$1
repo=$(git rev-parse --show-toplevel)
[[ $(git -C "$repo" rev-parse HEAD) == "$source_sha" ]]
[[ -z $(git -C "$repo" status --porcelain --untracked-files=all) ]]
assets=$(realpath -e "$2")
runtime=$(realpath -e "$3")
[[ -d "$assets" && -f "$runtime" ]]
verify() {
  local file=$1 expected=$2
  [[ -f "$file" && ! -L "$file" && $(sha256sum -- "$file" | cut -d' ' -f1) == "$expected" ]]
}
verify "$assets/photointelligence/semantic-uint8.onnx" 6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9
verify "$assets/photointelligence/sensitive.onnx" 8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507
verify "$assets/photointelligence/tokenizer.json" 6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35
verify "$runtime" 8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e
[[ $(wc -c < "$runtime") == 41165668 ]]
# Exactly one connected Android 17 emulator; never install on the owner's phone.
adb_output=$(adb devices)
mapfile -t devices < <(printf '%s\n' "$adb_output" | tail -n +2 | awk 'NF{print $1 ":" $2}')
[[ ${#devices[@]} == 1 && ${devices[0]} =~ ^emulator-[0-9]+:device$ ]]
export ANDROID_SERIAL=${devices[0]%:device}
[[ $(adb -s "$ANDROID_SERIAL" shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $(adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk | tr -d '\r') == 37 ]]
# Never replace an existing installation; this diagnostic needs a fresh emulator.
for package in uk.co.traynor.privategallery.hiddenprototype uk.co.traynor.privategallery.hiddenprototype.test; do
  [[ -z $(adb -s "$ANDROID_SERIAL" shell pm path "$package" | tr -d '\r') ]]
done
gate=app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexEnrollment.kt
fixture=app/src/photoIndexQualificationAndroidTest/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexQualifiedEnrollmentJourneyTest.kt
target=app/src/androidTest/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexQualifiedEnrollmentJourneyTest.kt
verify "$repo/$gate" 29f5100158055c56ced56a5300ad11db2d35b091fe0085be876a369baa444d55
verify "$repo/$fixture" 13e170b1caf56b489a35e24e34a72b11792c34fc3740da0f2337c3598ab5471a
[[ ! -e "$repo/$target" ]]
tmp=$(mktemp -d "${RUNNER_TEMP:-/tmp}/nova107-index-qual.XXXXXXXX")
work="$tmp/checkout"
cleanup() {
  if [[ $(adb -s "$ANDROID_SERIAL" shell getprop ro.kernel.qemu 2>/dev/null | tr -d '\r') == 1 ]]; then
    adb -s "$ANDROID_SERIAL" uninstall uk.co.traynor.privategallery.hiddenprototype.test >/dev/null 2>&1 || true
    adb -s "$ANDROID_SERIAL" uninstall uk.co.traynor.privategallery.hiddenprototype >/dev/null 2>&1 || true
  fi
  if [[ -d "$work" ]]; then git -C "$repo" worktree remove --force "$work" || true; fi
  rm -rf -- "$tmp"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
git -C "$repo" worktree add --detach "$work" "$source_sha"
# No release/rehearsal tasks; temporary source changes are not committed.
python3 - "$work/$gate" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1])
data=p.read_bytes()
before=b"internal object PhotoIndexQualification {\n    fun ready():Boolean=false\n}"
after=b"internal object PhotoIndexQualification {\n    fun ready():Boolean=uk.co.traynor.privategallery.BuildConfig.DEBUG\n}"
if data.count(before)!=1:
    raise SystemExit("exact disabled qualification gate not found")
p.write_bytes(data.replace(before,after))
PY
cp -- "$work/$fixture" "$work/$target"
[[ $(git -C "$work" diff --name-only) == "$gate" ]]
[[ $(git -C "$work" ls-files --others --exclude-standard) == "$target" ]]
(
  cd "$work"
  ./gradlew --no-daemon --no-build-cache :app:connectedDebugAndroidTest \
    -PnovaPhotoModelDiagnostic=true \
    "-PnovaPhotoModelDiagnosticAssets=$assets" \
    "-PnovaPhotoOwnedRuntimeAar=$runtime" \
    -Pandroid.testInstrumentationRunnerArguments.class=uk.co.traynor.privategallery.core.photointelligence.PhotoIndexQualifiedEnrollmentJourneyTest
  # The test is opt-in and must actually run once with no skipped result.
  python3 - <<'PY'
from pathlib import Path
import xml.etree.ElementTree as ET
name="uk.co.traynor.privategallery.core.photointelligence.PhotoIndexQualifiedEnrollmentJourneyTest"
cases=[]
for path in Path("app/build/outputs/androidTest-results").rglob("*.xml"):
    root=ET.parse(path).getroot()
    cases.extend(c for c in root.iter("testcase") if c.get("classname")==name)
if len(cases)!=1 or cases[0].get("name")!="realHiddenControllerCreateReuseClearAndLock" or any(c.tag in {"failure","error","skipped"} for c in cases[0]):
    raise SystemExit("missing, duplicate, failed or skipped qualification fixture")
print("PASS exact isolated enrollment/controller/clear/lock journey")
PY
)
[[ -z $(git -C "$repo" status --porcelain --untracked-files=all) ]]
echo "Qualification diagnostic complete; committed gate still disabled. Disposable binaries removed on exit."
