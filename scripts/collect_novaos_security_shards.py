"""Collect and verify exact-source evidence using authenticated read-only Actions requests."""

import argparse
from datetime import datetime, timezone
from hashlib import sha256
from io import BytesIO
import json
import os
from pathlib import Path
import re
from struct import unpack
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import collect_novaos_build103_preview as preview103
import collect_novaos_build104_preview as preview104
from collect_novaos_whats_up_pr_first import GitHub
from novaos_build100_admission import REPO_ID, same_repository
from novaos_build100_evidence import ArtifactPin, positive_int, unique_receipt_object, utc_timestamp, verify_upload_log
from novaos_build102_scope import authenticate_scope
import novaos_build106_scope as build106_scope
from novaos_release_dispatch import owner
from novaos_security_companions import JOBS as COMPANION_JOBS
import novaos_security_shard_evidence as evidence
from novaos_security_shard_runtime import (
    BINDINGS, OUT, STAGE, SUMMARY, context, full_proof, materialize_prepare, verify_compose_seed,
    plan_directory, read_json, verify_apk_metadata, verify_input_hashes, write_json,
)
from novaos_security_shards import SHARDS
from verify_novaos99_full_evidence import exact_cases, require, xml_cases

PREVIEW_BRANCH = "review/novaos-build101-preview"
PREVIEW_WORKFLOW = ".github/workflows/novaos-build101-preview.yml"
PREVIEW_JOB = "Build 101 fictional Android preview"
PREVIEW_ARTIFACT = "novaos-build101-fictional-preview"
PREVIEW_UPLOAD = "Retain verified fictional Android screenshots"
PREVIEW_STEPS = {"Run focused Build 101 Android preview", PREVIEW_UPLOAD}
PREVIEW_TESTS = {
    "uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText",
    "uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#rendersFictionalThreadsOnCoverAndInnerDisplays",
    "uk.co.traynor.privategallery.Android37Recents101Test#actualRecentsCannotExposeOwnedDialogImageWhenScreenshotsAllowed",
    "uk.co.traynor.privategallery.Android37Recents101Test#screenshotsAllowedForegroundButActualRecentsCannotExposeRenderedPhoto",
    "uk.co.traynor.privategallery.PrivacyViewerRepair1751Test#hiddenVisibleOverridesUnderlyingPrimaryGalleryScreenshotPreference",
    "uk.co.traynor.privategallery.ui.AiEditorProfessionalTest#bothSourcesCanBeReplacedWithoutChangingExactPromptAndResultCanBeDiscarded",
    "uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDockRemainsStationaryDuringAndAfterSwipeAndLibraryScroll",
    "uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDrawerReturnRevealsDockOverMultipleFrames",
}
PREVIEW_SHOTS = {"cover-conversations.png", "cover-thread.png", "cover-hidden.png", "cover-revealed.png",
                 "inner-dark.png"}
BUILD102_PREVIEW_BRANCH = "review/novaos-build102-preview"
BUILD102_PREVIEW_WORKFLOW = ".github/workflows/novaos-build102-preview.yml"
BUILD102_PREVIEW_ARTIFACT = "novaos-build102-fictional-preview"
BUILD102_PREVIEW_UPLOAD = "Retain verified Android UI results and fictional screenshots"
BUILD102_PREVIEW_STEPS = {"Prepare pinned Android 17 preview inputs",
                          "Build the test-only package and run focused unit tests",
                          "Run focused Android UI checks and capture the fictional preview", BUILD102_PREVIEW_UPLOAD}
BUILD102_PREVIEW_TESTS = {
    f"uk.co.traynor.privategallery.launcher.NovaOsBuild102PreviewTest#{name}"
    for name in ("capturesCoverHomeEditorAndWidgetStudio", "capturesControlCentreAndSystems", "capturesDrivingMode",
                 "capturesInnerHomeAndDesktop", "capturesAskNova")
} | {"uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#rendersFictionalThreadsOnCoverAndInnerDisplays"}
BUILD102_FUNCTIONAL_TESTS = {
    f"uk.co.traynor.privategallery.{name}" for name in (
        "launcher.LauncherVisualEdit102UiTest#placesShortcutInEmptyCellAndKeepsGap",
        "launcher.LauncherVisualEdit102UiTest#resizesWidgetFromVisualGridAndRetainsBindingIdentity",
        "launcher.LauncherVisualEdit102UiTest#changesOneDisplayAndPreservesPopulatedLegacyPreferences",
        "launcher.NovaLauncher72GesturesTest#holdAndMoveReordersDirectlyOnHomeAndSurvivesStoreReopen",
        "launcher.NovaLauncher72GesturesTest#rightToLeftInsertionFollowsTheDisplayedOrder",
        "launcher.NovaLauncherPlatform70Test#deniedNativeWidgetBindingRemovesUnownedHostId",
        "launcher.WhatsUpLauncherTest#overviewAndExactLinkKeepTrustAndContentWithinTheirAccounts",
        "launcher.WhatsUpLauncherTest#openingAConversationClearsOnlyItsLocalBadge",
        "launcher.WhatsUpLauncherTest#settingsSaveEachNotificationRoutingChoice",
        "novaos2.ControlCentreAndroid17Test#coverQuickActionsKeepAndroidInternetRotationAndSoundRoutes",
        "novaos2.ControlCentreAndroid17Test#coverArrangementIsEncryptedAndInnerStaysIndependent",
        "novaos2.NovaWaveAIntegrationTest#coverSwipeAndThemeContrastRespectSanctuary",
        "novaos2.working.WorkingModeUiTest#coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools",
    )
}
BUILD102_PREVIEW_SHOTS = PREVIEW_SHOTS | {
    "cover-home.png", "edit-home.png", "widget-studio.png", "control-centre.png", "novaos-systems.png",
    "driving-mode.png", "inner-home.png", "desktop-mode.png", "ask-nova.png", "cover-overview.png",
}
PREPARE_JOB = "Prepare shared Android 17 security inputs"
PREPARE_ARTIFACT = "novaos-security-inputs-attempt-1"
PREPARE_UPLOAD = "Retain shared security inputs"
PREPARE_STEPS = {"Require verified focused preview", "Build and check exact-source debug artifacts",
                 "Run host security gates", "Discover exact APK tests and verify ARM64 runtime",
                 "Verify and plan shared security inputs", PREPARE_UPLOAD}
