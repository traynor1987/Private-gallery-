"""Verify only the supplemental ARM64 control, isolation and native deadline assertions."""
import json
import re
import subprocess
import sys
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path.cwd() / 'scripts'))
from verify_build99_arm64_runtime import ABI, APP, TEST, AAR, PACKAGE, adb, install, native_identity, require, sha, uninstall_debug_packages

CASE = 'uk.co.traynor.privategallery.core.browser.hidden.Arm64TorSecurityTest'
OUT = Path('app/build/arm64-security')


def run_case(method):
    output = adb('shell', 'am', 'instrument', '--abi', ABI, '-w', '-r', '-e', 'class', CASE + '#' + method,
                 PACKAGE + '.test/androidx.test.runner.AndroidJUnitRunner', timeout=300)
    (OUT / (method + '.txt')).write_text(output + '\n')
    statuses = re.findall(r'^INSTRUMENTATION_STATUS_CODE: (-?\d+)$', output, re.M)
    require(set(re.findall(r'^INSTRUMENTATION_STATUS: class=(.*)$', output, re.M)) == {CASE}
            and set(re.findall(r'^INSTRUMENTATION_STATUS: test=(.*)$', output, re.M)) == {method}, 'Case identity mismatch')
    require(re.findall(r'^OK \((\d+) tests?\)$', output, re.M) == ['1']
            and re.findall(r'^INSTRUMENTATION_CODE: (.*)$', output, re.M) == ['-1']
            and statuses.count('0') == statuses.count('1') == 1 and set(statuses) <= {'0', '1', '2'},
            f'{method} did not pass exactly once')
    return output


def witness(output, name):
    values = re.findall(r'^INSTRUMENTATION_STATUS: ' + name + r'=(.*)$', output, re.M)
    require(len(values) == 1, 'Expected one ' + name + ' result')
    return values[0]


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    subprocess.run(['bash', 'scripts/verify_android17_device.sh', OUT], check=True)
    subprocess.run(['python3', 'scripts/debug_apk_identity1762.py', APP], check=True)
    require(adb('shell', 'getprop', 'ro.kernel.qemu') == '1', 'Requires disposable Android emulator')
    source = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
    require(source == '5948c45f60454b6c5aeaa7d990b2dd8b4ca14fd1', 'Unexpected candidate')
    pins = json.loads(Path('docs/novaos2/review/tor-release-provenance.json').read_text())
    lib = native_identity(APP, 'lib')
    require(sha(AAR) == pins['aar_sha256'] and lib == native_identity(AAR, 'jni')
            and lib[0] == pins['native_sha256'][ABI] and lib[1] > 0, 'Release ARM64 bytes differ')
    member = 'lib/arm64-v8a/libnova99deadline.so'
    with zipfile.ZipFile(APP) as archive:
        require(all('libnova99deadline' not in name for name in archive.namelist()), 'Test probe present in application')
    with zipfile.ZipFile(TEST) as archive:
        require(archive.namelist().count(member) == 1, 'Test probe missing')
        data = archive.read(member)
    require(data == Path('app/src/androidTest/jniLibs/arm64-v8a/libnova99deadline.so').read_bytes()
            and data[:6] == b'\x7fELF\x02\x01' and data[16:20] == b'\x03\x00\xb7\x00', 'Unexpected test ELF')
    uninstall_debug_packages()
    try:
        app_sha = install(APP, PACKAGE, ABI)
        test_sha = install(TEST, PACKAGE + '.test', ABI)
        for name in (PACKAGE, PACKAGE + '.test'):
            dump = adb('shell', 'dumpsys', 'package', name)
            require(set(re.findall(r'^\s*primaryCpuAbi=(\S+)', dump, re.M)) == {ABI}, 'Wrong installed ABI')
        adb('shell', 'appops', 'set', PACKAGE, 'ACTIVATE_VPN', 'allow')
        adb('shell', 'input', 'keyevent', 'KEYCODE_WAKEUP')
        adb('shell', 'wm', 'dismiss-keyguard')
        results = {}
        errors = []
        for method in ('absoluteDeadlineClosesLateDescriptors', 'authenticatedPrivateControlAndOwnedSink'):
            try:
                output = run_case(method)
                if method.startswith('absolute'):
                    results['deadline'] = witness(output, 'arm64Deadline')
                    require(results['deadline'] == 'wait-closed,late-connect-closed,on-time-blocking-cloexec', 'Incomplete deadline proof')
                else:
                    control = json.loads(witness(output, 'arm64Control'))
                    require(control['app_pid'] > 0 and control['tor_peer_pid'] > 0 and control['app_pid'] != control['tor_peer_pid']
                            and (control['unauthenticated_code'], control['authenticated_code']) == (514, 250)
                            and all(control[key] is True for key in ('circuit_established', 'unix_socks_only', 'retired'))
                            and min(control['ipv4_drops'], control['ipv6_drops']) >= 1 and control['udp_drops'] >= 2, 'Incomplete control proof')
                    results['control'] = control
            except (ValueError, subprocess.SubprocessError) as error:
                errors.append(str(error))
        require(not errors, '\n'.join(errors))
        receipt = dict(source=source, aar_sha256=sha(AAR), arm64_sha256=lib[0], sdk=37, package_abi=ABI,
                       native_bridge=adb('shell','getprop','ro.dalvik.vm.native.bridge'),
                       app_sha256=app_sha, test_apk_sha256=test_sha, results=results)
        (OUT / 'verified.json').write_text(json.dumps(receipt, indent=2) + '\n')
        print('PASS ARM64 native deadline, authenticated Unix control, separate Tor process and deny-all network sink')
    finally:
        uninstall_debug_packages()


if __name__ == '__main__':
    main()
