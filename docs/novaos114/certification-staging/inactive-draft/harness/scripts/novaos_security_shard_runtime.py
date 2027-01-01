"""Qualify shared Android 17 inputs and retain original shard results."""

import argparse
from hashlib import sha256
from importlib.util import module_from_spec, spec_from_file_location
import json
import os
from pathlib import Path
import re
from shutil import copy2, copytree
import subprocess
import sys

from build99_tor_origin import PATHS as TOR_ORIGINS, PRIVATE_APPS, PRIVATE_APP_RESULT, REFUSALS
from build99_tor_origin import validate as validate_origin, validate_private_apps_result
from novaos_build100_evidence import unique_receipt_object
from novaos_security_shards import REPO, baseline, build_plan, expand, required_regressions
from novaos_security_shard_evidence import BINDINGS, SECURITY_BUILDS
from novaos_build106_scope import required_cases as build106_cases, scope_pin as build106_scope_pin
from verify_android17_media_environment import validate as validate_media
from verify_build99_arm64_runtime import install as install_apk, uninstall_debug_packages
from verify_novaos99_full_evidence import (
    BACKUP_CASES, GUARDIAN_REPORTS, LAUNCHER_CASES, PACKAGE, TOR_CLASS, VPN_CLASSES,
    TOR_CONTROL_CASES, exact_cases, passed_one, require, same_text, sha256_file, verify, xml_cases,
)
from verify_release1711_gate import restart_cases

BUILD = Path("app/build")
OUT = BUILD / "full99"
APP = BUILD / "outputs/apk/debug/app-debug.apk"
TEST = BUILD / "outputs/apk/androidTest/debug/app-debug-androidTest.apk"
JVM = BUILD / "test-results/testDebugUnitTest"
MODEL = BUILD / "generated/evidence179Assets/tessdata/eng.traineddata"
APK_INPUTS = (APP, TEST, APP.with_name("output-metadata.json"), TEST.with_name("output-metadata.json"))
# The Build 109/111 clean-source gates reject all untracked checkout files.
# Keep transient authenticated evidence under the already ignored build root.
EVIDENCE_ROOT = BUILD if SECURITY_BUILDS.get(os.environ.get("GITHUB_REF", "").removeprefix("refs/heads/")) in (109, 111, 112, 113, 114) else Path(".")
STAGE = EVIDENCE_ROOT / "security-inputs"
SHARD_EVIDENCE = EVIDENCE_ROOT / "security-shard-evidence"
SUMMARY = EVIDENCE_ROOT / "security-aggregate"
BOM = ("org.jetbrains.kotlin", "kotlin-gradle-plugins-bom", "2.3.10")
BOM_FILES = {
    "kotlin-gradle-plugins-bom-2.3.10.pom": (
        4606, "2a4f7b44a3d0ac7aec7dbf5b1aa88db938bf542f7351561fb1d3b5cf81b60d05"),
    "kotlin-gradle-plugins-bom-2.3.10.module": (
        6699, "d160b79c8e5d7eceffb906d8c7446150edc9f1b43c657ca505caaf1ff502cee9"),
}
BOM_PATH = Path(*BOM[0].split("."), *BOM[1:])
BOM_PINS = {BOM_PATH / name: digest for name, (_, digest) in BOM_FILES.items()}
SDK_FILES = (
    "platforms/android-37.1/android.jar", "platforms/android-37.1/source.properties",
    "build-tools/36.0.0/aapt2", "build-tools/36.0.0/apksigner",
    "build-tools/36.0.0/d8", "build-tools/36.0.0/lib/d8.jar", "build-tools/36.0.0/zipalign",
    "platform-tools/adb", "platform-tools/source.properties",
    "emulator/emulator", "emulator/source.properties",
)
SDK_IMAGE = "system-images/android-37.0/google_apis/x86_64"
PREPARE_REPORTS = (
    "android17-sdk-source.properties", "android17-sdk.json", "android-release.txt",
    "build-fingerprint.txt", "sdk.txt", "storage-before.json", "storage-after.json",
    "media-before.json", "media-after.json", "runtime-exit-status.txt", "debug-inputs.sha256",
    "debug-package.txt", "debug-apk-badging.txt", "debug-alignment.txt", "ocr-distribution.json",
    "tor-distribution.json", "host-security.txt", "gradle-build.txt", "source-sha.txt", "source-tree.txt",
    "focused-preview.json", "discovery.txt", "toolchain.json",
)
SHARD_REPORTS = (
    "android-release.txt", "build-fingerprint.txt", "sdk.txt", "media-before.json",
    "media-after.json", "storage-before.json", "storage-before-broad.json", "storage-after.json",
    "runtime-exit-status.txt", "fixture-cleanup-status.txt", "broad-batches.txt", "toolchain-proof.json",
)
OTHER_REPORTS = (
    "hidden-space/routes", "hidden-vpn1762", "evidence179", "acceptance-diagnostics",
    "home2-evidence/guardian-notification-pipeline-93", "home2-evidence/guardian-fold-notification",
    "home2-evidence/launcher-process-70", "home2-evidence/backup-restart62",
)