BUILD103_PREVIEW_SHOTS = {f"{stem}.png" for stem in (*preview103.CAPTURES, *preview103.ADDITIONAL_CAPTURES)}
BUILD104_PREVIEW_SHOTS = {f"{stem}.png" for stem in (*preview104.CAPTURES, *preview104.ADDITIONAL_CAPTURES)}
BUILD106_SCOPE_STEP = "Verify the exact Build 106 protected scope"
BUILD106_FOCUSED_RUN = 50308301793
BUILD106_FOCUSED_WORKFLOW = 453677659
BUILD106_PREVIEW_UPLOAD = "Retain focused verification and Android images"
BUILD106_RELEASE_UPLOAD = "Retain developer release lint and unsigned preview"
BUILD106_PREVIEW_ARTIFACT = ("novaos-build105-focused-evidence", 17235046365,
                            "ee662ece926107331b51a9471fc1e170b98086254ea08ead639f0808da2bbd46")
BUILD106_RELEASE_ARTIFACT = ("novaos-build106-unsigned-developer-preview", 17232900843,
                            "1c6ff7dd9a185bd4d624086e6a526c75be01ad9e0e3605c851ae1f5dcbde0acc")
BUILD104_SCOPE_STEP = "Verify the exact Build 104 protected scope"
BUILD103_SCOPE_STEP = "Verify the exact Build 103 protected scope"
BUILD102_SCOPE_STEP = "Verify the exact Build 102 protected scope"
DOWNLOAD_LIMIT = 256 << 20
# V23's exact model-bearing preparation archive was 275,895,793 bytes
# (run 51087089153, artifact 17560539777). Preserve a bounded allowance
# for Build 109/111 shared preparation only, not previews or shard outputs.
BUILD109_PREPARE_DOWNLOAD_LIMIT = 320 << 20


def artifact_download_limit(run, job, name, upload):
    if (run.get("head_branch") in (evidence.BUILD109_BRANCH, evidence.BUILD111_BRANCH, evidence.BUILD112_BRANCH, evidence.BUILD113_BRANCH, evidence.BUILD114_BRANCH)
            and job.get("name") == PREPARE_JOB
            and name == PREPARE_ARTIFACT and upload == PREPARE_UPLOAD):
        return BUILD109_PREPARE_DOWNLOAD_LIMIT
    return DOWNLOAD_LIMIT


def positive_env(name):
    value = os.environ.get(name, "")
    require(re.fullmatch(r"[1-9][0-9]*", value), f"Missing verified {name}")
    return int(value)


def owner_run(api, run_id, source, tree, branch, workflow, *, completed):
    run = api.get(f"actions/runs/{run_id}")
    require(run.get("id") == run_id and positive_int(run.get("workflow_id"))
            and run.get("head_sha") == source and run.get("head_commit", {}).get("tree_id") == tree
            and run.get("head_branch") == branch and run.get("event") == "push"
            and evidence.matching_path(run.get("path"), workflow, branch)
            and all(same_repository(run.get(key)) for key in ("repository", "head_repository")),
            "Unexpected Actions workflow, repository, ref or source")
    registered = api.get(f"actions/workflows/{run['workflow_id']}")
    require(registered.get("id") == run["workflow_id"] and registered.get("path") == workflow
            and registered.get("state") == "active", "Wrong Actions workflow registration")
    if completed:
        require(run.get("status") == "completed" and run.get("conclusion") == "success",
                "The focused preview has not passed")
    else:
        require(run.get("run_attempt") == positive_env("GITHUB_RUN_ATTEMPT")
                and run.get("status") == "in_progress", "The security run is not on the current attempt")
    return run


def pages(api, endpoint, key, **query):
    total = None
    rows = []
    for page in range(1, 11):
        document = api.get(endpoint, per_page=100, page=page, **query)
        if total is None:
            total = document["total_count"]
        require(type(total) is int and 0 <= total <= 1000 and document["total_count"] == total,
                f"Unstable or oversized {key} inventory")
        batch = document[key]
        require(isinstance(batch, list) and len(batch) == min(100, total - len(rows)),
                f"Incomplete {key} page")
        rows.extend(batch)
        if len(rows) == total:
            ids = [row["id"] for row in rows]
            require(all(positive_int(value) for value in ids) and len(set(ids)) == len(rows),
                    f"Repeated or invalid {key} ID")
            return {"total_count": total, key: rows}
    raise ValueError(f"Incomplete {key} inventory")


