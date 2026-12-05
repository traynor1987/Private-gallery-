"""Exercise the release AAR's ARM64 JNI library on a disposable Android 17 emulator."""
import argparse
import hashlib
import json
import re
import subprocess
import zipfile
from pathlib import Path

from verify_evidence179_distribution import check_elf

ABI = 'arm64-v8a'
PACKAGE = 'uk.co.traynor.privategallery.hiddenprototype'
CLASS = 'uk.co.traynor.privategallery.TorConnectorCandidateTest'
METHOD = 'realNativeConnectorRejectsPersistentRefusalAndRecoversAfterListen'
AAR = Path('app/libs/tor-android-0.4.9.14-nova99.aar')
APP = Path('app/build/outputs/apk/debug/app-debug.apk')
TEST = Path('app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk')


def require(condition, message):
    if not condition:
        raise ValueError(message)


def adb(*args, timeout=90):
    return subprocess.check_output(['adb', *map(str, args)], text=True, timeout=timeout).strip()


def sha(path):
    with path.open('rb') as file:
        return hashlib.file_digest(file, 'sha256').hexdigest()


def native_identity(archive, directory):
    name = f'{directory}/{ABI}/libtor.so'
    with zipfile.ZipFile(archive) as package:
        require(package.namelist().count(name) == 1, f'Expected one {name} in {archive}')
        library = package.read(name)
    require(library[:6] == b'\x7fELF\x02\x01' and library[16:20] == b'\x03\x00\xb7\x00',
            f'Expected little-endian ELF64 AArch64 shared object in {archive}')
    return hashlib.sha256(library).hexdigest(), check_elf(library)


def uninstall_debug_packages():
    packages = adb('shell', 'pm', 'list', 'packages').splitlines()
    for package in (PACKAGE + '.test', PACKAGE):
        if 'package:' + package in packages:
            require(adb('uninstall', package) == 'Success', 'Disposable package cleanup failed')


def install(apk, package, abi=None):
    options = ['--abi', abi] if abi else []
    result = adb('install', '--no-streaming', *options, apk)
    require('Success' in result.splitlines(), f'Installation failed: {package}')
    path = adb('shell', 'pm', 'path', package)
    require(re.fullmatch(r'package:/data/app/[a-zA-Z0-9/~+=._-]+/base\.apk', path), 'Unexpected PM path')
    installed = adb('shell', 'sha256sum', path.removeprefix('package:')).split()[0]
    require(installed == sha(apk), f'Installed bytes differ from {apk}')
    return installed


def parse_result(output, expected):
    require(re.findall(r'^OK \((\d+) tests?\)$', output, re.M) == ['1'], 'JNI case did not pass exactly once')
    require(re.findall(r'^INSTRUMENTATION_CODE: (.*)$', output, re.M) == ['-1'], 'Incomplete instrumentation')
    codes = re.findall(r'^INSTRUMENTATION_STATUS_CODE: (-?\d+)$', output, re.M)
    require(codes.count('0') == 1 and codes.count('1') == 1 and set(codes) <= {'0', '1', '2'},
            'Missing, failed or skipped Android test')
    require(set(re.findall(r'^INSTRUMENTATION_STATUS: class=(.*)$', output, re.M)) == {CLASS}
            and set(re.findall(r'^INSTRUMENTATION_STATUS: test=(.*)$', output, re.M)) == {METHOD},
            'Executed test identity mismatch')
    witnesses = re.findall(r'^INSTRUMENTATION_STATUS: torArm64Witness=(.*)$', output, re.M)
    require(len(witnesses) == 1, 'Expected one in-process ARM64 class-loader witness')
    witness = json.loads(witnesses[0])
    require(witness['libtor_sha256'] == expected and witness['abi'] == ABI and witness['sdk'] == 37
            and witness['elf_machine'] == 183 and witness['process_64_bit'] is True
            and witness['vm'] and witness['classloader'], 'Runtime native identity mismatch')
    return witness


def run(provenance, out):
    out.mkdir(parents=True, exist_ok=True)
    receipt = out / 'verified.json'
    receipt.unlink(missing_ok=True)
    pins = json.loads(provenance.read_text())
    expected = pins['native_sha256'][ABI]
    aar_sha, segments = native_identity(AAR, 'jni')
    require(sha(AAR) == pins['aar_sha256'] and aar_sha == expected, 'AAR provenance mismatch')
    require(native_identity(APP, 'lib') == (expected, segments), 'Packaged ARM64 dependency differs from reproducible build')
    subprocess.run(['python3', 'scripts/debug_apk_identity1762.py', APP], check=True)
    subprocess.run(['bash', 'scripts/verify_android17_device.sh', out], check=True)
    require(adb('shell', 'getprop', 'ro.kernel.qemu') == '1', 'Requires a disposable emulator')
    abis = adb('shell', 'getprop', 'ro.product.cpu.abilist').split(',')
    bridge = adb('shell', 'getprop', 'ro.dalvik.vm.native.bridge')
    guest_isa = adb('shell', 'uname', '-m')
    require(ABI in abis, f'Android system image cannot execute {ABI}, supported={abis}')
    uninstall_debug_packages()
    try:
        app_sha = install(APP, PACKAGE, ABI)
        test_sha = install(TEST, PACKAGE + '.test')
        package_dump = adb('shell', 'dumpsys', 'package', PACKAGE)
        require(set(re.findall(r'^\s*primaryCpuAbi=(\S+)', package_dump, re.M)) == {ABI}, 'Package selected another ABI')
        output = adb('shell', 'am', 'instrument', '--abi', ABI, '-w', '-r', '-e', 'class', f'{CLASS}#{METHOD}',
                     '-e', 'listener', 'uk.co.traynor.privategallery.TorConnectorArm64Witness',
                     PACKAGE + '.test/androidx.test.runner.AndroidJUnitRunner', timeout=150)
        (out / 'instrumentation.txt').write_text(output + '\n')
        witness = parse_result(output, expected)
    finally:
        uninstall_debug_packages()
    evidence = dict(result='PASS', provenance_sha256=sha(provenance), arm64_16k_load_segments=segments,
                    source=subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip(),
                    sdk=37, release=(out / 'android-release.txt').read_text().strip(),
                    guest_isa=guest_isa, native_bridge=bridge, device_abis=abis, package_primary_abi=ABI,
                    fingerprint=(out / 'build-fingerprint.txt').read_text().strip(),
                    aar_sha256=pins['aar_sha256'], installed_apk_sha256=app_sha, installed_test_apk_sha256=test_sha,
                    process=witness, test=f'{CLASS}#{METHOD}')
    receipt.write_text(json.dumps(evidence, indent=2) + '\n')
    print(f'PASS Android 17 {ABI} packaged JNI refusal/recovery, guest={guest_isa}, library={expected}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('provenance', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    run(args.provenance, args.output)
