"""Publish and verify a tiny, exact Maven seed for the v5 unsigned security job."""
from hashlib import file_digest, sha256
from io import BytesIO
import os
from pathlib import Path
import re
import shutil
import stat
import subprocess
import sys
from zipfile import BadZipFile, ZIP_DEFLATED, ZIP_STORED, ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "scripts"))
from collect_novaos_whats_up_pr_first import GitHub, canonical, verify_run_identity
from novaos_build100_evidence import ArtifactPin, positive_int, verify_upload_log
from novaos_build100_intake import require
from novaos_build100_whats_up_pr_first import (
    CI_BRANCH, CI_REF, COMPOSE_SEED_ARTIFACT, COMPOSE_SEED_UPLOAD, FULL_PATH, REPO_ID, REPRODUCE, after, one_page,
)

GROUP = "org.jetbrains.kotlin"
MODULE = "compose-compiler-gradle-plugin"
VERSION = "2.3.10"
ARTIFACT = f"{MODULE}-{VERSION}"
PINS = {
    ARTIFACT + ".pom": "ee40992579ad543b5cb70363f2dcc3b0fe57a0dfed922f4bb0abb1f409c30b60",
    ARTIFACT + ".module": "6c3693fdc7ccba8dec6d06477897b9c8de76eaef8ec93951fb64e58352d2445f",
    ARTIFACT + "-gradle813.jar": "3338e7d1aaf8f751bd565d5b8ac9930013c341dfa49998278c1b5e6004c59b1c",
}
SIZES = {
    ARTIFACT + ".pom": 4080,
    ARTIFACT + ".module": 92963,
    ARTIFACT + "-gradle813.jar": 98165,
}
ZIP_LIMIT = 256 << 10
RELATIVE = Path(*GROUP.split("."), MODULE, VERSION)


def check_file(path, digest):
    if path.is_symlink() or not path.is_file():
        raise ValueError("Missing or non-regular pinned Compose plugin file")
    with path.open("rb") as file:
        if file_digest(file, "sha256").hexdigest() != digest:
            raise ValueError("Pinned Compose plugin SHA-256 mismatch")


def seed(gradle_home, stage):
    gradle_cache = gradle_home / "caches/modules-2/files-2.1" / GROUP / MODULE / VERSION
    sources = {}
    for name, digest in PINS.items():
        candidates = list(gradle_cache.glob(f"*/{name}"))
        if len(candidates) != 1:
            raise ValueError("Expected one resolved file for each pinned Compose plugin input")
        check_file(candidates[0], digest)
        sources[name] = candidates[0]
    stage.mkdir(mode=0o700)
    path = stage / RELATIVE
    path.mkdir(parents=True)
    for name, source in sources.items():
        shutil.copyfile(source, path / name)
    verify(stage)


def verify(stage, extra_pins=None):
    files = {RELATIVE / name: digest for name, digest in PINS.items()}
    files.update(extra_pins or {})
    directories = {parent for path in files for parent in path.parents}
    if stage.is_symlink() or not stage.is_dir():
        raise ValueError("Missing exact Compose seed directory")
    if {path.relative_to(stage) for path in stage.rglob("*")} != files.keys() | (directories - {Path(".")}):
        raise ValueError("Unexpected Compose seed paths")
    if any((stage / path).is_symlink() or not (stage / path).is_dir() for path in directories):
        raise ValueError("Non-directory or linked Compose seed path")
    for path, digest in files.items():
        check_file(stage / path, digest)


def materialize(archive, stage):
    """Validate all inert ZIP members and bytes before writing any file."""
    require(len(archive) <= ZIP_LIMIT, "Compose seed ZIP exceeds its limit")
    data = {}
    with ZipFile(BytesIO(archive)) as bundle:
        members = bundle.infolist()
        require(len(members) == len(PINS) and {item.filename for item in members} == set(PINS),
                "Unexpected, missing or duplicate Compose seed ZIP member")
        for item in members:
            name = item.filename
            require(item.create_system == 3 and stat.S_ISREG(item.external_attr >> 16)
                    and item.flag_bits & 1 == 0 and item.file_size == SIZES[name]
                    and item.compress_type in (ZIP_STORED, ZIP_DEFLATED),
                    "Compose seed ZIP member is not the expected regular file")
            with bundle.open(item) as file:
                value = file.read(SIZES[name] + 1)
            require(len(value) == SIZES[name] and sha256(value).hexdigest() == PINS[name],
                    "Compose seed ZIP member checksum mismatch")
            data[name] = value
    stage.mkdir(mode=0o700)
    target = stage / RELATIVE
    target.mkdir(parents=True)
    for name, value in data.items():
        with (target / name).open("xb") as file:
            file.write(value)
    verify(stage)


