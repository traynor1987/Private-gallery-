import os
import sys
import unittest
from pathlib import Path
from unittest.mock import patch
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from novaos_build106_offline import validate_topology, witness, guest_report

LO = {"ifname": "lo", "flags": ["UP", "LOOPBACK"]}
LOCAL = {"dev": "lo", "type": "local", "dst": "::1"}

class Isolation(unittest.TestCase):
    def test_only_loopback(self):
        validate_topology([LO], [LOCAL])
    def test_ethernet_rejected_even_down(self):
        with self.assertRaises(ValueError):
            validate_topology([LO, {"ifname": "eth0", "flags": []}], [LOCAL])
    def test_default_or_gateway_rejected(self):
        for route in ({"dev": "lo", "type": "local", "dst": "default"},
                      {**LOCAL, "gateway": "1.2.3.4"}, {"dev": "eth0", "dst": "default"}):
            with self.subTest(route=route), self.assertRaises(ValueError):
                validate_topology([LO], [route])
    def test_missing_loopback_rejected(self):
        with self.assertRaises(ValueError):
            validate_topology([{"ifname": "lo", "flags": ["LOOPBACK"]}], [])
    def test_host_namespace_rejected(self):
        with patch.dict(os.environ, NOVA_OFFLINE_NS="net:[1]", NOVA_HOST_NS="net:[1]"), patch("os.readlink", return_value="net:[1]"), self.assertRaises(ValueError):
            witness()
    def test_guest_virtual_route_not_trusted(self):
        with patch("novaos_build106_offline.witness", side_effect=ValueError("unsafe")), patch("time.monotonic", side_effect=[0, 21]), self.assertRaises(ValueError):
            guest_report(lambda *a: "1")
    def test_guest_flags_all_evaluated_even_when_first_fails(self):
        calls = []
        def shell(*args):
            calls.append(args)
            return "unknown"
        with patch("novaos_build106_offline.witness") as verified, patch("time.monotonic", side_effect=[0, 21]):
            guest_report(shell)
        self.assertTrue(any("dumpsys" in c for c in calls))
        verified.assert_called_once()
if __name__ == "__main__":
    unittest.main()