def jobs(api, run, attempt):
    result = pages(api, f"actions/runs/{run['id']}/attempts/{attempt}/jobs", "jobs")
    require(all(row["run_attempt"] == attempt and row["run_id"] == run["id"]
                and row["head_sha"] == run["head_sha"] and row["head_branch"] == run["head_branch"]
                for row in result["jobs"]), "Unexpected GitHub job attempt, run or source")
    names = [row["name"] for row in result["jobs"]]
    require(len(set(names)) == len(names), "Duplicate GitHub Actions job name")
    return result


def successful(rows, name, steps):
    matched = [job for job in rows if job["name"] == name]
    require(len(matched) == 1 and evidence.successful_job(matched[0], steps),
            f"Missing successful mandatory Actions job or step: {name}")
    return matched[0]


def artifact_for(catalog, name):
    matching = [row for row in catalog["artifacts"] if row["name"] == name]
    require(len(matching) == 1, f"Missing or competing artifact: {name}")
    return matching[0]


def authenticate_artifact(api, run, job, observed, name, upload):
    limit = artifact_download_limit(run, job, name, upload)
    row = api.get(f"actions/artifacts/{observed['id']}")
    meta_fields = ("id", "name", "size_in_bytes", "digest", "expired", "created_at")
    require(all(row.get(field) == observed.get(field) for field in meta_fields)
            and positive_int(row.get("id")) and positive_int(row.get("size_in_bytes"))
            and row["name"] == name and row["expired"] is False
            and re.fullmatch(r"sha256:[a-f0-9]{64}", row.get("digest") or "")
            and row["size_in_bytes"] <= limit,
            f"Artifact metadata differs, is oversized or has expired: {name}")
    owner = row["workflow_run"]
    require(owner["id"] == run["id"] and owner["head_sha"] == run["head_sha"]
            and owner["head_branch"] == run["head_branch"]
            and owner["repository_id"] == owner["head_repository_id"] == REPO_ID,
            f"Artifact belongs to a different run, repository or source: {name}")
    created = utc_timestamp(row["created_at"], "artifact creation")
    started = utc_timestamp(job["started_at"], "owning job start")
    completed = utc_timestamp(job["completed_at"], "owning job completion")
    require(utc_timestamp(run["created_at"], "run creation") <= started <= created <= completed,
            f"Artifact creation is outside the owning job's execution: {name}")
    pin = ArtifactPin(run["id"], job["run_attempt"], job["id"], row["id"], row["digest"].split(":")[1])
    log = api.download(f"actions/jobs/{job['id']}/logs", limit=64 << 20).decode()
    verify_upload_log(job, log, upload, name, pin, row["size_in_bytes"])
    payload = api.download(f"actions/artifacts/{row['id']}/zip", limit=row["size_in_bytes"])
    require(len(payload) == row["size_in_bytes"] and sha256(payload).hexdigest() == pin.sha256,
            f"Downloaded artifact bytes differ from the authenticated job: {name}")
    return payload, pin


def verify_preview_results(archive, names, tests):
    with TemporaryDirectory(prefix="novaos-preview-") as temporary:
        for index, name in enumerate(sorted(names), start=1):
            (Path(temporary) / f"TEST-{index}.xml").write_bytes(archive.read(name))
        exact_cases(xml_cases(Path(temporary)), tests, "Focused preview Android tests")


