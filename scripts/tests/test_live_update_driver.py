import importlib.util
from pathlib import Path
import unittest
from unittest.mock import Mock, call, patch
import xml.etree.ElementTree as ET

path = Path(__file__).resolve().parents[2]/'docs/build85/verify_live_build84.py'
spec = importlib.util.spec_from_file_location('live_update_driver', path)
driver = importlib.util.module_from_spec(spec)
spec.loader.exec_module(driver)

from novaos_build101_release_assets import PUBLISHED_SOURCE


class RealUpdateActions(unittest.TestCase):
    def test_published_101_uses_dual_scheme_verifier(self):
        from tempfile import TemporaryDirectory
        from io import BytesIO
        from hashlib import sha256
        raw = b"fixture"
        digest = sha256(raw).hexdigest()
        with TemporaryDirectory() as root, patch.object(driver.urllib.request, "urlopen", return_value=BytesIO(raw)), \
                patch("novaos_build102_release_assets.verify_assets") as verify:
            destination = Path(root) / "baseline.apk"
            driver.fetch_baseline_assets(destination, Path("tools"), "v2.1.1", {driver.APK: (1, len(raw), digest)}, digest)
            self.assertEqual(destination.read_bytes(), raw)
            verify.assert_called_once()
            self.assertEqual(verify.call_args.kwargs, {"baseline": True})

    def test_build99_starts_from_the_published_original_key_build97(self):
        candidate = {"tag": "v2.0.0", "version_code": 99, "baseline_code": 97,
                     "baseline_sha256": driver.BUILD97_DIGEST}
        self.assertEqual(("1.7.51", driver.fetch_build97), driver.baseline_for(candidate))
        with self.assertRaisesRegex(RuntimeError, "Wrong Build 97 baseline digest"):
            driver.baseline_for(dict(candidate, baseline_sha256="0" * 64))
        with self.assertRaisesRegex(RuntimeError, "Wrong release candidate"):
            driver.baseline_for(dict(candidate, baseline_code=98))

    def test_build102_requires_the_exact_published_build101_baseline(self):
        candidate = {'tag': 'v2.2.0', 'version_code': 102, 'baseline_code': 101,
                     'baseline_sha256': driver.BUILD101_DIGEST}
        self.assertEqual(('2.1.1', driver.fetch_build101), driver.baseline_for(candidate))
        with self.assertRaisesRegex(RuntimeError, 'Wrong Build 101 baseline digest'):
            driver.baseline_for(dict(candidate, baseline_sha256='0' * 64))
        with patch.object(driver, 'public_release', side_effect=[{}, {}]) as public, \
                patch.object(driver, 'fetch_baseline_assets') as download:
            with self.assertRaisesRegex(ValueError, 'Published Build 101 tag differs'):
                driver.fetch_build101(Path('unused'), Path('tools'), output=Path('reports'))
        self.assertEqual(public.call_args_list, [call(Path('reports'), f'releases/{driver.BUILD101_RELEASE}'),
                                                 call(Path('reports'), 'git/ref/tags/v2.1.1')])
        download.assert_not_called()

    def test_build101_baseline_readback_pins_all_original_assets_before_download(self):
        tag = 'v2.1.1'
        release = {'id': driver.BUILD101_RELEASE, 'tag_name': tag, 'draft': False, 'prerelease': False,
                   'assets': [dict(id=identity, name=name, size=size, state='uploaded', digest='sha256:' + digest,
                                   browser_download_url=driver.asset_url(tag, name))
                              for name, (identity, size, digest) in driver.BUILD101_ASSETS.items()]}
        ref = {'ref': 'refs/tags/v2.1.1', 'object': {'type': 'commit', 'sha': PUBLISHED_SOURCE}}
        target, tools, output = Path('apk'), Path('tools'), Path('reports')
        with patch.object(driver, 'public_release', side_effect=[release, ref]), \
                patch.object(driver, 'fetch_baseline_assets') as download:
            driver.fetch_build101(target, tools, output=output)
        download.assert_called_once_with(target, tools, tag, driver.BUILD101_ASSETS, driver.BUILD101_DIGEST)
        release['assets'][0] = dict(release['assets'][0], id=0)
        with patch.object(driver, 'public_release', side_effect=[release, ref]), \
                patch.object(driver, 'fetch_baseline_assets') as download:
            with self.assertRaisesRegex(ValueError, 'Published Build 101'):
                driver.fetch_build101(target, tools, output=output)
        download.assert_not_called()

    def test_build102_latest_release_uses_exact_id_tag_source_and_all_signed_assets(self):
        digests = {name: '1' * 64 for name in driver.BUILD101_ASSETS}
        candidate = {'tag': 'v2.2.0', 'version_code': 102, 'release_id': 525, 'source': 'a' * 40,
                     'apk_sha256': digests[driver.APK], 'asset_sha256': digests}
        assets = [{'name': name, 'digest': f'sha256:{digest}', 'state': 'uploaded',
                   'browser_download_url': driver.asset_url(candidate['tag'], name)} for name, digest in digests.items()]
        latest = {'id': candidate['release_id'], 'tag_name': candidate['tag'], 'draft': False,
                  'prerelease': False, 'assets': assets}
        ref = {'ref': 'refs/tags/v2.2.0', 'object': {'type': 'commit', 'sha': candidate['source']}}
        output = Path('reports')
        with patch.object(driver, 'public_release', return_value=ref) as public:
            driver.verify_candidate_release(candidate, latest, output)
            public.assert_called_once_with(output, 'git/ref/tags/v2.2.0')
            with self.assertRaisesRegex(RuntimeError, 'release ID differs'):
                driver.verify_candidate_release(candidate, dict(latest, id=526), output)
            with self.assertRaisesRegex(RuntimeError, 'asset inventory differs'):
                driver.verify_candidate_release(candidate, dict(latest, assets=assets[:-1]), output)
        with patch.object(driver, 'public_release', return_value=dict(ref, object={'type': 'commit', 'sha': 'b' * 40})):
            with self.assertRaisesRegex(RuntimeError, 'tag differs'):
                driver.verify_candidate_release(candidate, latest, output)

    def test_available_version_with_long_notes_scrolls_to_actual_download_action(self):
        summary = ET.fromstring('<hierarchy><node text="Installed"/><node text="1.7.41 · Build 87 available"/><node text="Long release notes"/></hierarchy>')
        action = ET.fromstring('<hierarchy><node text="Download update" enabled="true"/></hierarchy>')
        with patch.object(driver, 'tree', side_effect=[summary, action]), patch.object(driver, 'scroll') as scroll:
            self.assertIs(action, driver.reveal_action('Download update'))
            scroll.assert_called_once_with(summary)

    def test_missing_or_disabled_action_fails_instead_of_tapping_unobserved_coordinates(self):
        page = ET.fromstring('<hierarchy><node text="Download update" enabled="false"/></hierarchy>')
        with patch.object(driver, 'tree', return_value=page), patch.object(driver, 'scroll') as scroll, patch.object(driver, 'tap') as tap:
            with self.assertRaisesRegex(RuntimeError, 'real update action'):
                driver.reveal_action('Download update')
            self.assertEqual(12, scroll.call_count)
            tap.assert_not_called()

    def test_returns_to_installed_summary_after_scrolling_to_controls(self):
        controls = ET.fromstring('<hierarchy><node text="Check for updates"/></hierarchy>')
        summary = ET.fromstring('<hierarchy><node text="Installed"/><node text="1.7.41 · Build 87"/><node text="1.7.41 · Up to date"/></hierarchy>')
        with patch.object(driver, 'tree', side_effect=[controls, summary]), patch.object(driver, 'scroll') as scroll:
            self.assertIs(summary, driver.updates_summary())
            scroll.assert_called_once_with(controls, reverse=True)

    def test_recovery_waits_for_acknowledgement_and_the_enabled_compose_button(self):
        def page(checked, enabled):
            return ET.fromstring(f'<hierarchy><node text="{synthetic_key}"/><node checkable="true" checked="{checked}"/>'
                                 '<node class="android.widget.EditText"/><node text="Re-enter your saved recovery key"/>'
                                 f'<node clickable="true" enabled="{enabled}"><node text="Continue" enabled="true"/></node>'
                                 '</hierarchy>')

        synthetic_key = 'A' * 43
        before, checked, ready = page('false', 'false'), page('true', 'false'), page('true', 'true')
        destination = ET.fromstring('<hierarchy><node text="Enter NovaOS"/></hierarchy>')
        self.assertIsNone(driver.recovery_continue(checked))
        expected = [(checked, 'checked recovery acknowledgement'), (ready, 'enabled recovery Continue'),
                    (destination, 'completed recovery confirmation')]

        def observe(predicate, label):
            next_page, expected_label = expected.pop(0)
            self.assertEqual(expected_label, label)
            self.assertTrue(predicate(next_page))
            return next_page

        actions = Mock()
        with patch.object(driver, 'wait_for', side_effect=observe), patch.object(driver, 'tap', actions.tap), \
                patch.object(driver, 'enter_recovery_key', actions.enter):
            driver.complete_recovery_setup(before)
        self.assertEqual([], expected)
        self.assertEqual(actions.mock_calls, [
            call.tap(driver.recovery_checkbox(before)),
            call.enter(driver.fields(checked)[0], synthetic_key),
            call.tap(driver.recovery_continue(ready)),
        ])

    def test_recovery_key_uses_ordered_key_events_on_the_focused_field(self):
        field = ET.fromstring('<node class="android.widget.EditText" focused="true" />')
        page = ET.fromstring('<hierarchy><node class="android.widget.EditText" focused="true" /></hierarchy>')

        def observe(predicate, label):
            self.assertEqual('focused recovery confirmation field', label)
            self.assertTrue(predicate(page))
            return page

        with patch.object(driver, 'wait_for', side_effect=observe), patch.object(driver, 'tap') as tap, \
                patch.object(driver, 'adb') as adb, patch.object(driver.time, 'sleep'):
            driver.enter_recovery_key(field, 'aZ-_0')
        tap.assert_called_once_with(field)
        expected = [call('shell', 'input', '-d', '0', 'text', character) for character in 'aZ-_0']
        expected.append(call('shell', 'input', 'keyevent', 'KEYCODE_BACK'))
        self.assertEqual(expected, adb.call_args_list)


