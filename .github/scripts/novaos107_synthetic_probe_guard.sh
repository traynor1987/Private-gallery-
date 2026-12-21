#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE
source_sha=732a8f75c5b3b999546a22389ed6a51f31b2365c
source_tree=584ba0f146bd7c0d416bff07dcb3708dd85f4968
integrated=29529d169be162c659818528a3a9208de18e96c5
integrated_tree=0b7db21ad4c7e2e71de3026f64ddcae6fbd5fbf2
branch=refs/heads/diagnostic/novaos107-synthetic-integrated-once
helper=.github/scripts/novaos107_synthetic_probe_guard.sh
workflow=.github/workflows/novaos107-synthetic-probe.yml
[[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 && "${GITHUB_ACTOR_ID:?}" == 16270479 ]]
[[ "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" && "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${RUNNER_ENVIRONMENT:?}" == github-hosted && "${GITHUB_JOB:?}" == synthetic ]]
[[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source_sha" && "$(git rev-parse "$source_sha^{tree}")" == "$source_tree" && "$(git rev-parse "$integrated^{tree}")" == "$integrated_tree" ]]
[[ "$(git diff --name-status "$source_sha" HEAD)" == "$(printf 'A\t%s\n' "$helper" "$workflow" | sort)" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" && -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
python3 -B - "$source_sha" "$integrated" "$branch" <<'PY'
import json,os,subprocess,sys
from pathlib import Path
source,integrated,branch=sys.argv[1:]
e=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
assert e["before"]==source and e["after"]==os.environ["GITHUB_SHA"] and e["ref"]==branch
assert not e["created"] and not e["deleted"] and not e["forced"]
assert str(e["repository"]["id"])=="1374324372" and str(e["sender"]["id"])=="16270479"
assert e["repository"]["private"] is False
actual=subprocess.check_output(["git","diff","--name-only","-z","--no-renames",integrated,source]).decode().strip("\0").split("\0")
expected=["app/build.gradle.kts","app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoOnnxEngine.java","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemoryLocalStoreTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/CompanionReminder107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/ui/CameraWaveE107UiTest.kt","app/src/syntheticProbe/AndroidManifest.xml","docs/novaos107/SYNTHETIC_INSTRUMENTATION_DIAGNOSTIC.md","scripts/prepare_novaos107_synthetic_probe.sh","scripts/run_novaos107_synthetic_probe.py"]
assert sorted(actual)==sorted(expected)
for copy in Path("app/src/synthetic107Journey/java").rglob("*.kt"):
    original=Path(str(copy).replace("synthetic107Journey","androidTest"))
    expected=original.read_text()
    if copy.name=="PrimaryMemoryLocalStoreTest.kt":
        expected=expected.replace("fun primary_only_explicit_storage_reopens_and_rejects_stale_writes() =","fun primary_only_explicit_storage_reopens_and_rejects_stale_writes(): Unit =").replace("assertThrows(IllegalArgumentException::class.java) { PrimaryMemoryLocalStore(hidden) }\n            }\n        }\n    }","assertThrows(IllegalArgumentException::class.java) { PrimaryMemoryLocalStore(hidden) }\n            }\n        }\n        Unit\n    }")
    assert copy.read_text()==expected, str(copy)
assert len(list(Path("app/src/synthetic107Journey/java").rglob("*.kt")))==3
a=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
assert a["status"]=="pending" and a["approval"] is None
PY