def read_preview(payload, source, tree, *, build=101):
    with ZipFile(BytesIO(payload)) as archive:
        members = archive.infolist()
        require(len(members) == len({member.filename for member in members})
                and sum(member.file_size for member in members) <= 64 << 20
                and archive.getinfo("receipt.json").file_size <= 1 << 20,
                "Unexpected focused preview archive members")
        receipt = json.loads(archive.read("receipt.json"), object_pairs_hook=unique_receipt_object)
        screenshots = receipt["screenshots"]
        expected_shots = BUILD102_PREVIEW_SHOTS if build == 102 else PREVIEW_SHOTS
        expected_tests = BUILD102_PREVIEW_TESTS if build == 102 else PREVIEW_TESTS
        functional_tests = BUILD102_FUNCTIONAL_TESTS
        focused = {103: preview103, 104: preview104}.get(build)
        if focused:
            expected_shots = BUILD104_PREVIEW_SHOTS if build == 104 else BUILD103_PREVIEW_SHOTS
            expected_tests = focused.SNAPSHOT_TESTS
            functional_tests = focused.FUNCTIONAL_TESTS
        require(receipt["schema"] == 1 and receipt["source"] == source and receipt["tree"] == tree
                and receipt["result"] == "PASS" and isinstance(screenshots, dict)
                and set(screenshots) == expected_shots, "Missing exact passing focused preview screenshots")
        # Restoring concealment may legitimately reproduce the pre-reveal frame.
        distinct = {f"{stem}.png" for stem in focused.CAPTURES} if focused else expected_shots
        require(len({screenshots[name] for name in distinct}) == len(distinct), "Focused preview reused an image")
        if focused:
            for before, after in (("grid-cover-before", "grid-cover-top-row"), ("grid-inner-before", "grid-inner-top-row"),
                                  ("widget-before", "widget-resized"), ("cover-before-reveal", "cover-after-reveal-before-conceal"),
                                  ("cover-after-reveal-before-conceal", "cover-after-conceal")):
                require(screenshots[before + ".png"] != screenshots[after + ".png"], "Unchanged interaction captures")
        if build == 104:
            for before, after in (("appearance-premium", "appearance-classic"), ("sanctuary-selector", "sanctuary-active"),
                                  ("widget-cover-handles", "widget-cover-live"), ("widget-inner-handles", "widget-inner-live")):
                require(screenshots[before + ".png"] != screenshots[after + ".png"], "Unchanged Build 104 interaction")
        for name, digest in screenshots.items():
            data = archive.read(name)
            width = 790 if name.startswith(("inner", "grid-inner-")) or name in ("desktop-mode.png", "widget-unfolded.png") else 398
            if build == 104 and name.startswith("widget-inner-"):
                width = 790
            # Compose root captures can exclude system bars.
            root_capture = name.startswith("grid-") or (
                build == 104 and name.startswith(("appearance-", "premium-", "sanctuary-")))
            height = int.from_bytes(data[20:24], "big") if root_capture else 880
            limit_height = 880
            if build == 104 and (viewport := re.fullmatch(r"(?:grid|collections)-(392|840)-(840|900)-(?:LIGHT|DARK)[.]png", name)):
                width, limit_height = map(int, viewport.groups())
                height = int.from_bytes(data[20:24], "big")
            if build == 104 and name == "premium-updater.png":
                width = int.from_bytes(data[16:20], "big")
                require(180 <= width <= 398, "Unexpected updater dialog width")
            require(len(data) >= 8192 and data.startswith(b"\x89PNG\r\n\x1a\n")
                    and 0 < height <= limit_height and unpack(">II", data[16:24]) == (width, height)
                    and sha256(data).hexdigest() == digest,
                    f"Focused preview screenshot bytes or viewport differ: {name}")
        reports = [member.filename for member in members if re.fullmatch(r"android-[1-9][0-9]*[.]xml", member.filename)]
        if build in (102, 103, 104):
            functional = [member.filename for member in members
                          if re.fullmatch(r"functional-tests/(?:[^/]+/)*TEST-[^/]+[.]xml", member.filename)]
            app = receipt.get("debug_apk_sha256", "")
            instrumentation = receipt.get("test_apk_sha256", "")
            require(receipt.get("purpose") == "fictional Android preview"
                    and all(re.fullmatch(r"[a-f0-9]{64}", value) for value in (app, instrumentation))
                    and app != instrumentation, f"Missing Build {build} preview APK receipt")
            expected_apks = (f"{app}  app/build/outputs/apk/debug/app-debug.apk\n"
                             f"{instrumentation}  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n")
            require(archive.read("debug-inputs.sha256").decode() == expected_apks, f"Build {build} preview APK receipts differ")
            require(receipt.get("functional_tests") == sorted(functional_tests)
                    and receipt.get("snapshot_tests") == sorted(expected_tests),
                    f"Build {build} focused Android report inventory differs")
            require(receipt.get("android_reports") == {name: sha256(archive.read(name)).hexdigest()
                                                        for name in functional + reports},
                    f"Build {build} Android report hashes differ")
            verify_preview_results(archive, functional, functional_tests)
        verify_preview_results(archive, reports, expected_tests)
        return sorted(screenshots)


def preview(api, source, tree, *, build=101):
    if build in (102, 103, 104):
        branch, workflow = BUILD102_PREVIEW_BRANCH, BUILD102_PREVIEW_WORKFLOW
        job_name, artifact, steps, upload = "preview", BUILD102_PREVIEW_ARTIFACT, BUILD102_PREVIEW_STEPS, BUILD102_PREVIEW_UPLOAD
        if build in (103, 104):
            branch, workflow = f"review/novaos-build{build}-preview", f".github/workflows/novaos-build{build}-preview.yml"
            artifact = f"novaos-build{build}-fictional-preview"
        endpoint = f"actions/workflows/{Path(workflow).name}/runs"
        runs = pages(api, endpoint, "workflow_runs", branch=branch, head_sha=source, event="push")["workflow_runs"]
        require(len(runs) == 1, f"Build {build} requires one authoritative exact-source focused run")
        run_id = runs[0]["id"]
    else:
        branch, workflow = PREVIEW_BRANCH, PREVIEW_WORKFLOW
        job_name, artifact, steps, upload = PREVIEW_JOB, PREVIEW_ARTIFACT, PREVIEW_STEPS, PREVIEW_UPLOAD
        run_id = positive_env("NOVAOS_BUILD101_PREVIEW_RUN")
    run = owner_run(api, run_id, source, tree, branch, workflow, completed=True)
    attempt = run["run_attempt"]
    require(type(attempt) is int and 1 <= attempt <= 51, "Invalid focused preview attempt")
    job = successful(jobs(api, run, attempt)["jobs"], job_name, steps)
    catalog = pages(api, f"actions/runs/{run_id}/artifacts", "artifacts")
    observed = artifact_for(catalog, artifact)
    if build == 101:
        artifact_id = positive_env("NOVAOS_BUILD101_PREVIEW_ARTIFACT")
        digest = os.environ.get("NOVAOS_BUILD101_PREVIEW_SHA256", "")
        require(re.fullmatch(r"[a-f0-9]{64}", digest) and observed["id"] == artifact_id
                and observed["digest"] == "sha256:" + digest, "Focused preview artifact differs from its independent pin")
    payload, pin = authenticate_artifact(api, run, job, observed, artifact, upload)
    require(api.get(f"actions/runs/{run_id}") == run, "Focused preview changed during authentication")
    return {"source": source, "tree": tree, "run_id": run_id, "job_id": pin.job, "artifact_id": pin.artifact,
            "artifact_digest": row_digest(pin), "screenshots": read_preview(payload, source, tree, build=build)}