def read_json(path):
    return json.loads(path.read_text(), object_pairs_hook=unique_receipt_object)


def write_json(path, data):
    with path.open("x") as output:
        json.dump(data, output, indent=2, sort_keys=True)
        output.write("\n")


def context(mode, *, collector_bootstrap=False):
    command = ["bash", "scripts/verify_novaos_security_context.sh", mode]
    if collector_bootstrap and SECURITY_BUILDS[os.environ["GITHUB_REF"].removeprefix("refs/heads/")] in (109, 111, 112, 113, 114):
        command.append("collector-bootstrap")
    # Context guards can emit JSON receipts; stdout is reserved for the
    # machine-readable fixture selector and APK identities. Keep audit output in logs.
    subprocess.run(command, check=True, stdout=sys.stderr)
    if SECURITY_BUILDS[os.environ["GITHUB_REF"].removeprefix("refs/heads/")] in (102, 103, 104, 106, 109, 111, 112, 113, 114):
        tree = subprocess.check_output(["git", "rev-parse", "HEAD^{tree}"], text=True).strip()
    else:
        tree = os.environ["NOVAOS_BUILD101_TREE"]
    return os.environ["GITHUB_SHA"], tree, os.environ["GITHUB_RUN_ID"]


def compose_seed():
    source = REPO / ".github/scripts/prepare_build100_compose_seed.py"
    spec = spec_from_file_location("compose_seed", source)
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def verify_compose_seed(stage):
    compose_seed().verify(stage, BOM_PINS)


def initialize_compose_seed():
    compose_seed().main("verify", extra_pins=BOM_PINS, extra_coordinates=(BOM,), use_central_mirror=True)


def prepare_compose():
    module = compose_seed()
    stage = Path(os.environ["RUNNER_TEMP"]) / "novaos100-compose-seed"
    stage.mkdir(mode=0o700)
    files = {module.RELATIVE / name: (module.SIZES[name], digest) for name, digest in module.PINS.items()}
    files.update({BOM_PATH / name: spec for name, spec in BOM_FILES.items()})
    for relative, (size, digest) in files.items():
        target = stage / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        for origin in ("https://repo.maven.apache.org/maven2",
                       "https://maven-central.storage-download.googleapis.com/maven2"):
            result = subprocess.run([
                "curl", "--fail", "--show-error", "--silent", "--proto", "=https", "--max-time", "60",
                "--max-filesize", str(size), "--output", str(target), f"{origin}/{relative.as_posix()}",
            ])
            if result.returncode == 0 and target.stat().st_size == size and sha256_file(target) == digest:
                break
        else:
            raise ValueError(f"Could not materialize pinned Gradle dependency {relative}")
    initialize_compose_seed()


def inventory_digest(root, files):
    require(files, "Empty toolchain file inventory")
    return {name: sha256_file(root / name) for name in sorted(files)}


def toolchain():
    sdk = Path(os.environ["ANDROID_HOME"])
    image = sdk / SDK_IMAGE
    image_files = [path.relative_to(sdk).as_posix() for path in image.rglob("*") if path.is_file()]
    require(f"{SDK_IMAGE}/system.img" in image_files, "Missing reviewed Android 17 image")
    # Compiled inputs and emulator binaries are compared byte-for-byte on every shard.
    runtime = [
        path.relative_to(sdk).as_posix()
        for path in (sdk / "emulator").rglob("*")
        if path.is_file() and path.name != "package.xml"
    ]
    jdk = Path(os.environ["JAVA_HOME"])
    return {"schema": 1, "sdk": inventory_digest(sdk, sorted(set(SDK_FILES) | set(image_files) | set(runtime))),
            "jdk": inventory_digest(jdk, ("release", "bin/java", "lib/modules")),
            "gradle": inventory_digest(REPO, ("gradlew", "gradle/wrapper/gradle-wrapper.jar",
                                              "gradle/wrapper/gradle-wrapper.properties", "gradle/libs.versions.toml"))}


