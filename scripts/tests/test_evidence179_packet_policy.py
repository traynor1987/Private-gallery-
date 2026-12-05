import unittest

from scripts.evidence179_packet_policy import host_fixture_adb_multicast


class HostAdbPacketPolicyTest(unittest.TestCase):
    def record(self, body, *, length=174, size=146, interface='lo', ttl=1):
        return (
            f'2026-12-02 01:08:32.703473 {interface}    In  '
            f'IP (tos 0x0, ttl {ttl}, id 60507, offset 0, flags [DF], '
            f'proto UDP (17), length {length})\n'
            '    203.0.113.10.5353 > 224.0.0.251.5353: '
            f'[bad udp cksum 0x1db2 -> 0x8641!] 0 [4q] {body} ({size})\n'
        )

    def service_body(self, version):
        return (
            f'SRV ANY (QM)? adb-EMULATOR{version}-1tPh5K._adb._tcp.local. '
            'AAAA ANY (QM)? Android_UCZBYVP3.local. '
            'A ANY (QM)? Android_UCZBYVP3.local. '
            'AAAA ANY (QM)? Android_UCZBYVP3.local.'
        )

    def test_only_reviewed_emulator_versions_are_host_adb(self):
        for version in ('37X2X13X0', '37X3X10X0'):
            with self.subTest(version=version):
                self.assertTrue(host_fixture_adb_multicast(self.record(self.service_body(version))))
        for version in ('37X3X10X1', '37X3X9X0', '38X0X0X0'):
            with self.subTest(version=version):
                self.assertFalse(host_fixture_adb_multicast(self.record(self.service_body(version))))

    def test_route_like_or_malformed_packets_are_never_exempt(self):
        body=self.service_body('37X3X10X0')
        for packet in (
            self.record(body, interface='enp39s0'),
            self.record(body, ttl=64),
            self.record(body, length=175),
            self.record(body, size=145),
            self.record(body.replace('Android_UCZBYVP3.local.', 'fixture.invalid.', 1)),
            self.record(body).replace('224.0.0.251.5353', '203.0.113.10.443'),
        ):
            with self.subTest(packet=packet.splitlines()[0]):
                self.assertFalse(host_fixture_adb_multicast(packet))


if __name__ == '__main__':
    unittest.main()