def verify_build106_preview(payload):
    with ZipFile(BytesIO(payload)) as archive, TemporaryDirectory(prefix="novaos106-focused-") as temp:
        logs = {"instrumentation.log": "OK (94 tests)"}
        logs.update({f"sms-role-{phase}.log": "OK (1 test)" for phase in ("before", "chooser", "held", "after")})
        for name, expected in logs.items():
            lines = archive.read(f"build105-focused/{name}").decode().splitlines()
            require([line for line in lines if line.startswith("OK (")] == [expected]
                    and not any(re.fullmatch(r"INSTRUMENTATION_STATUS_CODE: -[1-4]", line) for line in lines),
                    f"Incomplete Build 106 instrumentation receipt: {name}")
        reports = sorted(name for name in archive.namelist()
                         if re.fullmatch(r"test-results/testDebugUnitTest/TEST-[^/]+[.]xml", name))
        require(len(reports) == len(set(reports)) > 0, "Missing or duplicate Build 106 JVM reports")
        for index, name in enumerate(reports):
            (Path(temp) / f"TEST-{index}.xml").write_bytes(archive.read(name))
        require(len(xml_cases(Path(temp))) == 212, "Unexpected Build 106 focused JVM inventory")


def verify_build106_release_preview(payload):
    with ZipFile(BytesIO(payload)) as archive:
        source = archive.read("git-source.txt").decode().splitlines()
        require(source == [build106_scope.PRODUCT, build106_scope.PRODUCT_TREE],
                "Build 106 release preview source differs from the accepted product")
        lint = archive.read("lint-results-release.txt").decode().splitlines()
        require(lint[-1] == "0 errors, 367 warnings, 1 hint", "Unexpected exact-source release lint result")
        receipt = archive.read("unsigned-apk.sha256").decode().split()
        digest = sha256()
        with archive.open("app-release-unsigned.apk") as apk:
            while block := apk.read(1 << 20):
                digest.update(block)
        require(len(receipt) == 2 and Path(receipt[1]).name == "app-release-unsigned.apk"
                and receipt[0] == digest.hexdigest(), "Build 106 unsigned APK digest differs from its receipt")
        badging = archive.read("apk-badging.txt").decode().splitlines()
        require(badging[0].startswith("package: name='uk.co.traynor.privategallery' versionCode='106' versionName='2.5.0'")
                and "targetSdkVersion:'37'" in badging and "application-debuggable" not in badging,
                "Build 106 unsigned release package identity is invalid")
        return digest.hexdigest()


def preview106(api):
    run = owner_run(api, BUILD106_FOCUSED_RUN, build106_scope.PRODUCT, build106_scope.PRODUCT_TREE,
                    "development/novaos-build106", ".github/workflows/novaos-build105-focused.yml",
                    completed=True)
    require(run["workflow_id"] == BUILD106_FOCUSED_WORKFLOW and run["run_attempt"] == 1,
            "Unexpected exact-source Build 106 focused workflow or attempt")
    rows = jobs(api, run, 1)["jobs"]
    catalog = pages(api, f"actions/runs/{run['id']}/artifacts", "artifacts")

    def authenticate(job_name, steps, job_id, artifact, upload):
        job = successful(rows, job_name, steps | {upload})
        name, artifact_id, digest = artifact
        observed = artifact_for(catalog, name)
        require(job["id"] == job_id and observed["id"] == artifact_id and observed["digest"] == "sha256:" + digest,
                f"Build 106 review evidence differs from the verified job or artifact: {name}")
        return authenticate_artifact(api, run, job, observed, name, upload)

    payload, focused = authenticate("preview", {"Prepare pinned Android 17 preview inputs",
        "Run early lint, build debug packages and run focused JVM tests",
        "Run Android regressions and capture fictional previews"}, 155179703419,
        BUILD106_PREVIEW_ARTIFACT, BUILD106_PREVIEW_UPLOAD)
    verify_build106_preview(payload)
    payload, release = authenticate("release-preview", {"Prepare pinned Android 17 release-variant inputs",
        "Lint release and assemble an unsigned developer APK"}, 155179703956,
        BUILD106_RELEASE_ARTIFACT, BUILD106_RELEASE_UPLOAD)
    apk_digest = verify_build106_release_preview(payload)
    require(api.get(f"actions/runs/{run['id']}") == run, "Build 106 focused verification changed during authentication")
    return {"source": build106_scope.PRODUCT, "tree": build106_scope.PRODUCT_TREE, "run_id": run["id"],
            "focused": {"job_id": focused.job, "artifact_id": focused.artifact, "artifact_digest": row_digest(focused),
                        "android_cases": 94, "sms_role_phases": 4, "jvm_cases": 212},
            "unsigned_release": {"job_id": release.job, "artifact_id": release.artifact,
                                 "artifact_digest": row_digest(release), "apk_sha256": apk_digest}}