def acquire_apks():
    uninstall_debug_packages()
    package = f"{PACKAGE}.hiddenprototype"
    return install_apk(APP, package), install_apk(TEST, f"{package}.test")


def artifact_manifest(directory):
    return {name.relative_to(directory).as_posix(): sha256_file(name)
            for name in sorted(directory.rglob("*")) if name.is_file() and name != directory / "receipt.json"}


def copy_proof(path, root):
    destination = root / path
    if path.is_dir():
        copytree(path, destination, dirs_exist_ok=True)
    else:
        destination.parent.mkdir(parents=True, exist_ok=True)
        copy2(path, destination)


def verify_apk_metadata(root):
    for apk, package in ((APP, f"{PACKAGE}.hiddenprototype"), (TEST, f"{PACKAGE}.hiddenprototype.test")):
        metadata = read_json(root / apk.with_name("output-metadata.json"))
        require(metadata.get("applicationId") == package, "Wrong shared APK package identity")
        elements = metadata["elements"]
        require(len(elements) == 1 and elements[0].get("outputFile") == apk.name
                and elements[0].get("filters") == [], "Shared input must have one unfiltered APK per variant")


# Build 103 security run 49024552715, attempt 2. SHA-256 of the sorted, LF-terminated
# identities reconstructed from its PASS receipt and authenticated shared plan.
# receipt 11869bcf83a96fb899182d22d4a51480292b481749d52439876bbe7d2929ca2b
# plan    f84e37f933c6d36ff14e989695195156324a162f343c0a2663bd6da3213140dd
BUILD103_CASES = {
    "android": (1357, "a4f6f90daf40824298a2a77e6d618e7fd93049bb3e7a62afc335b33a0728d37e"),
    "jvm": (836, "519bb6dd963056094e47cb850bface6963a30d57d9eb0f6581e9873b05f8fcbf"),
}


def verify_build103_cases(regressions, additions):
    history = baseline()
    for platform, (count, digest) in BUILD103_CASES.items():
        prior = set(history[platform]).union(regressions[platform])
        encoded = ("\n".join(sorted(prior)) + "\n").encode()
        require(len(prior) == count and sha256(encoded).hexdigest() == digest,
                f"Changed Build 103 {platform} case identities")
        require(not prior.intersection(additions[platform]),
                f"Build 104 {platform} cases must add new coverage")


