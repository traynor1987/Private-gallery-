import hashlib
import io
from pathlib import Path
import subprocess
import tarfile
import tempfile
import unittest
from unittest.mock import patch

from verify_recipient_routes import verify


class RoutesTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.work = self.root / "repo"
        self.work.mkdir()
        self.git("init", "-q", "--initial-branch=main")
        self.git("config", "user.name", "Synthetic reviewer")
        self.git("config", "user.email", "synthetic@example.invalid")
        (self.work / "dir").mkdir()
        (self.work / "dir" / "header.h").write_bytes(b"synthetic header\n")
        (self.work / "script").write_bytes(b"synthetic executable\n")
        (self.work / "script").chmod(0o755)
        self.git("add", ".")
        self.git("commit", "-qm", "fixture")
        self.commit = self.git("rev-parse", "HEAD").strip()
        self.tree = self.git("rev-parse", "HEAD^{tree}").strip()
        self.archive = self.root / "source.tar.gz"

    def git(self, *args):
        return subprocess.check_output(["git", "-C", str(self.work), *args]).decode()

    def create(self, mutation=None):
        with tarfile.open(self.archive, "w:gz") as archive:
            for name in ("src", "src/dir"):
                info = tarfile.TarInfo(name)
                info.type = tarfile.DIRTYPE
                info.mode = 0o755
                archive.addfile(info)
            for path, mode, data in (("dir/header.h", 0o644, b"synthetic header\n"),
                                     ("script", 0o755, b"synthetic executable\n")):
                if mutation == "bytes" and path == "dir/header.h":
                    data = b"mutated header\n"
                if mutation == "same_size_bytes" and path == "dir/header.h":
                    data = b"modified! header\n"
                if mutation == "mode" and path == "script":
                    mode = 0o644
                if mutation == "missing" and path == "script":
                    continue
                info = tarfile.TarInfo("src/" + path)
                info.mode, info.size = mode, len(data)
                archive.addfile(info, io.BytesIO(data))
            if mutation == "duplicate":
                info = tarfile.TarInfo("src/script")
                info.size = 0
                archive.addfile(info, io.BytesIO(b""))
            if mutation == "escape":
                info = tarfile.TarInfo("src/../outside")
                archive.addfile(info, io.BytesIO(b""))
            if mutation == "link":
                info = tarfile.TarInfo("src/link")
                info.type = tarfile.SYMTYPE
                info.linkname = "script"
                archive.addfile(info)
        payload = self.archive.read_bytes()
        return {"commit":self.commit, "tree":self.tree, "root":"src",
                "digest256":hashlib.sha256(payload).hexdigest(),
                "digest512":hashlib.sha512(payload).hexdigest(),
                "size":len(payload), "file_count":2, "directory_count":1,
                "source_bytes":len(b"synthetic header\n")+len(b"synthetic executable\n"),
                "executable_count":1}

    def test_exact(self):
        report = verify(self.work / ".git", self.archive, **self.create())
        self.assertEqual(report["files"],2)
        self.assertEqual(report["per_file_sha256_verified"],2)
        self.assertTrue(report["both_public_route_bytes_equal"])
        self.assertFalse(report["source_bundle_retained"])
        self.assertFalse(report["release_admitted"])
        self.assertFalse(report["redistribution_obligations_approved"])

    def test_sha256_mismatch_rejected_even_when_blob_identity_matches(self):
        from verify_recipient_routes import blob_hash
        # Use same-sized fixture mutation to exercise SHA-256 specifically.
        pins = self.create("same_size_bytes")
        def simulate_collision(content):
            if content == b"modified! header\n":
                return blob_hash(b"synthetic header\n")
            return blob_hash(content)
        with patch("verify_recipient_routes.blob_hash", side_effect=simulate_collision):
            with self.assertRaisesRegex(ValueError, "per-file SHA-256"):
                verify(self.work / ".git", self.archive, **pins)

    def test_mutations_rejected(self):
        for mutation in ("bytes", "mode", "missing", "duplicate", "escape", "link"):
            with self.subTest(mutation=mutation):
                pins = self.create(mutation)
                with self.assertRaises(ValueError):
                    verify(self.work / ".git", self.archive, **pins)

    def test_invalid_pins(self):
        for key, value in (("digest256","0"*64),("digest512","0"*128),
                           ("tree","0"*40),("size",1),("source_bytes",1),
                           ("file_count",3),("executable_count",0)):
            with self.subTest(key=key):
                pins = self.create()
                pins[key] = value
                with self.assertRaises(ValueError):
                    verify(self.work / ".git", self.archive, **pins)

    def test_symlink_input_rejected(self):
        pins = self.create()
        link = self.root / "link.tar.gz"
        link.symlink_to(self.archive)
        with self.assertRaises(OSError):
            verify(self.work / ".git", link, **pins)


if __name__ == "__main__":
    unittest.main()