def prerequisite(api, run, source, tree, build):
    if build == 101:
        return preview(api, source, tree, build=build)
    event = read_json(Path(os.environ["GITHUB_EVENT_PATH"]))
    if build == 106:
        scope = build106_scope.authenticate_scope(api, Path.cwd(), run, source, tree, event)
        return {**preview106(api), "protected_scope": scope}
    if build == 109:
        import novaos_build109_scope as scope109
        from novaos_build109_prerequisites import authenticate_precertification
        import sys
        scope, local = scope109.authenticate_scope(api, Path.cwd(), run, source, tree, event)
        return authenticate_precertification(api, sys.modules[__name__], owner, Path.cwd(), scope, local)
    if build == 114:
        import novaos_build114_scope as scope114
        from novaos_build114_prerequisites import authenticate_precertification
        import sys
        scope, local = scope114.authenticate_scope(api, Path.cwd(), run, source, tree, event)
        return authenticate_precertification(api, sys.modules[__name__], owner, Path.cwd(), scope, local)
    if build == 113:
        import novaos_build113_scope as scope113
        from novaos_build113_prerequisites import authenticate_precertification
        import sys
        scope, local = scope113.authenticate_scope(api, Path.cwd(), run, source, tree, event)
        return authenticate_precertification(api, sys.modules[__name__], owner, Path.cwd(), scope, local)
    if build == 112:
        import novaos_build112_scope as scope112
        from novaos_build112_prerequisites import authenticate_precertification
        import sys
        scope, local = scope112.authenticate_scope(api, Path.cwd(), run, source, tree, event)
        return authenticate_precertification(api, sys.modules[__name__], owner, Path.cwd(), scope, local)
    if build == 111:
        import novaos_build111_scope as scope111
        from novaos_build111_prerequisites import authenticate_precertification
        import sys
        scope, local = scope111.authenticate_scope(api, Path.cwd(), run, source, tree, event)
        return authenticate_precertification(api, sys.modules[__name__], owner, Path.cwd(), scope, local)
    scope = authenticate_scope(api, Path.cwd(), run, source, tree, event, build=build)
    return {**preview(api, source, tree, build=build), "protected_scope": scope}


def row_digest(pin):
    return "sha256:" + pin.sha256


def receive_prepare(api, run, source, tree, first_attempt, catalog):
    scope_steps = {102: {BUILD102_SCOPE_STEP}, 103: {BUILD103_SCOPE_STEP}, 104: {BUILD104_SCOPE_STEP}, 106: {BUILD106_SCOPE_STEP},
                   109: {"Verify the exact Build 109 protected scope",
                         "Prepare exact admitted model and runtime inputs",
                         "Verify retained exact Build 109 case and fixture inventory"},
                   111: {"Verify the exact Build 111 protected scope",
                         "Verify the pinned Tesseract model before compilation",
                         "Prepare exact admitted model and runtime inputs",
                         "Verify retained exact Build 111 case and fixture inventory"},
                   112: {"Verify the exact Build 112 protected scope", "Verify retained exact Build 112 case and fixture inventory"},
                   113: {"Verify the exact Build 113 protected scope", "Verify retained exact Build 113 case and fixture inventory"},
                   114: {"Verify the exact Build 114 protected scope", "Verify retained exact Build 114 case and fixture inventory"}}
    build = evidence.SECURITY_BUILDS[run["head_branch"]]
    steps = PREPARE_STEPS | scope_steps.get(build, set())
    job = successful(first_attempt["jobs"], PREPARE_JOB, steps)
    observed = artifact_for(catalog, PREPARE_ARTIFACT)
    payload, pin = authenticate_artifact(api, run, job, observed, PREPARE_ARTIFACT, PREPARE_UPLOAD)
    if build in (109, 111, 112, 113, 114):
        STAGE.parent.mkdir(parents=True, exist_ok=True)
    shared = evidence.read_archive(payload, observed, STAGE)
    if build in (109, 111, 112, 113, 114):
        require(read_json(STAGE / OUT / "focused-preview.json") ==
                prerequisite(api, run, source, tree, build), f"Build {build} recipients must independently authenticate preview")
    verify_apk_metadata(STAGE)
    verify_compose_seed(STAGE / "novaos100-compose-seed")
    plan = plan_directory(STAGE, source, tree, str(run["id"]))
    verify_input_hashes(STAGE, plan)
    require(shared.get("schema") == 1 and shared.get("decision") == "PASS" and shared.get("attempt") == 1
            and all(shared.get(key) == plan[key] for key in BINDINGS)
            and read_json(STAGE / "plan.json") == plan, "Shared plan differs from its verified inputs")
    return plan, job, pin


def require_recipient_probe(api, run, first, catalog, plan):
    from novaos107_recipient_probe import artifact_name, NAME, UPLOAD, verify_report
    job = successful(first["jobs"], "Focused authenticated APK recipient diagnostic",
                     {"Verify shared security inputs", "Run focused recipient diagnostic",
                      "Remove disposable security fixtures", NAME, UPLOAD})
    artifact = artifact_name(run["head_branch"])
    observed = artifact_for(catalog, artifact)
    payload, _ = authenticate_artifact(api, run, job, observed, artifact, UPLOAD)
    with TemporaryDirectory(prefix="nova107-recipient-") as tmp:
        path = Path(tmp) / "proof"
        receipt = evidence.read_archive(payload, observed, path)
        expected = verify_report(path, plan)
        require({k: v for k, v in receipt.items() if k != "files"} == expected,
                "Focused recipient proof differs from authenticated actual test reports")


