#!/usr/bin/env python3
"""Drive the authentic previous production build's UI against the public feed on disposable API37.

No instrumentation, substituted transport, secondary test app, app data editing, uninstall,
or replacement adb installation is used. The Android installer performs the update.
The protected production rehearsal separately verifies populated encrypted records.
"""
import argparse
from functools import partial
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory
import time
import urllib.request
import urllib.error
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'scripts'))
from fetch_code81_upgrade_baseline import fetch
from novaos_build97_gate import BASELINE_DIGEST, fetch_build96
from novaos_build98_rehearsal import BASELINE_DIGEST as BUILD97_DIGEST, fetch_baseline as fetch_build97
from novaos_build101_release_assets import (
    APK, CHECKSUM, METADATA, check_published_release, BASELINE_ASSETS as BUILD100_ASSETS, BASELINE_SHA256 as BUILD100_DIGEST, BASELINE_TAG as BUILD100_TAG,
    PUBLISHED_ASSETS as BUILD101_ASSETS, PUBLISHED_RELEASE as BUILD101_RELEASE,
    PUBLISHED_SHA256 as BUILD101_DIGEST, TAG as BUILD101_TAG,
    published_release as verify_build101_release, url as asset_url, verify_assets as verify_baseline_assets,
)
from novaos_build101_upgrade import installed_apk
from novaos_build104_release_assets import (
    PUBLISHED_ASSETS as BUILD103_ASSETS, PUBLISHED_RELEASE as BUILD103_RELEASE,
    PUBLISHED_SHA256 as BUILD103_DIGEST, TAG as BUILD103_TAG,
    published_release as verify_build103_release, verify_assets as verify_build103_assets,
)

from novaos_build105_release_assets import (
    PUBLISHED_ASSETS as BUILD104_ASSETS, PUBLISHED_RELEASE as BUILD104_RELEASE,
    BASELINE_SHA256 as BUILD104_DIGEST, TAG as BUILD104_TAG,
    published_release as verify_build104_release, verify_assets as verify_build104_assets,
)

from novaos_build106_release_assets import (
    PUBLISHED_ASSETS as BUILD105_ASSETS, PUBLISHED_RELEASE as BUILD105_RELEASE,
    BASELINE_SHA256 as BUILD105_DIGEST, TAG as BUILD105_TAG,
    published_release as verify_build105_release, verify_assets as verify_build105_assets,
)

from novaos_build107_release_assets import (
    PUBLISHED_ASSETS as BUILD106_ASSETS, PUBLISHED_RELEASE as BUILD106_RELEASE,
    BASELINE_SHA256 as BUILD106_DIGEST, TAG as BUILD106_TAG,
    published_release as verify_build106_release, verify_assets as verify_build106_assets,
)

from novaos_build108_release_assets import (
    PUBLISHED_ASSETS as BUILD107_ASSETS, PUBLISHED_RELEASE as BUILD107_RELEASE,
    BASELINE_SHA256 as BUILD107_DIGEST, TAG as BUILD107_TAG,
    published_release as verify_build107_release, verify_assets as verify_build107_assets,
)

from novaos_build109_release_assets import (
    PUBLISHED_ASSETS as BUILD108_ASSETS, PUBLISHED_RELEASE as BUILD108_RELEASE,
    BASELINE_SHA256 as BUILD108_DIGEST, TAG as BUILD108_TAG,
    published_release as verify_build108_release, verify_assets as verify_build108_assets,
)

from novaos_build110_release_assets import (
    PUBLISHED_ASSETS as BUILD109_ASSETS, PUBLISHED_RELEASE as BUILD109_RELEASE,
    BASELINE_SHA256 as BUILD109_DIGEST, TAG as BUILD109_TAG,
    published_release as verify_build109_release, verify_assets as verify_build109_assets,
    expected_metadata as build110_metadata,
)

# Frozen production publication and protected rehearsal identities. The release
# tag names the exact approved merge, whose product tree matches the certified
# source. Do not take these identities from the mutable public feed.
BUILD110_MERGE = 'b575b62397ac9aaf5549bfc669a9cc51607d88fe'
BUILD110_DIGEST = '74a51527d322923a73d0abfb141dd2df40a83b3c3b3ebd0a04fb80b66cbe2260'

PACKAGE = 'uk.co.traynor.privategallery'
PIN = '738291'  # Synthetic disposable owner, never a real owner credential.
REPO = 'traynor1987/Private-gallery-'

def require(ok, message):
    if not ok:
        raise RuntimeError(message)

def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)], text=True, timeout=60 if args and args[0] == 'install' else 35).strip()

