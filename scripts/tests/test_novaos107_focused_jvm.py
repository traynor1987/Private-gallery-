"""Synthetic fixtures only, no qualification claim."""
import copy
import json
import unittest
from hashlib import sha256
from xml.etree import ElementTree as ET
from novaos107_focused_jvm import CASES, CLASSES, REPORTS, verify

def fixture():
    raw={}
    for cls,name in zip(CLASSES,REPORTS):
        rows=[c.split("#")[1] for c in CASES if c.startswith(cls+"#")]
        s=ET.Element("testsuite",name=cls,tests=str(len(rows)),failures="0",errors="0",skipped="0")
        for case in rows: ET.SubElement(s,"testcase",classname=cls,name=case)
        raw[name]=ET.tostring(s)
    raw["jvm-inventory.json"]=json.dumps({"count":13,"cases":sorted(CASES),"failures":0,"errors":0,"skipped":0,
        "report_sha256":{n:sha256(raw[n]).hexdigest() for n in REPORTS}}).encode()
    return raw

class FocusedJvmTest(unittest.TestCase):
    def test_exact_inventory_is_focused_not_full(self):
        r=verify(fixture())
        self.assertEqual(r["focused_jvm_cases"],sorted(CASES))
        self.assertFalse(r["full_jvm_claim"])
    def test_failed_skipped_wrong_duplicate_report_fails(self):
        for old,new in ((b'failures="0"',b'failures="1"'),(b'skipped="0"',b'skipped="1"'),
                        (b'classname=',b'invalid='),(b'</testsuite>',b'<testcase/><system-out>secret</system-out></testsuite>')):
            m=fixture(); m[REPORTS[0]]=m[REPORTS[0]].replace(old,new,1)
            with self.assertRaises(ValueError): verify(m)
    def test_wrong_digest_or_inventory_boolean_fails(self):
        for key,value in (("count",True),("skipped",False),("report_sha256",{})):
            m=fixture(); j=json.loads(m["jvm-inventory.json"]);j[key]=value
            m["jvm-inventory.json"]=json.dumps(j).encode()
            with self.assertRaises(ValueError):verify(m)
    def test_missing_report_fails(self):
        m=fixture(); del m[REPORTS[0]]
        with self.assertRaises(ValueError):verify(m)

if __name__=="__main__": unittest.main()