def authorized_retry(api, run):
    if run["run_attempt"] > 1:
        earlier = dict(run, run_attempt=run["run_attempt"] - 1)
        attempts = {index: jobs(api, earlier, index) for index in range(1, run["run_attempt"])}
        name = evidence.job_name(int(os.environ["NOVAOS_SECURITY_SHARD"]))
        _, previous = evidence.latest_jobs(earlier, attempts)[name]
        require(previous["conclusion"] in evidence.RERUNNABLE, f"Only a failed shard can be rerun: {name}")


def authorized_companion_retry(api, run, mode):
    if run["run_attempt"] == 1:
        return
    name = COMPANION_JOBS[mode]
    earlier = dict(run, run_attempt=run["run_attempt"] - 1)
    attempts = {attempt: jobs(api, run, attempt) for attempt in range(1, run["run_attempt"])}
    original = evidence.original_attempt_jobs(earlier, attempts)
    for attempt in reversed(original):
        matching = [row for row in original[attempt]["jobs"] if row["name"] == name]
        if matching:
            previous, = matching
            allowed = evidence.RERUNNABLE | ({"skipped"} if mode == "focused_comparison" else set())
            require(previous["status"] == "completed" and previous["conclusion"] in allowed,
                    f"Only a failed or previously gated companion can be rerun: {name}")
            return
    raise ValueError(f"No first-attempt companion job exists: {name}")


def timings(job, step=None):
    row = job if step is None else next(row for row in job["steps"] if row["name"] == step)
    start = utc_timestamp(row["started_at"], "runtime start")
    end = utc_timestamp(row["completed_at"], "runtime completion")
    require(start <= end, "Runtime timestamps are in reverse order")
    return (end - start).total_seconds()


