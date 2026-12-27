"""Stage the pinned public OCR asset from an already authenticated shared APK."""
from hashlib import sha256
from pathlib import Path
from stat import S_IFMT, S_IFREG
import sys
from zipfile import ZipFile
from verify_evidence179_distribution import MODEL_BYTES, MODEL_SHA

MEMBER = "assets/tessdata/eng.traineddata"


def verified_model(apk, *, size=MODEL_BYTES, digest=MODEL_SHA):
    with ZipFile(apk) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)) or MEMBER not in names:
            raise ValueError("Missing OCR asset or duplicate shared APK entry")
        entry = archive.getinfo(MEMBER)
        if (entry.file_size != size or entry.is_dir() or entry.flag_bits & 1
                or S_IFMT(entry.external_attr >> 16) not in (0, S_IFREG)):
            raise ValueError("Unexpected shared APK OCR asset metadata")
        with archive.open(entry) as member:
            model = member.read(size + 1)
        if len(model) != size or sha256(model).hexdigest() != digest:
            raise ValueError("Shared APK OCR asset digest or size mismatch")
        return model


def stage(apk, output):
    model = verified_model(apk)
    with Path(output).open("xb") as stream:
        stream.write(model)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("Usage: novaos110_recipient_ocr.py APK OUTPUT")
    stage(sys.argv[1], sys.argv[2])
    print("PASS: reused exact pinned OCR asset from authenticated shared APK")
