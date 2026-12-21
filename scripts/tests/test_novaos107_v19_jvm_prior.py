"""Synthetic negative tests; no artifact or GitHub authentication granted."""
import io
import json
import unittest
from unittest.mock import Mock
from zipfile import ZipFile, ZipInfo
import novaos107_v19_jvm_prior as v

def members():
    out=dict(v.HOST)
    out.update({"provenance.txt":(f"run={v.RUN}\nattempt=1\nwrapper={v.WRAPPER}\nsource={v.SOURCE}\nsource_tree={v.TREE}\n"
        "scope=V19 FOCUSED MEMORY/TASKS/NOTES DEVELOPMENT COMPILE AND HOST ONLY; V14/V15/V16/V18 PASSING RECEIPTS RETAINED; V19 FOCUSED JVM 13\n"+
        "".join(v.WRAPPER_DIGESTS[p]+"  "+p+"\n" for p in (v.HELPER,v.WORKFLOW_PATH,v.INVENTORY))).encode(),
      "jvm-inventory.txt":("\n".join(v.CASES)+"\n").encode(),
      "android17-sdk.json":json.dumps({"api_level":37,"platform":"android-37.1","preview":False}).encode(),
      "model-package-fixtures.txt":b"Ran 12 tests in 0.01s\n\nOK\n",
      "cloud-memory-host.txt":b"Ran 63 tests in 0.01s\n\nOK\n",
      "missing-runtime-refusal.txt":b"ValueError: Runtime AAR digest differs from approved diagnostic\n"})
    return out

def archive(m,extra=None):
    out=io.BytesIO()
    with ZipFile(out,"w") as z:
        for k,b in m.items(): z.writestr(k,b)
        if extra: z.writestr(*extra)
    return out.getvalue()

def git_fixture():
    committed=lambda sha,tree,parents: {"sha":sha,"tree":{"sha":tree},"parents":[{"sha":p} for p in parents]}
    delta=lambda wanted,status: {"status":"ahead","ahead_by":1,"behind_by":0,"total_commits":1,
         "files":[{"filename":k,"sha":d,"status":status} for k,d in wanted.items()]}
    return {f"git/commits/{v.SOURCE}":committed(v.SOURCE,v.TREE,[]),
      f"git/commits/{v.SUCCESSOR}":committed(v.SUCCESSOR,v.SUCCESSOR_TREE,[v.SOURCE]),
      f"git/commits/{v.WRAPPER}":committed(v.WRAPPER,v.WRAPPER_TREE,[v.SOURCE]),
      f"compare/{v.SOURCE}...{v.SUCCESSOR}":delta(v.SUCCESSOR_DELTA,"modified"),
      f"compare/{v.SOURCE}...{v.WRAPPER}":delta(v.BLOBS,"added")}

class PriorJVM(unittest.TestCase):
    def test_partial_content_never_full_and_exact_artifact_pin_rejects_synthetic(self):
        raw=archive(members());r=v.parse_content(raw)
        self.assertEqual(r["focused_jvm_cases"],13)
        self.assertFalse(r["full_security_prerequisite_satisfied"])
        self.assertFalse(r["v20_compiled"])
        with self.assertRaisesRegex(ValueError,"artifact bytes"):v.verify_content(raw)

    def test_wrong_or_missing_members_and_case_identity(self):
        for name,content in [("provenance.txt",b"wrong"),("jvm-inventory.txt",b"wrong"),
                             ("android-compile.txt",b"Android executed"),("cloud-memory-host.txt",b"FAILED")]:
            m=members();m[name]=content
            with self.subTest(name=name),self.assertRaises(ValueError):v.parse_content(archive(m))
        m=members();del m["jvm-inventory.txt"]
        with self.assertRaises(ValueError):v.parse_content(archive(m))
        with self.assertRaises(ValueError):v.parse_content(archive(members(),("apk",b"not allowed")))
        z=ZipInfo("extra");z.create_system=3;z.external_attr=0o120777<<16
        with self.assertRaises(ValueError):v.parse_content(archive(members(),(z,b"symlink")))

    def test_git_delta_exact_successor_and_wrapper(self):
        d=git_fixture();api=Mock();api.get.side_effect=d.__getitem__
        scope={"product_source":v.SUCCESSOR,"product_tree":v.SUCCESSOR_TREE}
        v.validate_git(api,scope)
        with self.assertRaisesRegex(ValueError,"Not exact V20"):
            v.validate_git(api,{**scope,"product_source":v.SOURCE})
        for key in (f"compare/{v.SOURCE}...{v.SUCCESSOR}",f"compare/{v.SOURCE}...{v.WRAPPER}"):
            d=git_fixture();api.get.side_effect=d.__getitem__
            d[key]["files"][0]["sha"]="0"*40
            with self.assertRaisesRegex(ValueError,"Git delta"):v.validate_git(api,scope)
        d=git_fixture();api.get.side_effect=d.__getitem__
        d[f"git/commits/{v.SUCCESSOR}"]["parents"]=[]
        with self.assertRaisesRegex(ValueError,"source, parent or tree"):v.validate_git(api,scope)

if __name__=="__main__":unittest.main()