def wait_device_ready():
    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        try:
            if adb('shell', 'getprop', 'sys.boot_completed') == '1' and adb('shell', 'cmd', 'package', 'path', 'android').startswith('package:'):
                adb('shell', 'ls', '/sdcard')  # FUSE must be mounted before any real APK installation.
                return
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
            pass
        time.sleep(2)
    raise RuntimeError('Disposable emulator package/storage services did not become ready')

def installed():
    match = re.search(r'versionCode=(\d+)\b', adb('shell', 'dumpsys', 'package', PACKAGE))
    return int(match[1]) if match else None

def tree():
    # Android can expose a null accessibility root during a real Activity/package restart.
    # Each attempt deletes the old dump, so no stale hierarchy can satisfy an assertion.
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        try:
            adb('shell', 'rm', '-f', '/sdcard/nova85-live-ui.xml')
            adb('shell', 'uiautomator', 'dump', '--compressed', '/sdcard/nova85-live-ui.xml')
            return ET.fromstring(adb('shell', 'cat', '/sdcard/nova85-live-ui.xml'))
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ET.ParseError):
            time.sleep(1)
    raise RuntimeError('Android did not expose a fresh accessibility root after restart')

def labels(root):
    return [value for n in root.iter('node') for key in ('text', 'content-desc') if (value := n.get(key))]

def has(root, text):
    return text in labels(root)