def plan_directory(root, source, tree, run):
    build = SECURITY_BUILDS[os.environ["GITHUB_REF"].removeprefix("refs/heads/")]
    regressions = required_regressions()
    for version in range(102, min(build, 104) + 1):
        wave_b = required_regressions(REPO / f"docs/novaos2/review/build{version}-security-regressions.json")
        if version == 104:
            verify_build103_cases(regressions, wave_b)
        regressions = {platform: cases + wave_b[platform] for platform, cases in regressions.items()}
    if build in (106, 109, 111, 112, 113, 114):
        regressions = build106_cases(regressions)
    if build in (109, 111, 112, 113, 114):
        from novaos_build109_coverage import required_inventory, migrate_jvm
        android, jvm, _ = required_inventory()
        from novaos107_qualified_preview_metadata import CASES, JVM_CASES
        # Preserve the immutable historical pin and require all already-reviewed
        # V23 focused cases and later camera/notification tests in fresh discovery.
        package = "uk.co.traynor.privategallery."
        v23_android = CASES | {
            package + "core.camera.VaultCaptureAccessTest#primaryMismatchedExistingCaptureKeepsAuthenticatedJournal",
            package + "core.guardian.GuardianNotificationRetention107Test#onlyTextOnlyAndroidPayloadSupportsOriginalDismissal",
        }
        v23_jvm = JVM_CASES | {
            package + "core.camera.CaptureCallbackGateTest#staleAndDuplicateEventsCannotRetireNewCapture",
            package + "core.camera.CaptureCallbackGateTest#oneFinalizeWinner",
            package + "core.guardian.GuardianNotificationRetentionPolicyTest#onlyPlainTextEnvelopeCanBeDismissed",
            package + "core.guardian.GuardianNotificationRetentionPolicyTest#captionNeverProvesMediaRetention",
        }
        # Exact additional 109 cases authenticated before this plan. Retain each
        # original prior identity and fixture and require every qualifying new case.
        qualification = read_json(root / OUT / "focused-preview.json")
        require(qualification.get("full_security_prerequisite_satisfied") is True,
                f"Missing authenticated exact Build{build} prerequisite")
        if build in (113, 114):
            # 113/114 authenticated qualification has exact model-equipped
            # Android lanes (177 or 188 cases), three isolated risk diagnostics, and a
            # source-bound compiler/JVM step. Do not invent named JVM results
            # from that step. Full named JVM identities are independently
            # required by compiled discovery plus the pinned old/new inventory.
            require(len(set(qualification["focused"]["android_cases"])) == (188 if build == 114 else 177)
                    and len(set(qualification["risk"]["android_cases"])) == 3
                    and qualification["development"]["focused_jvm_step"] == "success",
                    f"Incomplete authenticated Build{build} qualification")
            v23_android |= set(qualification["focused"]["android_cases"]) | set(qualification["risk"]["android_cases"])
        else:
            additional = "v4" if build == 109 else "development"
            v23_android |= set(qualification[additional]["android_cases"]) | set(qualification["focused"]["android_cases"])
            v23_jvm |= set(qualification["focused"]["jvm_cases"])
        v23_android |= {package + "launcher.RemoteMessageWizard108UiTest#protectedRemoteHistoryRequiresSeparateConsentAndNeverQueuesExcludedRows"}
        if build in (111, 112, 113, 114):
            # Exact pinned delta in addition to all previous independently retained
            # test identities and freshly authenticated focused qualification cases.
            from novaos_build111_coverage import RECORD, PIN, digest, load
            raw = RECORD.read_bytes()
            require(digest(raw) == PIN, "Build111 prior coverage record changed")
            retained = load(raw)
            v23_android |= set(retained["new_android"]) | set(retained["retained110_android"])
            v23_jvm |= set(retained["new_jvm"]) | set(retained["retained110_jvm"])
        if build in (112, 113, 114):
            from novaos_build112_coverage import RECORD, PIN, digest, load
            raw=RECORD.read_bytes()
            require(digest(raw)==PIN,"Build112 retained coverage record changed")
            retained112=load(raw)
            v23_android |= set(retained112["new_android"])
            v23_jvm |= set(retained112["new_jvm"])
        if build in (113, 114):
            from novaos_build113_coverage import RECORD, PIN, digest, load
            raw=RECORD.read_bytes()
            require(digest(raw)==PIN,"Build113 retained coverage record changed")
            retained113=load(raw)
            v23_android |= set(retained113["new_android"]) | set(retained113["candidate_focused_android"])
            v23_jvm |= set(retained113["new_jvm"])
        if build == 114:
            from novaos_build114_coverage import RECORD, PIN, digest, load
            raw=RECORD.read_bytes()
            require(digest(raw)==PIN,"Build114 retained coverage record changed")
            retained114=load(raw)
            v23_android |= set(retained114["new_android"]) | set(retained114["candidate_focused_android"])
            v23_jvm |= set(retained114["new_jvm"])
        history = baseline()
        regressions = {"android": sorted((set(regressions["android"]) | set(android) | v23_android) - set(history["android"])),
                       "jvm": sorted((migrate_jvm(regressions["jvm"]) | jvm | v23_jvm) - set(history["jvm"]))}
    plan = build_plan(root / OUT / "discovery.txt", root / JVM, root / APP, root / TEST,
                      root / OUT / "toolchain.json", source, tree, run, required_cases=regressions)
    if build in (102, 103, 104):
        scope = REPO / f"docs/novaos2/review/build{build}-protected-scope.json"
        plan["scope_sha256"] = sha256_file(scope)
        focus = read_json(root / OUT / "focused-preview.json")
        require(focus["protected_scope"] == {"sha256": plan["scope_sha256"], "source": source, "tree": tree},
                f"Build {build} shard plan has a different protected-scope pin")
    if build == 106:
        scope = build106_scope_pin(REPO, source, tree)
        require(read_json(root / OUT / "focused-preview.json")["protected_scope"] == scope,
                "Build 106 shard plan has a different protected-scope pin")
        plan["scope_sha256"] = scope["sha256"]
        plan["product_source"] = scope["product_source"]
        plan["product_tree"] = scope["product_tree"]
    if build in (109, 111, 112, 113, 114):
        from novaos_build109_coverage import verify_candidate as verify109
        if build == 114:
            from novaos_build114_scope import scope_pin
        elif build == 113:
            from novaos_build113_scope import scope_pin
        elif build == 112:
            from novaos_build112_scope import scope_pin
        elif build == 111:
            from novaos_build111_scope import scope_pin
        else:
            from novaos_build109_scope import scope_pin
        scope = scope_pin(REPO, source, tree,
                          authenticated_preview=root / OUT / "focused-preview.json")
        # The 109 verifier independently proves coverage of 107/108, while the
        # exact 111 verifier additionally checks full 109 +31 fixture continuity.
        verify109(json.dumps(plan).encode(), source, tree, int(run))
        from novaos_build107_package_receipt import from_reviewed_checkout
        receipt = root / OUT / "photo-package-verification.json"
        from_reviewed_checkout(REPO, root / APP, receipt, scope)
        plan.update(scope_sha256=scope["sha256"], product_source=scope["product_source"],
                    product_tree=scope["product_tree"], model_admission_sha256=scope["model_admission_sha256"],
                    required_inventory_sha256=scope["required_inventory_sha256"],
                    runtime_aar_sha256=scope["runtime_aar_sha256"],
                    model_package_receipt_sha256=sha256_file(receipt))
        if build == 111:
            from novaos_build111_coverage import verify_candidate as verify111
            plan.update(build110_inventory_sha256=scope["build110_inventory_sha256"],
                        qualification_pin_sha256=scope["qualification_pin_sha256"])
            # Bind frozen product and exact reviewed pins before testing the
            # fresh discovery plan's identities and independent fixture layout.
            verify111(json.dumps(plan).encode(), source, tree, int(run))
        if build == 112:
            from novaos_build112_coverage import verify_candidate as verify112
            plan.update(build111_inventory_sha256=scope["build111_inventory_sha256"], qualification_pin_sha256=scope["qualification_pin_sha256"])
            verify112(json.dumps(plan).encode(),source,tree,int(run))
        if build == 113:
            from novaos_build113_coverage import verify_candidate as verify113
            plan.update(build112_inventory_sha256=scope["build112_inventory_sha256"],
                        qualification_pin_sha256=scope["qualification_pin_sha256"])
            verify113(json.dumps(plan).encode(),source,tree,int(run))
        if build == 114:
            from novaos_build114_coverage import verify_candidate as verify114
            plan.update(build114_inventory_sha256=scope["build114_inventory_sha256"],
                        build114_partition_sha256=scope["build114_partition_sha256"],
                        qualification_pin_sha256=scope["qualification_pin_sha256"])
            verify114(json.dumps(plan).encode(),source,tree,int(run))
    return plan


