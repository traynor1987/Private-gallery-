"""Focused regression for exact Build 113 recovery UI and 114 public release binding."""
import importlib.util
from pathlib import Path
import xml.etree.ElementTree as ET
from unittest import TestCase, main
from unittest.mock import patch
from hashlib import sha256
import json

path = Path(__file__).resolve().parents[2] / 'docs/build85/verify_live_build114.py'
spec = importlib.util.spec_from_file_location('verify_live_build114', path)
v = importlib.util.module_from_spec(spec)
spec.loader.exec_module(v)

def node(parent, **attrs):
    return ET.SubElement(parent, 'node', {**{'package': v.PACKAGE, 'enabled':'true', 'class':'android.view.View'}, **attrs})

def button(parent, label, bounds):
    b = node(parent, clickable='true', bounds=bounds)
    node(b, text=label, clickable='false')
    return b

def layout(*, bottom=False, acknowledged=False):
    root = ET.Element('hierarchy')
    pane = node(root, scrollable='true', bounds='[0,63][1080,1857]')
    if not bottom:
        node(pane, text='Recovery key')
        button(pane, 'Copy Recovery Key', '[79,877][519,1003]')
        button(pane, 'Paste Recovery Key', '[79,1509][529,1635]')
        node(pane, text='Confirm recovery key')
    else:
        node(pane, text='I have stored this recovery key securely.')
        node(pane, text='Recovery key pasted.')
        button(pane, 'Continue', '[79,700][1001,800]')
    node(pane, checkable='true', checked=str(acknowledged).lower(), clickable='true',
         bounds='[80,500][206,610]' if bottom else '[80,1825][206,1920]')
    return root

class LiveUpdater(TestCase):
    def test_build113_failed_layout_is_recognised(self):
        root=layout()
        self.assertTrue(v.is_recovery_setup(root))
        self.assertTrue(v.fully_visible(root,v.recovery_action(root,'Copy Recovery Key')))
        self.assertFalse(v.fully_visible(root,v.recovery_checkbox(root)))
        self.assertIsNone(v.recovery_action(root,'Continue'))

    def test_recovery_uses_actual_ui_and_scrolls_past_clipped_checkbox(self):
        top, bottom, checked = layout(), layout(bottom=True), layout(bottom=True,acknowledged=True)
        done=ET.Element('hierarchy')
        with patch.object(v,'tree', side_effect=[top,top,bottom,checked]), patch.object(v,'scroll') as scroll, patch.object(v,'tap') as tap, patch.object(v,'wait_for',return_value=done):
            v.complete_recovery_setup(top)
        scroll.assert_called_once()
        self.assertEqual(tap.call_count,4)
        self.assertEqual(tap.call_args_list[0].args[0],v.recovery_action(top,'Copy Recovery Key'))
        self.assertEqual(tap.call_args_list[1].args[0],v.recovery_action(top,'Paste Recovery Key'))
        self.assertEqual(tap.call_args_list[2].args[0],v.recovery_checkbox(bottom))
        self.assertEqual(tap.call_args_list[3].args[0],v.recovery_action(checked,'Continue'))

    def test_recovery_must_not_be_repeated_after_restart(self):
        with patch.object(v,'adb'),patch.object(v,'tree',return_value=layout()),patch.object(v,'complete_recovery_setup') as recovery:
            with self.assertRaisesRegex(RuntimeError,'Unexpected recovery setup'):
                v.open_updates(allow_setup=False)
            recovery.assert_not_called()

    def test_restore_access_is_not_setup(self):
        root=ET.Element('hierarchy')
        node(root,text='Recovery key')
        node(root,text='Restore access')
        self.assertFalse(v.is_recovery_setup(root))

    def test_candidate_binds_exact_approved_signed_hash(self):
        with patch.object(v,"BUILD114_MERGE",None), self.assertRaises(RuntimeError):
            v.verify_build114_candidate({})
        with patch.object(v,"BUILD114_MERGE","a"*40), patch.object(v,"BUILD114_DIGEST","b"*64):
            self.check_candidate_with_synthetic_pins()
    def check_candidate_with_synthetic_pins(self):
        d=v.BUILD114_DIGEST
        metadata=json.dumps(v.build114_metadata(d,'2.6.11',114),sort_keys=True,separators=(',',':'))+'\n'
        record=dict(tag='v2.6.11',version_code=114,baseline_code=113,previous_release_id=v.BUILD113_RELEASE,
                    baseline_sha256=v.BUILD113_DIGEST,source=v.BUILD114_MERGE,apk_sha256=d,release_id=987654321,
                    asset_sha256={v.APK:d,v.CHECKSUM:sha256(f'{d}  {v.APK}\n'.encode()).hexdigest(),
                                  v.METADATA:sha256(metadata.encode()).hexdigest()})
        v.verify_build114_candidate(record)
        for key in ('source','apk_sha256','baseline_sha256'):
            with self.subTest(key=key), self.assertRaises(RuntimeError):
                v.verify_build114_candidate({**record,key:'0'*64})
if __name__=='__main__': main()

