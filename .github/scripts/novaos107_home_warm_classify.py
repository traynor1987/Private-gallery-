"""Classify a deliberately failing Home artwork diagnostic, never a release pass."""
import hashlib
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

CLASS = "uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest"
RED = "exactWarmPersonalArtworkStartsWithCachedBitmap"
GREEN = {
    "changedRevisionOrDensityStartsWithoutStaleArtwork",
    "profileKeysAndMalformedPersonalCollisionNeverSeedPersonalArtwork",
    "zeroRevisionNeverSeedsEvenIfThatKeyHasCachedArtwork",
}
EXPECTED = GREEN | {RED}


def classify(exit_code, results_dir):
    if exit_code != 1:
        raise ValueError("Expected nonzero Gradle exit 1 from the intentional RED assertion")
    paths = sorted(results_dir.rglob("TEST-*.xml"))
    if not paths:
        raise ValueError("Missing instrumentation test results")
    cases = {}
    digests = {}
    for path in paths:
        raw = path.read_bytes()
        digests[str(path.relative_to(results_dir))] = hashlib.sha256(raw).hexdigest()
        root = ET.fromstring(raw)
        for element in root.iter("testcase"):
            name = element.get("name")
            if element.get("classname") != CLASS or name not in EXPECTED or name in cases:
                raise ValueError("Unexpected or duplicate test case")
            if element.find("skipped") is not None or element.find("error") is not None:
                raise ValueError("A test skipped or errored; not valid RED evidence")
            failures = element.findall("failure")
            if name == RED:
                if len(failures) != 1:
                    raise ValueError("Warm artwork test did not generate exactly one failure")
                failure = failures[0]
                detail = (failure.get("type", "") + "\n" + failure.get("message", "") +
                          "\n" + "".join(failure.itertext()))
                if ("java.lang.AssertionError" not in detail or
                        "org.junit.Assert.assertSame" not in detail or
                        f"{CLASS}.{RED}" not in detail or
                        "was not:<null>" not in detail):
                    raise ValueError("Warm artwork failed for reasons other than expected first-state null")
                cases[name] = "EXPECTED_RED"
            else:
                if failures:
                    raise ValueError("A negative control failed")
                cases[name] = "PASS"
    if set(cases) != EXPECTED:
        raise ValueError("Missing expected Android cases")
    return {
        "classification": "EXPECTED_RED_VERIFIED_NOT_PRODUCT_PASS",
        "gradle_exit": exit_code,
        "cases": cases,
        "xml_sha256": digests,
    }


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit("usage: classify exit_code results_directory receipt_path")
    result = classify(int(sys.argv[1]), Path(sys.argv[2]))
    Path(sys.argv[3]).write_text(json.dumps(result, sort_keys=True, indent=2) + "\n")
    print(result["classification"])