def retain_prepare(source, tree, run):
    same_text(OUT / "runtime-exit-status.txt", "0")
    verify_apk_metadata(Path("."))
    plan = plan_directory(Path("."), source, tree, run)
    verify_input_hashes(Path("."), plan)
    STAGE.mkdir()
    reports = PREPARE_REPORTS
    if SECURITY_BUILDS[os.environ["GITHUB_REF"].removeprefix("refs/heads/")] in (109, 111, 112, 113, 114):
        reports += ("photo-package-verification.json", "connected-test-classes.zip", "connected-class-roots.txt")
    for path in (*APK_INPUTS, JVM, MODEL, *[OUT / filename for filename in reports], OUT / "arm64"):
        copy_proof(path, STAGE)
    compose = Path(os.environ["RUNNER_TEMP"]) / "novaos100-compose-seed"
    verify_compose_seed(compose)
    copytree(compose, STAGE / compose.name)
    write_json(STAGE / "plan.json", plan)
    write_json(STAGE / "receipt.json", {"schema": 1, "decision": "PASS", "attempt": 1,
              **{key: plan[key] for key in BINDINGS}, "files": artifact_manifest(STAGE)})


def verify_input_hashes(root, plan):
    same_text(root / OUT / "debug-inputs.sha256",
              f"{plan['app_sha256']}  {APP}\n{plan['instrumentation_sha256']}  {TEST}")