class Build103PublicUpdate(unittest.TestCase):
    def test_baseline_and_tag_must_both_match(self):
        candidate = dict(tag='v2.2.1', version_code=103, baseline_code=102, baseline_sha256=driver.BUILD102_DIGEST)
        self.assertEqual(driver.baseline_for(candidate), ('2.2.0', driver.fetch_build102))
        for change in (dict(baseline_code=101), dict(tag='v2.2.0'), dict(baseline_sha256='0'*64)):
            with self.assertRaises(RuntimeError):
                driver.baseline_for(dict(candidate, **change))
        with patch.object(driver, 'public_release', return_value={}), patch.object(driver, 'fetch_baseline_assets') as get:
            with self.assertRaisesRegex(ValueError, 'Published Build 102 tag differs'):
                driver.fetch_build102(Path('unused'), Path('tools'), output=Path('reports'))
            get.assert_not_called()

    def test_only_explicit_network_failure_retries_real_button_and_stops_after_three(self):
        error = ET.fromstring('<hierarchy><node text="Network error"/></hierarchy>')
        done = ET.fromstring('<hierarchy><node text="2.2.1 · Build 103 available"/></hierarchy>')
        expected = lambda ui: driver.has(ui, '2.2.1 · Build 103 available')
        for failures in (0, 1, 3, 4):
            with self.subTest(failures=failures), patch.object(driver, 'tree', side_effect=[error]*failures+[done]), \
                    patch.object(driver, 'save_ui'), patch.object(driver.time, 'sleep') as sleep, \
                    patch.object(driver, 'reveal_action', return_value=error), patch.object(driver, 'click') as click, \
                    patch.object(driver, 'updates_summary'):
                if failures == 4:
                    with self.assertRaisesRegex(RuntimeError, 'after three retries'):
                        driver.checked_screen(expected, 'discovery', Path('out'))
                else:
                    self.assertIs(driver.checked_screen(expected, 'discovery', Path('out')), done)
                self.assertEqual(click.call_args_list, [call(error, 'Check for updates')]*min(3, failures))
                self.assertEqual(sleep.call_args_list, [call(5), call(10), call(20)][:failures])

    def test_other_timeouts_are_not_retried(self):
        with patch.object(driver, 'wait_for', side_effect=RuntimeError('UI timeout')), patch.object(driver, 'click') as click:
            with self.assertRaisesRegex(RuntimeError, 'UI timeout'):
                driver.checked_screen(lambda view: False, 'discovery', Path('out'))
            click.assert_not_called()


if __name__ == '__main__':
    unittest.main()
