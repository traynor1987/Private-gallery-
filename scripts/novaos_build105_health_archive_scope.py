"""Verify the exact reader-3 Health archive delta before legacy scope comparison."""

from hashlib import sha256
from pathlib import Path
from subprocess import check_output


BUILD104_PRODUCTION = "07caeb91a8dc8b4a62eef982e9a80d48b7a84450"
APP = "app/src/main/java/uk/co/traynor/privategallery"

# Each entry binds the existing legacy-check input and the complete reader-3 replacement.
PROTECTED_DELTA = {
    f"{APP}/core/backup/BackupCoordinator.kt": (
        "fa2dedf1d88865e0bee5e9362109f5c1e6a921909fb00bb6ab168474f8d5b8fa",
        "31cb21e20eb827effa62b273483491da7e0a1b9081b96573b1b0d99f4fc830ff",
    ),
    f"{APP}/core/backup/BackupPolicy.kt": (
        "6de5679ffa3733640e4b7308a50265719485b81af68af5959a2e8e60756311a3",
        "984f8a0b704eb6a7dac18b40065844a36aecd53931deab3a661308365eafa8bd",
    ),
    f"{APP}/core/backup/PortablePreferenceSchema.kt": (
        "5b28244e3b3768fc7c143c8a670a7772625eb6944e32e400b5c5f997e88cd2e6",
        "7a71b8e2afd029837d07ec436499da31a17816feb0d5b3293013069ab98d07a5",
    ),
    f"{APP}/core/home2/SpacePreferences.kt": (
        "205a7af10a2e9790a660e5afd10585314f52089f163efc41115c3af1c23f318f",
        "ae9cde1fb8724fb5856cc4734c849f1c20dec834f8a59b58024e4a207fd1e942",
    ),
}

# The reader, the manual opt-in, and the unchanged automatic caller form one consent boundary.
EXACT_DEPENDENCIES = {
    f"{APP}/core/backup/AutomaticBackup.kt": "a5f10e188c5888d830ab2b12bae0e615529c9efd3c695cf25c569513ac088e41",
    f"{APP}/home2/BackupUi.kt": "294494c782c0c76c3da0540a5515d3b1d024fca6541d76c86bfe7277f97d33a1",
    f"{APP}/novaos2/HealthRecords.kt": "414d9981947b06a38f61575269b623cc18619378c2b3950e31cf06194ec2cd5b",
}


def verified_health_archive_baselines(repo: Path) -> dict[str, bytes]:
    """Return old bytes only after authenticating every exact committed replacement."""
    repo = repo.resolve()

    def blob(revision: str, name: str) -> bytes:
        return check_output(["git", "show", f"{revision}:{name}"], cwd=repo)

    pins = {name: after for name, (_, after) in PROTECTED_DELTA.items()} | EXACT_DEPENDENCIES
    for name, expected in pins.items():
        path = repo / name
        committed = blob("HEAD", name)
        if (not path.is_file() or path.resolve() != path or path.read_bytes() != committed
                or sha256(committed).hexdigest() != expected):
            raise ValueError(f"Unexpected reader-3 Health archive source: {name}")

    baselines = {}
    for name, (expected, _) in PROTECTED_DELTA.items():
        production = blob(BUILD104_PRODUCTION, name)
        if sha256(production).hexdigest() != expected:
            raise ValueError(f"Reader-3 Health archive baseline differs: {name}")
        baselines[name] = production
    return baselines


if __name__ == "__main__":
    checked = verified_health_archive_baselines(Path.cwd())
    print(f"PASS: exact reader-3 Health archive scope ({len(checked)} protected changes)")