def materialize_prepare(root):
    verify_apk_metadata(root)
    inputs = (*APK_INPUTS, MODEL, OUT / "debug-inputs.sha256", OUT / "toolchain.json")
    if SECURITY_BUILDS[os.environ["GITHUB_REF"].removeprefix("refs/heads/")] in (109, 111, 112, 113, 114):
        # receive_prepare independently authenticated the staged prerequisite and
        # checked its exact scope; downstream shard gates consume this same receipt.
        inputs += (OUT / "focused-preview.json",)
        from novaos107_connected_classes import ARCHIVE, restore
        restore(root / ARCHIVE)
    for path in inputs:
        require(not path.exists(), "Shared input would overwrite an existing file")
        path.parent.mkdir(parents=True, exist_ok=True)
        copy2(root / path, path)
    compose = Path(os.environ["RUNNER_TEMP"]) / "novaos100-compose-seed"
    copytree(root / compose.name, compose)
    initialize_compose_seed()
    subprocess.run(["sha256sum", "--check", OUT / "debug-inputs.sha256"], check=True)


def shard_work(plan, shard):
    require(1 <= shard <= 8, "Invalid shard number")
    return plan["shards"][shard - 1]["work"]


def select(plan, shard):
    work = shard_work(plan, shard)
    fixtures = [task["fixture"] for task in work if task["fixture"]]
    require(len(fixtures) <= 1, "One dedicated fixture per disposable runner")
    (OUT / "broad-batches.txt").write_text("".join(
        f"{selection}\n" for task in work for selection in task["selections"]))
    print(fixtures[0] if fixtures else "")


def expect_storage(path, source, budget):
    result = read_json(path)
    require(result["source"] == source and result["sdk"] == "37" and result["avd"] == "build101-security"
            and result["budget_required"] is budget and result["guest_df"]["exit"] == 0
            and "budget_error" not in result and "capture_failed" not in result, "Invalid CI storage evidence")
    if budget:
        from ci_emulator_storage import require_budget
        require_budget(result["guest_total_bytes"], result["guest_available_bytes"], result["host_available_bytes"])


