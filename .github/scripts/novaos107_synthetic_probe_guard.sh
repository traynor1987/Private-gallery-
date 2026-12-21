#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE
inactive_sha=aabe112107ba653e7bb2bdf06afefe61a5855c26
inactive_tree=f86baed928f62cc340a3963a21940bcb1b205b69
source_sha=2b002fe2ae969cb5919fb3fee11db8ce4c41693d
source_tree=65310aed89ec5d7b094fd175fd5d79ee3dab9fb3
integrated=56f6631dabb3e15b032d89dc00cb15e27c8e12c3
integrated_tree=476d837ad08cce973487f070e31a72a4e754f349
branch=refs/heads/diagnostic/novaos107-v12-synthetic-contact-trace-once
helper=.github/scripts/novaos107_synthetic_probe_guard.sh
workflow=.github/workflows/novaos107-synthetic-probe.yml
[[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 && "${GITHUB_ACTOR_ID:?}" == 16270479 ]]
[[ "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" && "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${RUNNER_ENVIRONMENT:?}" == github-hosted && "${GITHUB_JOB:?}" == synthetic ]]
[[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$inactive_sha" && "$(git show -s --format=%P "$inactive_sha")" == "$source_sha" && "$(git rev-parse "$inactive_sha^{tree}")" == "$inactive_tree" && "$(git show -s --format=%P "$source_sha")" == "$integrated" && "$(git rev-parse "$source_sha^{tree}")" == "$source_tree" && "$(git rev-parse "$integrated^{tree}")" == "$integrated_tree" ]]
[[ "$(git diff --name-status "$inactive_sha" HEAD)" == "$(printf 'M\t%s\n' "$helper" "$workflow" | sort)" ]]
[[ "$(git diff --name-status "$source_sha" HEAD)" == "$(printf 'A\t%s\n' "$helper" "$workflow" | sort)" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" && -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
python3 -B - "$source_sha" "$integrated" "$branch" "$inactive_sha" <<'PY'
import json,os,subprocess,sys
from pathlib import Path
source,integrated,branch,inactive=sys.argv[1:]
e=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
assert e["before"]==inactive and e["after"]==os.environ["GITHUB_SHA"] and e["ref"]==branch
assert not e["created"] and not e["deleted"] and not e["forced"]
assert str(e["repository"]["id"])=="1374324372" and str(e["sender"]["id"])=="16270479"
assert e["repository"]["private"] is False
actual=subprocess.check_output(["git","diff","--name-only","-z","--no-renames",integrated,source]).decode().strip("\0").split("\0")
expected=["app/build.gradle.kts","app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoOnnxEngine.java","app/src/synthetic107Journey/AndroidManifest.xml","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemoryLocalStoreTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/photointelligence/PhotoPrimaryDestinationUiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/CompanionReminder107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaAndroidCalendarRange107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaTaskReminderRestart107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/launcher/CompanionReminderReview107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/launcher/GuardianAdaptiveActionUiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/HealthConnectRead107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaContactReview107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaUsageReview107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/OwnerEvidencePdf107AndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/ui/CameraWaveE107UiTest.kt","app/src/syntheticProbe/AndroidManifest.xml","docs/novaos107/SYNTHETIC_INSTRUMENTATION_DIAGNOSTIC_V10.md","scripts/prepare_novaos107_synthetic_probe.sh","scripts/run_novaos107_synthetic_probe.py","scripts/run_novaos107_synthetic_probe_test.py","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemoryDurableOutboxAndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarConsent107UiTest.kt"]
assert sorted(actual)==sorted(expected)
for copy in Path("app/src/synthetic107Journey/java").rglob("*.kt"):
    original=Path(str(copy).replace("synthetic107Journey","androidTest"))
    assert copy.read_bytes()==original.read_bytes(), str(copy)
assert len(list(Path("app/src/synthetic107Journey/java").rglob("*.kt")))==14
a=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
assert a["status"]=="pending" and a["approval"] is None
assert len(a["required_notices"])==30 and all(v is None for v in a["required_notices"].values())
PY