def tap(node):
    require(node.get('enabled') != 'false', 'Refusing disabled UI action')
    bounds = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds', ''))
    require(bounds is not None, 'Missing observed UI bounds')
    x1, y1, x2, y2 = map(int, bounds.groups())
    require(x2 > x1 and y2 > y1, 'UI action is not visible')
    adb('shell', 'input', 'tap', (x1+x2)//2, (y1+y2)//2)

def action_nodes(root, text):
    return [n for n in root.iter('node') if n.get('class') != 'android.widget.EditText' and (n.get('text') == text or n.get('content-desc') == text)]

def click(root, text):
    matches = action_nodes(root, text)
    require(matches, 'Missing UI action: ' + text)
    matches.sort(key=lambda n: n.get('clickable') != 'true')
    tap(matches[0])

def wait_for(predicate, label, seconds=60):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        root = tree()
        if predicate(root):
            return root
        time.sleep(1)
    raise RuntimeError('UI timeout: ' + label)

def checked_screen(expected, label, output):
    """Retry only explicit transport failures through the real Check button."""
    for attempt in range(4):
        screen = wait_for(lambda view: expected(view) or has(view, 'Network error'), label)
        if expected(screen):
            return screen
        save_ui(screen, output / f'network-error-{label.replace(" ", "-")}-{attempt}.xml')
        if attempt == 3:
            raise RuntimeError(f'{label}: updater reported Network error after three retries')
        time.sleep(5 * 2**attempt)
        click(reveal_action('Check for updates'), 'Check for updates')
        updates_summary()


def fields(root):
    return [n for n in root.iter('node') if n.get('class') == 'android.widget.EditText']

def enter(node, value):
    tap(node)
    try:
        adb('shell', 'input', 'text', value)
    except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
        raise RuntimeError('Synthetic credential/input action failed') from None
    adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')

def scroll(root, reverse=False):
    visible = [n for n in root.iter('node') if n.get('scrollable') == 'true']
    require(visible, 'No observed scroll container')
    b = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', visible[-1].get('bounds', ''))
    require(b is not None, 'Scrollable bounds missing')
    x1, y1, x2, y2 = map(int, b.groups())
    high, low = y1+(y2-y1)//5, y1+(y2-y1)*4//5
    adb('shell', 'input', 'swipe', (x1+x2)//2, high if reverse else low, (x1+x2)//2, low if reverse else high, 400)

def reveal_action(text):
    # Long real release notes can place both update buttons below the Fold cover viewport.
    for _ in range(12):
        root = tree()
        if any(n.get('enabled') != 'false' for n in action_nodes(root, text)):
            return root
        scroll(root)
    raise RuntimeError('Could not reveal the real update action: ' + text)

def updates_summary():
    for _ in range(12):
        root = tree()
        if has(root, 'Installed'):
            return root
        scroll(root, reverse=True)
    raise RuntimeError('Could not return to the real installed-version summary')

def is_recovery_setup(root):
    return (has(root, 'Recovery key') and has(root, 'Confirm recovery key')
            and recovery_checkbox(root) is not None and len(fields(root)) == 1)


def recovery_checkbox(root):
    checks = [node for node in root.iter('node') if node.get('checkable') == 'true']
    return checks[0] if len(checks) == 1 else None

def recovery_continue(root):
    checkbox = recovery_checkbox(root)
    if checkbox is None or checkbox.get('checked') != 'true':
        return None
    return next((node for node in root.iter('node')
                 if node.get('clickable') == 'true' and node.get('enabled') == 'true' and has(node, 'Continue')), None)

def enter_recovery_key(node, key):
    tap(node)
    wait_for(lambda page: any(field.get('focused') == 'true' for field in fields(page)),
             'focused recovery confirmation field')
    try:
        # Give the focused password field time to apply each key event before sending the next.
        for character in key:
            adb('shell', 'input', '-d', '0', 'text', character)
            time.sleep(0.05)
    except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
        raise RuntimeError('Synthetic recovery key input failed') from None
    adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')

def complete_recovery_setup(root):
    keys = [re.sub(r'\s', '', s) for s in labels(root) if re.fullmatch(r'[A-Za-z0-9_\- ]{43,60}', s)]
    keys = {key for key in keys if re.fullmatch(r'[A-Za-z0-9_-]{43}', key)}
    require(len(keys) == 1, 'Synthetic recovery key was not visible')

    # Build 109 uses a compact confirmation label and the acknowledgement and
    # Continue button can sit below the viewport. Enter the visible field first.
    inputs = fields(root)
    require(len(inputs) == 1, 'Expected one recovery confirmation field')
    enter_recovery_key(inputs[0], next(iter(keys)))
    # Reveal the acknowledgement before tapping it. A partial off-screen
    # checkbox can be present in the hierarchy without a usable touch target.
    root = tree()
    scroll(root)
    root = tree()
    checkbox = recovery_checkbox(root)
    require(checkbox is not None, 'Expected recovery acknowledgement checkbox')
    if checkbox.get('checked') != 'true':
        tap(checkbox)
        root = wait_for(lambda page: (check := recovery_checkbox(page)) is not None and
                        check.get('checked') == 'true', 'checked recovery acknowledgement')
    for _ in range(6):
        root = tree()
        if recovery_continue(root) is not None:
            break
        if has(root, 'Recovery key could not be confirmed. Check the saved key and try again.'):
            raise RuntimeError('Build 109 rejected the synthetic recovery key')
        scroll(root)
    root = wait_for(lambda page: recovery_continue(page) is not None, 'enabled recovery Continue')
    tap(recovery_continue(root))
    rejection = 'Recovery key could not be confirmed. Check the saved key and try again.'
    result = wait_for(lambda page: has(page, rejection) or not has(page, 'Recovery key'),
                      'completed recovery confirmation')
    require(not has(result, rejection), 'Build 109 rejected the re-entered synthetic recovery key')

def open_updates(allow_setup):
    authenticated = False
    adb('shell', 'am', 'start', '-n', PACKAGE + '/.LauncherActivity')
    for _ in range(28):
        root = tree()
        if has(root, 'Updates & About'):
            require(allow_setup or authenticated, 'Restart must authenticate the existing owner PIN')
            click(root, 'Updates & About')
            return wait_for(lambda t: has(t, 'Installed'), 'Updates & About installed-version summary')
        if has(root, 'Welcome to NovaOS') and has(root, 'Home'):
            click(root, 'Home')
        elif has(root, 'Don’t Ask Again'):
            click(root, 'Don’t Ask Again')
        elif has(root, 'Set up NovaOS'):
            require(allow_setup, 'Update lost the existing owner PIN/setup')
            inputs = fields(root)
            require(len(inputs) == 2, 'Expected the two real PIN setup fields')
            enter(inputs[0], PIN)
            enter(fields(tree())[1], PIN)
            click(tree(), 'Create PIN')
        elif is_recovery_setup(root) or has(root, 'Re-enter your saved recovery key'):
            require(allow_setup, 'Unexpected recovery setup after upgrade')
            complete_recovery_setup(root)
        elif has(root, 'Enter NovaOS'):
            click(root, 'Enter NovaOS')
        elif has(root, 'Enter passcode'):
            for digit in PIN:
                click(tree(), digit)
            click(tree(), 'Unlock')
            authenticated = True
        elif has(root, 'Use biometrics?'):
            click(root, 'Finish')
        elif has(root, 'Search apps and folders'):
            enter(fields(root)[0], 'Settings')
            click(wait_for(lambda t: bool(action_nodes(t, 'Settings')), 'native Settings search result'), 'Settings')
        elif has(root, 'Settings') and not has(root, 'Privacy & Security'):
            click(root, 'Settings')
        elif has(root, 'Apps'):
            click(root, 'Apps')
        elif has(root, 'Open apps'):
            click(root, 'Open apps')
        elif has(root, 'Privacy & Security') or has(root, 'Settings'):
            scroll(root)
        else:
            time.sleep(1)
    raise RuntimeError('Could not reach existing Updates & About through the actual UI')

def save_ui(root, output):
    # A fresh test owner's recovery secret is never retained in CI evidence.
    for n in root.iter('node'):
        for key in ('text', 'content-desc'):
            value = n.get(key, '')
            if n.get('password') == 'true' or (len(re.sub(r'\s', '', value)) == 43 and re.fullmatch(r'[A-Za-z0-9_\- ]+', value)):
                n.set(key, '[synthetic credential redacted]')
    ET.ElementTree(root).write(output, encoding='utf-8', xml_declaration=True)

def public_release(output, endpoint='releases/latest'):
    deadline = time.monotonic() + 65 * 60
    url = f'https://api.github.com/repos/{REPO}/{endpoint}'
    while True:
        try:
            request = urllib.request.Request(url, headers={'Accept': 'application/vnd.github+json', 'User-Agent': 'NovaOS-public-upgrade-verification'})
            with urllib.request.urlopen(request, timeout=30) as response:
                return json.load(response)
        except urllib.error.HTTPError as failure:
            reset = failure.headers.get('X-RateLimit-Reset')
            retry = failure.headers.get('Retry-After')
            limited = failure.headers.get('X-RateLimit-Remaining') == '0'
            if failure.code not in (403, 429) or not (limited and reset or retry):
                raise
            retry_at = max(time.time() + 1, float(reset) + 3 if limited and reset else time.time() + float(retry))
            require(time.monotonic() + retry_at - time.time() < deadline, 'Public GitHub quota did not recover within the bounded verification window')
            (output / 'public-feed-rate-limit.json').write_text(json.dumps({'status': failure.code, 'remaining': failure.headers.get('X-RateLimit-Remaining'), 'reset_epoch': reset, 'retry_after': retry}, indent=2)+'\n')
            print(f'Public updater feed is rate limited on this disposable runner; honoring reset epoch {int(retry_at)} before app testing', flush=True)
            while time.time() < retry_at:
                time.sleep(max(0.05, min(30, retry_at - time.time())))

def fetch_baseline_assets(destination, tools, tag, pins, digest, *, build100=False):
    with TemporaryDirectory(dir=destination.parent) as directory:
        assets = Path(directory)
        for name, (_, size, expected_digest) in pins.items():
            with urllib.request.urlopen(asset_url(tag, name), timeout=90) as response:
                raw = response.read(size + 1)
            require(len(raw) == size and sha256(raw).hexdigest() == expected_digest,
                    f'Public {tag} updater asset differs: {name}')
            (assets / name).write_bytes(raw)
        if tag == BUILD109_TAG:
            verify_build109_assets(assets, tools, digest, baseline=True)
        elif tag == BUILD108_TAG:
            verify_build108_assets(assets, tools, digest, baseline=True)
        elif tag == BUILD107_TAG:
            verify_build107_assets(assets, tools, digest, baseline=True)
        elif tag == BUILD106_TAG:
            verify_build106_assets(assets, tools, digest, baseline=True)
        elif tag == BUILD105_TAG:
            verify_build105_assets(assets, tools, digest, baseline=True)
        elif tag == BUILD104_TAG:
            verify_build104_assets(assets, tools, digest, baseline=True)
        elif tag == BUILD103_TAG:
            verify_build103_assets(assets, tools, digest, baseline=True)
        elif build100:
            verify_baseline_assets(assets, tools, digest, baseline=True)
        else:
            from novaos_build102_release_assets import verify_assets
            verify_assets(assets, tools, digest, baseline=tag != BUILD102_TAG)
        (assets / APK).replace(destination)


def fetch_build100(destination, tools):
    fetch_baseline_assets(destination, tools, BUILD100_TAG, BUILD100_ASSETS, BUILD100_DIGEST, build100=True)


BUILD102_TAG = 'v2.2.0'
BUILD102_SOURCE = '2a1fc6bffb86ab89005394c9ab0db31e51b1e931'
BUILD102_RELEASE = 479510827
BUILD102_ASSETS = {
    APK: (870288249, 153794647, "3830aa2755567f9492c539acdec4b75f761c72251ea44cda8bb40169c8689edb"),
    CHECKSUM: (870288519, 94, "aa79637ef991b1c41a7e79bfbc4bd5a761a5b4fa43d84b733f075a61c0f631e9"),
    METADATA: (870288563, 249, "51724969e3b8ba660cb42422a2eaed8f0a6619ddcb6f0176e280b0f7a0c5818d"),
}
BUILD102_DIGEST = BUILD102_ASSETS[APK][2]


def fetch_build109(destination, tools, *, output):
    verify_build109_release(public_release(output, f'releases/{BUILD109_RELEASE}'),
                            public_release(output, f'git/ref/tags/{BUILD109_TAG}'))
    fetch_baseline_assets(destination, tools, BUILD109_TAG, BUILD109_ASSETS, BUILD109_DIGEST)


def fetch_build108(destination, tools, *, output):
    verify_build108_release(public_release(output, f'releases/{BUILD108_RELEASE}'),
                            public_release(output, f'git/ref/tags/{BUILD108_TAG}'))
    fetch_baseline_assets(destination, tools, BUILD108_TAG, BUILD108_ASSETS, BUILD108_DIGEST)


def fetch_build107(destination, tools, *, output):
    verify_build107_release(public_release(output, f'releases/{BUILD107_RELEASE}'),
                            public_release(output, f'git/ref/tags/{BUILD107_TAG}'))
    fetch_baseline_assets(destination, tools, BUILD107_TAG, BUILD107_ASSETS, BUILD107_DIGEST)


def fetch_build106(destination, tools, *, output):
    verify_build106_release(public_release(output, f'releases/{BUILD106_RELEASE}'),
                            public_release(output, f'git/ref/tags/{BUILD106_TAG}'))
    fetch_baseline_assets(destination, tools, BUILD106_TAG, BUILD106_ASSETS, BUILD106_DIGEST)


def fetch_build105(destination, tools, *, output):
    verify_build105_release(public_release(output, f'releases/{BUILD105_RELEASE}'),
                            public_release(output, f'git/ref/tags/{BUILD105_TAG}'))
    fetch_baseline_assets(destination, tools, BUILD105_TAG, BUILD105_ASSETS, BUILD105_DIGEST)


def fetch_build104(destination, tools, *, output):
    verify_build104_release(public_release(output, f'releases/{BUILD104_RELEASE}'),
                            public_release(output, f'git/ref/tags/{BUILD104_TAG}'))
    fetch_baseline_assets(destination, tools, BUILD104_TAG, BUILD104_ASSETS, BUILD104_DIGEST)


def fetch_build103(destination, tools, *, output):
    verify_build103_release(public_release(output, f'releases/{BUILD103_RELEASE}'),
                            public_release(output, f'git/ref/tags/{BUILD103_TAG}'))
    fetch_baseline_assets(destination, tools, BUILD103_TAG, BUILD103_ASSETS, BUILD103_DIGEST)


def fetch_build102(destination, tools, *, output):
    check_published_release(public_release(output, f'releases/{BUILD102_RELEASE}'),
                            public_release(output, f'git/ref/tags/{BUILD102_TAG}'),
                            tag=BUILD102_TAG, source=BUILD102_SOURCE, release_id=BUILD102_RELEASE,
                            asset_pins=BUILD102_ASSETS, code=102)
    fetch_baseline_assets(destination, tools, BUILD102_TAG, BUILD102_ASSETS, BUILD102_DIGEST)


def fetch_build101(destination, tools, *, output):
    verify_build101_release(public_release(output, f'releases/{BUILD101_RELEASE}'),
                            public_release(output, f'git/ref/tags/{BUILD101_TAG}'))
    fetch_baseline_assets(destination, tools, BUILD101_TAG, BUILD101_ASSETS, BUILD101_DIGEST)


def verify_build110_candidate(candidate):
    require((candidate.get('tag'), candidate.get('version_code'), candidate.get('baseline_code'))
            == ('v2.6.7', 110, 109)
            and type(candidate['version_code']) is int and type(candidate['baseline_code']) is int,
            'Expected exact Build 109 to 110 live update')
    require(type(candidate.get('previous_release_id')) is int and candidate['previous_release_id'] == BUILD109_RELEASE
            and candidate.get('baseline_sha256') == BUILD109_DIGEST, 'Wrong production Build 109 baseline')
    require(candidate.get('source') == BUILD110_MERGE and candidate.get('apk_sha256') == BUILD110_DIGEST,
            'Candidate differs from the approved merge or the originally signed Build 110 rehearsal')
    require(type(candidate.get('release_id')) is int and candidate['release_id'] > 0
            and candidate['release_id'] != BUILD109_RELEASE, 'Missing distinct stable Build 110 release ID')
    # Exact production asset bytes (publisher writes canonical JSON plus newline).
    metadata = json.dumps(build110_metadata(BUILD110_DIGEST, '2.6.7', 110),
                          sort_keys=True, separators=(',', ':')) + '\n'
    checksum = f'{BUILD110_DIGEST}  {APK}\n'
    require(candidate.get('asset_sha256') == {
        APK: BUILD110_DIGEST,
        CHECKSUM: sha256(checksum.encode('utf-8')).hexdigest(),
        METADATA: sha256(metadata.encode('utf-8')).hexdigest(),
    }, 'Build 110 updater assets differ from the exact production bytes')


def verify_candidate_release(candidate, release, output):
    tag = candidate['tag']
    require(release['tag_name'] == tag and release['draft'] is False and release['prerelease'] is False,
            'Not the actual latest stable release')
    code = candidate['version_code']
    if code == 110:
        verify_build110_candidate(candidate)
    if code in (102, 103, 104, 105, 106, 107, 108, 109, 110):
        require(type(candidate.get('release_id')) is int and candidate['release_id'] > 0
                and release.get('id') == candidate['release_id'], f'Live Build {code} release ID differs')
        source = candidate['source']
        require(isinstance(source, str) and re.fullmatch(r'[a-f0-9]{40}', source), f'Missing frozen Build {code} source')
        ref = public_release(output, f'git/ref/tags/{tag}')
        require(ref.get('ref') == f'refs/tags/{tag}' and ref.get('object', {}).get('type') == 'commit'
                and ref['object'].get('sha') == source, f'Live Build {code} tag differs from the verified source')
        digests = candidate.get('asset_sha256')
        require(isinstance(digests, dict) and digests.keys() == BUILD101_ASSETS.keys()
                and all(isinstance(value, str) and re.fullmatch(r'[a-f0-9]{64}', value) for value in digests.values())
                and digests[APK] == candidate['apk_sha256'], f'Missing exact Build {code} updater assets')
        assets = release['assets']
        require(len(assets) == len(digests) and {asset['name'] for asset in assets} == digests.keys()
                and all(asset['digest'] == f"sha256:{digests[asset['name']]}" and asset.get('state') == 'uploaded'
                        and asset.get('browser_download_url') == asset_url(tag, asset['name']) for asset in assets),
                f'Live Build {code} asset inventory differs from the signed release')
    apk = next(asset for asset in release['assets'] if asset['name'] == APK)
    require(apk['digest'] == 'sha256:' + candidate['apk_sha256'], 'Live APK differs from the verified candidate')


def baseline_for(candidate):
    identity = candidate['tag'], candidate['version_code'], candidate['baseline_code']
    if identity == ('v2.6.7', 110, 109):
        require(candidate['baseline_sha256'] == BUILD109_DIGEST, 'Wrong Build 109 baseline digest')
        return '2.6.6', fetch_build109
    if identity == ('v2.6.6', 109, 108):
        require(candidate['baseline_sha256'] == BUILD108_DIGEST, 'Wrong Build 108 baseline digest')
        return '2.6.5', fetch_build108
    if identity == ('v2.6.5', 108, 107):
        require(candidate['baseline_sha256'] == BUILD107_DIGEST, 'Wrong Build 107 baseline digest')
        return '2.6.0', fetch_build107
    if identity == ('v2.6.0', 107, 106):
        require(candidate['baseline_sha256'] == BUILD106_DIGEST, 'Wrong Build 106 baseline digest')
        return '2.5.0', fetch_build106
    if identity == ('v2.5.0', 106, 105):
        require(candidate['baseline_sha256'] == BUILD105_DIGEST, 'Wrong Build 105 baseline digest')
        return '2.4.0', fetch_build105
    if identity == ('v2.4.0', 105, 104):
        require(candidate['baseline_sha256'] == BUILD104_DIGEST, 'Wrong Build 104 baseline digest')
        return '2.3.0', fetch_build104
    if identity == ('v2.3.0', 104, 103):
        require(candidate['baseline_sha256'] == BUILD103_DIGEST, 'Wrong Build 103 baseline digest')
        return '2.2.1', fetch_build103
    if identity == ('v2.2.1', 103, 102):
        require(candidate['baseline_sha256'] == BUILD102_DIGEST, 'Wrong Build 102 baseline digest')
        return '2.2.0', fetch_build102
    if identity == ('v2.2.0', 102, 101):
        require(candidate['baseline_sha256'] == BUILD101_DIGEST, 'Wrong Build 101 baseline digest')
        return '2.1.1', fetch_build101
    if identity == ('v2.1.1', 101, 100):
        require(candidate['baseline_sha256'] == BUILD100_DIGEST, 'Wrong Build 100 baseline digest')
        return '2.1.0', fetch_build100
    if identity == ('v2.0.0', 99, 97):
        require(candidate['baseline_sha256'] == BUILD97_DIGEST, 'Wrong Build 97 baseline digest')
        return '1.7.51', fetch_build97
    if identity == ('v1.7.51', 97, 96):
        require(candidate['baseline_sha256'] == BASELINE_DIGEST, 'Wrong Build 96 baseline digest')
        return '1.7.50', fetch_build96
    require(identity == ('v1.7.50', 96, 95), 'Wrong release candidate')
    return '1.7.49', fetch


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--candidate', type=Path, required=True)
    p.add_argument('--output', type=Path, required=True)
    args = p.parse_args()
    require(os.environ.get('GITHUB_ACTIONS') == 'true' and os.environ.get('GITHUB_REPOSITORY') == REPO, 'Repository CI only')
    require(adb('shell', 'getprop', 'ro.kernel.qemu') == '1' and adb('shell', 'getprop', 'ro.build.version.sdk') == '37', 'Disposable API37 emulator required')
    args.output.mkdir(parents=True, exist_ok=False)
    avd = Path(os.environ['ANDROID_AVD_HOME']) / 'novaos85-live-public-update.avd/config.ini'
    configuration = {k.strip(): v.strip() for line in avd.read_text().splitlines() if '=' in line for k, v in [line.split('=', 1)]}
    target = configuration.get('target', '')
    (args.output / 'avd-target.txt').write_text(target + '\n')
    require(target == 'android-37.0', 'AVD tools did not create the requested API37 metadata: ' + target)
    wait_device_ready()
    require(installed() is None, 'Production package must be absent initially; never clear/uninstall')
    candidate = json.loads(args.candidate.read_text())
    tag, code, prior = candidate['tag'], candidate['version_code'], candidate['baseline_code']
    verify_build110_candidate(candidate)
    prior_version, fetch_baseline = baseline_for(candidate)
    version = tag[1:]
    installed_label = f'{version} · Build {code}'
    available_label = installed_label + ' available'
    up_to_date = version + ' · Up to date'
    release = public_release(args.output)
    verify_candidate_release(candidate, release, args.output)
    (args.output / 'live-release.json').write_text(json.dumps(release, indent=2)+'\n')
    baseline = args.output.parent / f'authentic-build{prior}.apk'
    if code in (102, 103, 104, 105, 106, 107, 108, 109, 110):
        fetch_baseline = partial(fetch_baseline, output=args.output)
    fetch_baseline(baseline, Path(os.environ['ANDROID_HOME']) / 'build-tools/36.0.0')
    adb('install', '--no-streaming', baseline)
    require(installed() == prior, f'Authentic Build {prior} installation not observed')
    if code in (101, 102, 103, 104, 105, 106, 107, 108, 109, 110):
        require(installed_apk(PACKAGE) == candidate['baseline_sha256'],
                f'Installed Build {prior} bytes differ from the published baseline')
    adb('shell', 'svc', 'power', 'stayon', 'true')
    adb('shell', 'input', 'keyevent', 'KEYCODE_WAKEUP')
    adb('shell', 'wm', 'dismiss-keyguard')
    # This changes only the disposable emulator's ordinary install-source permission.
    adb('shell', 'appops', 'set', PACKAGE, 'REQUEST_INSTALL_PACKAGES', 'allow')
    before = open_updates(allow_setup=True)
    require(has(before, f'{prior_version} · Build {prior}'), 'Baseline screen does not identify its real installed version')
    # The installed build starts its first real check on About entry. Wait for
    # that completed result before exercising the explicit check action.
    before = checked_screen(lambda t: has(t, available_label), f'Build {prior} automatic first check', args.output)
    save_ui(before, args.output / f'build{prior}-first-public-discovery.xml')
    click(reveal_action('Check for updates'), 'Check for updates')
    updates_summary()
    available = checked_screen(lambda t: has(t, available_label), f'Build {prior} real public update discovery', args.output)
    save_ui(available, args.output / f'build{prior}-live-update-available.xml')
    print(f'PASS: authentic installed Build {prior} discovers Build {code} through its real UI and public GitHub feed', flush=True)
    download = reveal_action('Download update')
    save_ui(download, args.output / f'build{prior}-live-download-action.xml')
    click(download, 'Download update')
    if code in (107, 108, 109, 110):
        # The authentic predecessor separates verification from actual installation.
        # Observe the enabled, real Install update action; never install via ADB.
        ready = wait_for(lambda t: any(n.get('enabled') == 'true' for n in action_nodes(t, 'Install update')),
                         f'Build {prior} verified download ready for explicit Install update', 240)
        save_ui(ready, args.output / f'build{prior}-live-install-ready.xml')
        click(ready, 'Install update')
    installers = {'com.android.packageinstaller', 'com.google.android.packageinstaller', 'com.android.permissioncontroller'}
    installer = wait_for(lambda t: any(n.get('package') in installers and n.get('enabled') == 'true' and n.get('text') in ('Update', 'Install') for n in t.iter('node')), 'real verified download and Android installer', 240)
    save_ui(installer, args.output / 'live-android-installer.xml')
    action = next(n for n in installer.iter('node') if n.get('package') in installers and n.get('enabled') == 'true' and n.get('text') in ('Update', 'Install'))
    tap(action)
    deadline = time.monotonic() + 120
    while installed() != code:
        require(time.monotonic() < deadline, f'Android did not report installed Build {code}')
        time.sleep(1)
    (args.output / 'live-update-installed.json').write_text(json.dumps({'result': 'INSTALLED', 'installed_code': installed(), 'source': candidate['source'], 'apk_sha256': candidate['apk_sha256'], 'live_github_discovery': 'PASS', 'live_download': 'PASS', 'android_installer': 'confirmed', 'restart_review': 'pending'}, indent=2)+'\n')
    adb('shell', 'am', 'force-stop', PACKAGE)
    after = open_updates(allow_setup=False)
    require(has(after, installed_label), f'Restart did not show the installed Build {code}')
    # PackageManager has already confirmed the upgrade. Explicitly refresh the real feed
    # after restart as well as verifying the installed version.
    after = checked_screen(lambda t: has(t, up_to_date), 'installed-version confirmation', args.output)
    click(reveal_action('Check for updates'), 'Check for updates')
    updates_summary()
    after = checked_screen(lambda t: has(t, installed_label) and has(t, up_to_date), f'Build {code} real up-to-date screen', args.output)
    save_ui(after, args.output / f'build{prior}-live-up-to-date.xml')
    receipt = dict(schema=1, result='PASS', source=candidate['source'], apk_sha256=candidate['apk_sha256'], baseline_code=prior, installed_code=code, live_github_discovery='PASS', live_download='PASS', android_installer='confirmed', restart_and_same_pin='PASS', up_to_date_screen='PASS', instrumentation='none', physical_fold='owner_confirmation_pending')
    if code in (101, 102, 103, 104, 105, 106, 107, 108, 109, 110):
        receipt['installed_apk_sha256'] = installed_apk(PACKAGE)
        require(receipt['installed_apk_sha256'] == candidate['apk_sha256'],
                f'Installed Build {code} bytes differ from the signed upgrade')
    if code in (102, 103, 104, 105, 106, 107, 108, 109, 110):
        verify_candidate_release(candidate, public_release(args.output), args.output)
        baseline_ids = {102: BUILD101_RELEASE, 103: BUILD102_RELEASE, 104: BUILD103_RELEASE, 105: BUILD104_RELEASE, 106: BUILD105_RELEASE, 107: BUILD106_RELEASE, 108: BUILD107_RELEASE, 109: BUILD108_RELEASE, 110: BUILD109_RELEASE}
        receipt.update(release_id=release['id'], baseline_release_id=baseline_ids[code],
                       baseline_sha256=candidate['baseline_sha256'])
    (args.output / 'live-upgrade.json').write_text(json.dumps(receipt, indent=2)+'\n')
    print(f'PASS: real public in-app update from Build {prior} to Build {code}, restart and Up to date', flush=True)

if __name__ == '__main__':
    try:
        main()
    except Exception:
        # Capture only this disposable CI emulator; never inspect an arbitrary device.
        if os.environ.get('GITHUB_ACTIONS') == 'true' and os.environ.get('GITHUB_REPOSITORY') == REPO:
            try:
                if adb('shell', 'getprop', 'ro.kernel.qemu') == '1':
                    destination = Path(sys.argv[sys.argv.index('--output') + 1])
                    destination.mkdir(parents=True, exist_ok=True)
                    (destination / 'host-disk.txt').write_text(subprocess.check_output(['df', '-h'], text=True))
                    for name, command in [('device-disk', ('shell', 'df', '-h')), ('device-crash', ('logcat', '-d', '-b', 'crash', '-t', '100')), ('installed-package', ('shell', 'dumpsys', 'package', PACKAGE))]:
                        try:
                            (destination / ('failure-' + name + '.txt')).write_text(adb(*command))
                        except Exception:
                            pass
                    save_ui(tree(), destination / 'failure-ui-redacted.xml')
            except Exception:
                pass  # Preserve the original failure and its traceback.
        raise