def verify_shard_reports(root, shared, plan, shard):
    out = root / OUT
    for filename in ("sdk.txt", "android-release.txt", "build-fingerprint.txt"):
        same_text(out / filename, (shared / OUT / filename).read_text().strip())
    for phase in ("before", "after"):
        validate_media(read_json(out / f"media-{phase}.json"), plan["source"])
    for stage, budget in (("before", True), ("before-broad", True), ("after", False)):
        expect_storage(out / f"storage-{stage}.json", plan["source"], budget)
    same_text(out / "runtime-exit-status.txt", "0")
    same_text(out / "fixture-cleanup-status.txt", "0")
    require(read_json(out / "toolchain-proof.json") == {"sha256": plan["toolchain_sha256"], "decision": "PASS"},
            "Missing verified shard toolchain evidence")
    work = shard_work(plan, shard)
    classes = {}
    for task in work:
        for case in task["cases"]:
            classes.setdefault(case.split("#", 1)[0], set()).add(case)
    selections = [selection for task in work for selection in task["selections"]]
    require((out / "broad-batches.txt").read_text().splitlines() == selections,
            "Executed broad selections differ from the plan")
    results = out / "broad-results"
    require({child.name for child in results.iterdir()} == {f"batch-{i}" for i in range(1, len(selections) + 1)},
            "Unexpected broad batch directory")
    verified = set()
    origin_receipts = set()
    for i, selection in enumerate(selections, 1):
        batch = results / f"batch-{i}"
        same_text(batch / "gradle-status.txt", "0")
        cases = xml_cases(batch)
        exact_cases(cases, expand(selection, classes), "Exact shard batch")
        origin = batch / "origin-receipt.json"
        if origin.exists():
            require(selection in TOR_ORIGINS and selection not in origin_receipts,
                    "Unexpected or duplicate Tor origin evidence")
            validate_origin(read_json(origin), selection)
            if selection == PRIVATE_APPS:
                validate_private_apps_result(batch / PRIVATE_APP_RESULT)
            origin_receipts.add(selection)
        if any(case.endswith("HiddenTorBootstrapTest#packagedTorBootstrapsInPrivateProcessAndStopsWhenReleased")
               for case in cases & TOR_CONTROL_CASES):
            logs = "\n".join(log.read_text() for log in batch.rglob("logcat-*HiddenTorBootstrapTest-*.txt"))
            require("phase=subscribed" in logs and "readerAlive=false" in logs and "readerAlive=true" not in logs,
                    "Missing Tor control observer lifecycle")
        verified.update(cases)
    exact_cases(origin_receipts, set(selections) & set(TOR_ORIGINS), "Shard Tor origin receipts")
    for task in work:
        expected = set(task["cases"]) - verified
        fixture = task["fixture"]
        if fixture == "native-routes":
            routes = root / BUILD / "hidden-space/routes"
            same_text(routes / "source-sha.txt", plan["source"])
            same_text(routes / "apk-sha256.txt", f"{plan['app_sha256']}  {APP}")
            cases = set()
            for name, group in (("vpn", VPN_CLASSES), ("tor", (TOR_CLASS,))):
                observed = xml_cases(routes / name)
                exact_cases(observed, {case for case in expected if case.split("#", 1)[0] in group},
                            f"Exact native {name} cases")
                require((routes / f"{name}-packet-result.txt").read_text().startswith("PASS:"),
                        f"Missing observed native {name} routing")
                cases.update(observed)
            publication = read_json(out / "tor-publication.json")
            require(publication["ready"] is True and publication["outstanding_uploads"] == 0
                    and publication["failures"] == 0 and publication["directories"] >= 2
                    and REFUSALS | set(TOR_ORIGINS) <= verified, "Incomplete native Tor fixture evidence")
        elif fixture == "evidence-locker":
            route = root / BUILD / "evidence179"
            same_text(route / "source-sha.txt", plan["source"])
            cases = xml_cases(route / "android-results")
            proof = read_json(route / "route-proof.json")
            require(proof["source_sha"] == plan["source"] and proof["decision"] == "PASS"
                    and proof["original_exit_status"] == 0 and proof["android_cases"] == len(cases),
                    "Missing exact Evidence Locker owned route proof")
        elif fixture == "sms-role":
            from novaos_security_sms_role import verify_sms_role
            cases = verify_sms_role(out / "sms-role")
        elif fixture == "guardian":
            cases = set()
            for name, folder in GUARDIAN_REPORTS.items():
                result = xml_cases(root / BUILD / "home2-evidence" / folder / "reports")
                require(len(result) == 1 and all(case.startswith(name + "#") for case in result),
                        "Missing Guardian replacement checkpoint")
                cases.update(result)
        elif fixture == "process-restarts":
            process = root / BUILD / "home2-evidence"
            launcher = process / "launcher-process-70"
            receipt = dict(line.split("=", 1) for line in (launcher / "receipt.txt").read_text().splitlines())
            require(receipt["source"] == plan["source"] and receipt["api"] == "37" and receipt["result"] == "PASS"
                    and receipt["old_pid"].isdigit() and receipt["new_pid"].isdigit()
                    and receipt["old_pid"] != receipt["new_pid"], "Missing two-process launcher proof")
            for phase in ("seed", "verify"):
                passed_one(launcher / f"{phase}.txt")
            diagnostics = root / BUILD / "acceptance-diagnostics" / "hidden-browser-preflight"
            for phase in ("process-seed", "process-verify", "camera-process-seed", "camera-process-verify"):
                passed_one(diagnostics / f"{phase}.txt")
            backup = {p.name: p.read_bytes() for p in (process / "backup-restart62").iterdir()}
            require(restart_cases(backup, plan["source"]) == 8, "Incomplete shard process proof")
            cases = BACKUP_CASES | LAUNCHER_CASES
        else:
            cases = set()
        exact_cases(cases, expected, "Exact shard dedicated fixture cases")
        verified.update(cases)
    exact_cases(verified, {case for task in work for case in task["cases"]}, "Exact shard inventory")
    return verified


def retain_shard(shared, plan, shard, attempt):
    actual = verify_shard_reports(Path("."), shared, plan, shard)
    SHARD_EVIDENCE.mkdir()
    for path in (*[OUT / name for name in SHARD_REPORTS], OUT / "broad-results",
                 OUT / "tor-publication.json", OUT / "broad-vpn-observations", OUT / "sms-role",
                 *[BUILD / name for name in OTHER_REPORTS]):
        if path.exists():
            copy_proof(path, SHARD_EVIDENCE)
    write_json(SHARD_EVIDENCE / "receipt.json", {
        "schema": 1, "decision": "PASS", "shard": shard, "attempt": attempt,
        **{key: plan[key] for key in BINDINGS}, "plan_sha256": sha256_file(shared / "plan.json"),
        "android_cases": sorted(actual), "files": artifact_manifest(SHARD_EVIDENCE),
    })


