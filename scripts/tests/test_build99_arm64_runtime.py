"""Reject conflation of a different ABI, a skipped case or a host-only success with ARM64 JNI execution."""
import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import verify_build99_arm64_runtime as runtime


class RuntimeReceipt(unittest.TestCase):
    def setUp(self):
        self.digest = '1' * 64
        self.process = dict(libtor_sha256=self.digest, abi='arm64-v8a', sdk=37, elf_machine=183,
                            process_64_bit=True, vm='Dalvik', classloader='dalvik.system.PathClassLoader')
        self.output = '\n'.join([
            'INSTRUMENTATION_STATUS: class=' + runtime.CLASS,
            'INSTRUMENTATION_STATUS: test=' + runtime.METHOD,
            'INSTRUMENTATION_STATUS_CODE: 1',
            'INSTRUMENTATION_STATUS: torArm64Witness=' + json.dumps(self.process),
            'INSTRUMENTATION_STATUS_CODE: 2',
            'INSTRUMENTATION_STATUS_CODE: 0',
            'OK (1 test)',
            'INSTRUMENTATION_CODE: -1',
        ])

    def test_requires_real_non_skipped_test_and_matching_process_receipt(self):
        self.assertEqual(runtime.parse_result(self.output, self.digest), self.process)
        for old, new in [('arm64-v8a', 'x86_64'), ('183', '62'), (self.digest, '2' * 64),
                         (runtime.METHOD, 'otherCase'), ('_CODE: 0', '_CODE: -3'),
                         ('torArm64Witness=', 'other='), ('OK (1 test)', 'OK (0 tests)')]:
            with self.subTest(old=old), self.assertRaises(ValueError):
                runtime.parse_result(self.output.replace(old, new), self.digest)


if __name__ == '__main__':
    unittest.main()