def receive(api, run_id, source, tree, stage):
    run = api.get(f"actions/runs/{run_id}")
    require(positive_int(run.get("id")) and run["id"] == run_id, "Compose seed run ID differs")
    verify_run_identity(run, workflow=FULL_PATH, source=source, tree=tree)

    page = api.get(f"actions/runs/{run_id}/attempts/1/jobs", per_page=100)
    jobs = one_page(page, "jobs", len(page["jobs"]))
    producers = [job for job in jobs if job.get("name") == REPRODUCE]
    require(len(producers) == 1, "Missing exact Compose seed producer job")
    job = producers[0]
    require(positive_int(job.get("id")) and job.get("run_id") == run_id
            and type(job.get("run_attempt")) is int and job["run_attempt"] == 1
            and job.get("head_sha") == source and job.get("head_branch") == CI_BRANCH
            and job.get("status") == "completed" and job.get("conclusion") == "success",
            "Wrong Compose seed producer source, attempt or conclusion")
    steps = [step for step in job.get("steps", []) if step.get("name") == COMPOSE_SEED_UPLOAD]
    require(len(steps) == 1 and steps[0].get("status") == "completed" and steps[0].get("conclusion") == "success",
            "Missing successful Compose seed upload step")

    page = api.get(f"actions/runs/{run_id}/artifacts", per_page=100)
    artifacts = one_page(page, "artifacts", len(page["artifacts"]))
    matches = [item for item in artifacts if item.get("name") == COMPOSE_SEED_ARTIFACT]
    require(len(matches) == 1, "Missing or competing Compose seed artifacts")
    artifact = matches[0]
    owner = artifact.get("workflow_run", {})
    digest = artifact.get("digest")
    size = artifact.get("size_in_bytes")
    require(positive_int(artifact.get("id")) and positive_int(size) and size <= ZIP_LIMIT
            and artifact.get("expired") is False and isinstance(digest, str)
            and re.fullmatch(r"sha256:[0-9a-f]{64}", digest)
            and owner.get("id") == run_id and owner.get("head_sha") == source
            and owner.get("head_branch") == CI_BRANCH
            and owner.get("repository_id") == owner.get("head_repository_id") == REPO_ID,
            "Compose seed artifact has wrong identity, digest or size")
    after(run["created_at"], artifact["created_at"], "run creation and Compose seed upload")
    after(artifact["created_at"], job["completed_at"], "Compose seed upload and producer completion")
    pin = ArtifactPin(run_id, 1, job["id"], artifact["id"], digest.removeprefix("sha256:"))
    log = api.download(f"actions/jobs/{pin.job}/logs", limit=8 << 20).decode()
    verify_upload_log(job, log, COMPOSE_SEED_UPLOAD, COMPOSE_SEED_ARTIFACT, pin, size)
    archive = api.download(f"actions/artifacts/{pin.artifact}/zip", limit=ZIP_LIMIT)
    require(len(archive) == size and sha256(archive).hexdigest() == pin.sha256,
            "Compose seed archive does not match its upload witness")
    materialize(archive, stage)
    print("NOVAOS_COMPOSE_SEED " + canonical(
        dict(run=run_id, attempt=1, job=pin.job, artifact=pin.artifact, digest=digest, source=source, tree=tree)
    ))


def main(mode, *, extra_pins=None, extra_coordinates=(), use_central_mirror=False):
    temp = Path(os.environ["RUNNER_TEMP"])
    stage = temp / "novaos100-compose-seed"
    if mode == "seed":
        gradle_home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
        seed(gradle_home, stage)
    elif mode == "receive":
        # Keep the read-only token out of Git and every subsequent Gradle or emulator process.
        api = GitHub(os.environ.pop("GH_TOKEN", ""))
        run_id = os.environ.get("GITHUB_RUN_ID", "")
        require(re.fullmatch(r"[1-9][0-9]*", run_id) and os.environ.get("GITHUB_REF") == CI_REF
                and os.environ.get("GITHUB_JOB") == "full_security" and os.environ.get("GITHUB_RUN_ATTEMPT") == "1",
                "Wrong live Compose seed receiver")
        source, tree = subprocess.check_output(
            ["git", "rev-parse", "HEAD", "HEAD^{tree}"], text=True
        ).splitlines()
        require(source == os.environ.get("GITHUB_SHA"), "Compose seed receiver checkout differs")
        receive(api, int(run_id), source, tree, stage)
    elif mode == "verify":
        verify(stage, extra_pins)
        # Load this script only for the actual full security build and its plugin preflight.
        init = temp / "novaos100-compose-seed.gradle"
        coordinates = ((GROUP, MODULE, VERSION), *extra_coordinates)
        filters = "\n".join(f"                includeVersion('{group}', '{module}', '{version}')"
                            for group, module, version in coordinates)
        with init.open("x") as file:
            if use_central_mirror:
                file.write("""def mirrorMavenCentral = { repositories ->
    repositories.withType(org.gradle.api.artifacts.repositories.MavenArtifactRepository).configureEach { repository ->
        if (repository.url?.toString()?.replaceFirst('/$', '') == 'https://repo.maven.apache.org/maven2') {
            repository.setUrl('https://maven-central.storage-download.googleapis.com/maven2/')
        }
    }
}
gradle.beforeSettings { settings ->
    mirrorMavenCentral(settings.pluginManagement.repositories)
    mirrorMavenCentral(settings.dependencyResolutionManagement.repositories)
}
gradle.beforeProject { project -> mirrorMavenCentral(project.buildscript.repositories) }

""")
            file.write(f"""gradle.beforeProject {{ project ->
    if (project.path != ':') return
    project.buildscript.repositories {{
        exclusiveContent {{
            forRepository {{
                maven {{
                    name = 'NovaOSVerifiedComposeSeed'
                    url = new File(System.getenv('RUNNER_TEMP'), 'novaos100-compose-seed').toURI()
                }}
            }}
            filter {{
{filters}
            }}
        }}
    }}
}}
""")
    else:
        raise ValueError("Expected seed, receive or verify")
    print(f"Verified pinned Maven Central {GROUP}:{MODULE}:{VERSION} inputs")


if __name__ == "__main__":
    try:
        main(*sys.argv[1:])
    except (BadZipFile, KeyError, OSError, ValueError, subprocess.SubprocessError) as error:
        if sys.argv[1:] != ["receive"]:
            raise
        # A malformed ZIP or signed redirect must not inject raw text into workflow logs.
        print(f"Compose seed evidence rejected ({type(error).__name__})", file=sys.stderr)
        raise SystemExit(2) from None