def full_proof(staging, shared, shards, plan):
    copytree(shared / BUILD, staging / BUILD)
    for shard, archive in sorted(shards.items()):
        verify_shard_reports(archive, shared, plan, shard)
        out = archive / OUT
        for directory in sorted((out / "broad-results").iterdir()):
            copytree(directory, staging / OUT / "broad-results" / f"batch-{shard}-{directory.name[6:]}")
        work = shard_work(plan, shard)
        for task in work:
            fixture = task["fixture"]
            if fixture == "native-routes":
                copy2(out / "tor-publication.json", staging / OUT)
                copytree(archive / BUILD / "hidden-space", staging / BUILD / "hidden-space")
            elif fixture == "evidence-locker":
                copytree(archive / BUILD / "evidence179", staging / BUILD / "evidence179")
            elif fixture == "process-restarts":
                copytree(archive / BUILD / "acceptance-diagnostics/hidden-browser-preflight",
                         staging / BUILD / "acceptance-diagnostics/hidden-browser-preflight")
                for folder in ("launcher-process-70", "backup-restart62"):
                    copytree(archive / BUILD / "home2-evidence" / folder,
                             staging / BUILD / "home2-evidence" / folder)
            elif fixture == "sms-role":
                copytree(out / "sms-role", staging / OUT / "sms-role")
            elif fixture == "guardian":
                for folder in GUARDIAN_REPORTS.values():
                    copytree(archive / BUILD / "home2-evidence" / folder,
                             staging / BUILD / "home2-evidence" / folder)
    # Use the unmodified Build 100 verifier in its original relative-path layout.
    previous = Path.cwd()
    try:
        os.chdir(staging)
        verify(BUILD, plan["source"], plan["tree"], whats_up_build100=True,
               sms_role=(OUT / "sms-role").is_dir())
        proof = read_json(OUT / "receipt.json")
    finally:
        os.chdir(previous)
    return {key: proof[key] for key in (
        "api_level", "broad_cases", "tor_origin_completed_gets", "tor_refusal_cases",
        "tor_aar_sha256", "arm64_libtor_sha256", "arm64_runtime_receipt_sha256", "tor_provenance_sha256",
        "backup_restart_boundaries", "owned_route_cases", "guardian_checkpoints",
    )}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("compose", "capture-toolchain", "verify-toolchain",
                                                "retain-prepare", "install", "select", "retain-shard"))
    args = parser.parse_args()
    prepare = args.operation in ("compose", "capture-toolchain", "retain-prepare")
    if args.operation in ("install", "verify-toolchain"):
        mode = os.environ["GITHUB_JOB"]
        if mode == "recipient_probe":
            mode = "shard"
        require(mode in {"prepare", "shard", "final_four", "focused_api37", "focused_comparison"},
                "Unexpected shared APK or toolchain consumer")
    else:
        mode = "prepare" if prepare else "shard"
    source, tree, run = context(mode)
    if args.operation == "compose":
        prepare_compose()
    elif args.operation == "capture-toolchain":
        OUT.mkdir(parents=True, exist_ok=True)
        write_json(OUT / "toolchain.json", toolchain())
    elif args.operation == "verify-toolchain":
        require(read_json(OUT / "toolchain.json") == toolchain(), "Android shard toolchain differs from shared build")
        path = OUT / "toolchain-proof.json"
        proof = {"sha256": sha256_file(OUT / "toolchain.json"), "decision": "PASS"}
        if path.exists():
            require(read_json(path) == proof, "Existing toolchain evidence differs from the shared build")
        else:
            write_json(path, proof)
    elif args.operation == "retain-prepare":
        retain_prepare(source, tree, run)
    elif args.operation == "install":
        print(*acquire_apks(), sep="\n")
    else:
        shard = int(os.environ["NOVAOS_SECURITY_SHARD"])
        plan = read_json(STAGE / "plan.json")
        if args.operation == "select":
            select(plan, shard)
        else:
            retain_shard(STAGE, plan, shard, int(os.environ["GITHUB_RUN_ATTEMPT"]))


if __name__ == "__main__":
    main()