def aggregate(api, run, source, tree, first, catalog):
    current = run["run_attempt"]
    require(type(current) is int and 1 <= current <= 51, "Invalid current Actions attempt")
    attempts = {1: first}
    attempts.update({attempt: jobs(api, run, attempt) for attempt in range(2, current + 1)})
    attempts = evidence.original_attempt_jobs(run, attempts)
    require(all(row["name"] != PREPARE_JOB for attempt, page in attempts.items() if attempt > 1 for row in page["jobs"]),
            "Shared inputs must come from the original preparation job")
    branch = run["head_branch"]
    build = evidence.SECURITY_BUILDS[branch]
    focused = prerequisite(api, run, source, tree, build)
    plan, producer, pin = receive_prepare(api, run, source, tree, first, catalog)
    if build in (109, 111, 112, 113, 114):
        require_recipient_probe(api, run, first, catalog, plan)
    require(read_json(STAGE / OUT / "focused-preview.json") == focused,
            "The shared inputs used a different focused preview")
    latest = evidence.latest_jobs(run, attempts)
    witnesses = {evidence.artifact_name(index, attempt): job
                 for index in range(1, SHARDS + 1)
                 for attempt, job in (latest[evidence.job_name(index)],)}

    def download(artifact_id):
        observed, = [row for row in catalog["artifacts"] if row["id"] == artifact_id]
        name = observed["name"]
        return authenticate_artifact(api, run, witnesses[name], observed, name, evidence.SHARD_UPLOAD)[0]

    with TemporaryDirectory(prefix="novaos-security-") as temporary:
        scratch = Path(temporary)
        result = evidence.verify((STAGE / "plan.json").read_bytes(), plan, run, run["workflow_id"],
                                 branch, attempts, catalog, download, unpack=scratch)
        result["fixtures"] = full_proof(
            scratch / "complete", STAGE, {i: scratch / f"shard-{i}" for i in range(1, SHARDS + 1)}, plan)
    for row in result["shards"]:
        _, job = latest[evidence.job_name(row["shard"])]
        row["elapsed_seconds"] = timings(job)
        row["android_step_seconds"] = timings(job, "Run Android security shard")
    now = datetime.now(timezone.utc)
    start = utc_timestamp(producer["started_at"], "shared preparation job start")
    require(now >= start, "Aggregation time precedes preparation")
    result.update(schema=1, decision="PASS", attempt=current,
                  android_cases=sum(item["android_cases"] for item in result["shards"]),
                  focused_preview=focused, prepare={"job_id": pin.job, "attempt": pin.attempt,
                  "artifact_id": pin.artifact, "artifact_digest": row_digest(pin),
                  "elapsed_seconds": timings(producer)},
                  elapsed_seconds=(now - start).total_seconds(), build100_android_step_seconds=9331,
                  attempt_history=[{"attempt": attempt, "shards": [
                      {"name": job["name"], "job_id": job["id"], "conclusion": job["conclusion"]}
                      for job in page["jobs"] if job["name"] in {evidence.job_name(i) for i in range(1, SHARDS + 1)}
                  ]} for attempt, page in attempts.items()])
    if build in (102, 103, 104):
        android_floor, jvm_floor = {102: (1329, 806), 103: (1357, 836), 104: (1365, 847)}[build]
        require(result["android_cases"] >= android_floor and result["jvm_cases"] >= jvm_floor,
                f"Build {build} security suite fell below the required identity floor")
        result["scope_sha256"] = plan["scope_sha256"]
    if build == 106:
        require(result["android_cases"] >= 1452 and result["jvm_cases"] >= 927,
                "Build 106 security suite fell below the inherited and new identity floor")
        result.update(scope_sha256=plan["scope_sha256"], product_source=plan["product_source"],
                      product_tree=plan["product_tree"])
    if build == 109:
        require(result["android_cases"] >= 1537 and result["jvm_cases"] >= 998,
                "Build 109 fell below the independently retained V22 identity floor")
        result.update({key: plan[key] for key in ("scope_sha256", "product_source", "product_tree",
                                                "model_admission_sha256", "required_inventory_sha256",
                                                "runtime_aar_sha256", "model_package_receipt_sha256")})
    if build == 114:
        require(result["android_cases"] == 1743 and result["jvm_cases"] == 1404,
                "Build 114 exact 3147-case certified coverage mismatch")
        result.update({key: plan[key] for key in ("scope_sha256", "product_source", "product_tree",
                                                "model_admission_sha256", "required_inventory_sha256",
                                                "runtime_aar_sha256", "model_package_receipt_sha256",
                                                "build114_inventory_sha256", "build114_partition_sha256", "qualification_pin_sha256")})
    if build == 113:
        require(result["android_cases"] == 1735 and result["jvm_cases"] == 1362,
                "Build 113 exact 3097-case certified coverage mismatch")
        result.update({key: plan[key] for key in ("scope_sha256", "product_source", "product_tree",
                                                "model_admission_sha256", "required_inventory_sha256",
                                                "runtime_aar_sha256", "model_package_receipt_sha256",
                                                "build112_inventory_sha256", "qualification_pin_sha256")})
    if build == 112:
        require(result["android_cases"] == 1729 and result["jvm_cases"] == 1346,
                "Build 112 exact 3075-case certified coverage mismatch")
        result.update({key: plan[key] for key in ("scope_sha256", "product_source", "product_tree",
                                                "model_admission_sha256", "required_inventory_sha256",
                                                "runtime_aar_sha256", "model_package_receipt_sha256",
                                                "build111_inventory_sha256", "qualification_pin_sha256")})
    if build == 111:
        require(result["android_cases"] == 1710 and result["jvm_cases"] == 1291,
                "Build 111 exact 3001-case certified coverage mismatch")
        result.update({key: plan[key] for key in ("scope_sha256", "product_source", "product_tree",
                                                "model_admission_sha256", "required_inventory_sha256",
                                                "runtime_aar_sha256", "model_package_receipt_sha256",
                                                "build110_inventory_sha256", "qualification_pin_sha256")})
    SUMMARY.mkdir()
    write_json(SUMMARY / "receipt.json", result)
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a") as summary:
        summary.write(f"## Android 17 security\n\n{result['android_cases']} Android cases and "
                      f"{result['jvm_cases']} JVM cases passed.\n\n"
                      f"Shared preparation through aggregation took {result['elapsed_seconds'] / 60:.1f} minutes.\n\n"
                      "| Shard | Run attempt | Job minutes | Android step minutes |\n"
                      "| --- | --- | --- | --- |\n")
        for row in result["shards"]:
            summary.write(f"| {row['shard']} | {row['attempt']} | {row['elapsed_seconds'] / 60:.1f} | "
                          f"{row['android_step_seconds'] / 60:.1f} |\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("preview", "shard", "aggregate", *COMPANION_JOBS))
    mode = parser.parse_args().mode
    api = GitHub(os.environ.pop("GH_TOKEN", ""))
    source, tree, run_text = context("prepare" if mode == "preview" else mode, collector_bootstrap=True)
    branch = os.environ["GITHUB_REF"].removeprefix("refs/heads/")
    build = evidence.SECURITY_BUILDS[branch]
    run = owner_run(api, int(run_text), source, tree, branch, evidence.WORKFLOW_PATH, completed=False)
    if build in (106, 109, 111, 112, 113, 114):
        require(owner(run.get("actor")) and owner(run.get("triggering_actor")),
                "Build 106/109/111 certification and failed-stage recovery require the authenticated owner")
    if build in (111, 112, 113, 114):
        require(mode in ("preview", "shard", "aggregate"), "Legacy companion mode may not run in Build 111")
    if mode == "preview":
        OUT.mkdir(parents=True, exist_ok=True)
        write_json(OUT / "focused-preview.json", prerequisite(api, run, source, tree, build))
        if build in (109, 111, 112, 113, 114):
            context("prepare")  # Full local receipt gate after external authentication.
        return
    require(type(run["run_attempt"]) is int and 1 <= run["run_attempt"] <= 51, "Invalid Actions attempt")
    first = jobs(api, run, 1)
    catalog = pages(api, f"actions/runs/{run['id']}/artifacts", "artifacts")
    if mode == "aggregate":
        aggregate(api, run, source, tree, first, catalog)
    else:
        if mode == "shard":
            authorized_retry(api, run)
        else:
            authorized_companion_retry(api, run, mode)
        plan, _, _ = receive_prepare(api, run, source, tree, first, catalog)
        if build in (109, 111, 112, 113, 114) and os.environ["GITHUB_JOB"] == "shard":
            require_recipient_probe(api, run, first, catalog, plan)
        materialize_prepare(STAGE)
        if build in (109, 111, 112, 113, 114):
            context(mode)  # Full local receipt gate after authenticated materialization.


if __name__ == "__main__":
    main()

