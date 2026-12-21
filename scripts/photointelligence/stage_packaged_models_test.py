import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from stage_packaged_models import admission_pins, stage, NOTICE_NAMES

class StageTest(unittest.TestCase):
    def test_pending_refused(self):
        with self.assertRaises(ValueError):
            admission_pins({"schema":1,"status":"pending"})

    def test_required_supplemental_notice_set_cannot_be_omitted(self):
        # Pure synthetic approval fixture, never the repository's pending manifest.
        manifest={
            "schema":1,"status":"approved",
            "approval":{"reviewer":"fixture","review_receipt":"fixture","source_commit":"a"*40},
            "model_sources":{
                "semantic":{"asset":"semantic-uint8.onnx","revision":"a2a8c6eaa2549ad66eb7c31b85022bf58273a26c","license":"MIT","export":"NovaOS reproducible source export v2","source_checkpoint_sha256":"9339ee3d736344d0ddcaa6c03edc9f89688f08caaea5401220885233da726fcc","source_config_sha256":"c586d856dbd5589b67525db9e791ee0917402405672c7773aead373efb7d7bca","export_recipe_commit":"380d0f6263940f1d00e42f401ef714fb71b46ad0","export_recipe_path":".github/scripts/novaos107_tinyclip_source_export_v2.py","size_bytes":24775439,"sha256":"6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"},
                "sensitive":{"revision":"0c26ec22111b83f106d72a55f611ec35962bcb65","upstream_revision":"0c26ec22111b83f106d72a55f611ec35962bcb65","license":"Apache-2.0","export":"NovaOS reproducible sensitive source export v1","source_checkpoint_sha256":"6bf2e0f64a1d20169736c2836e3a787b12379fdc08ba87f7d94a7a3d58eeefce","source_config_sha256":"ae848d1dca0aeccd38f2ebb4b1bb47219cdc7f34e3ddc50c8d6430abe74d79b4","export_recipe_commit":"566c30d28cbc60806fbbafe78fc6c1eb6d0e490d","export_recipe_path":".github/scripts/novaos107_sensitive_source_export.py","size_bytes":6637319,"sha256":"8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507","asset":"sensitive.onnx"},
                "tokenizer":{"revision":"9463a9c508a344c837ffefe9d724f3827bf2dc79","asset":"tokenizer.json","sha256":"6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"}
            },
            "required_notices":{name:"b"*64 for name in NOTICE_NAMES}
        }
        self.assertEqual(len(NOTICE_NAMES),30)
        self.assertEqual(len(admission_pins(manifest)),33)
        for key, wrong in {"revision":"9463a9c508a344c837ffefe9d724f3827bf2dc79","sha256":"10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a",
                           "source_checkpoint_sha256":"a"*64,"source_config_sha256":"c"*64,
                           "export_recipe_commit":"d"*40,"export_recipe_path":"other.py","size_bytes":24281512}.items():
            semantic=manifest["model_sources"]["semantic"]
            original=semantic[key]
            semantic[key]=wrong
            with self.assertRaises(ValueError): admission_pins(manifest)
            semantic[key]=original
        for key, wrong in {"revision":"8a2d1b7d93d38688c6f9a38767c16acd7de4280b","sha256":"20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d",
                           "upstream_revision":"f"*40,"source_checkpoint_sha256":"a"*64,"source_config_sha256":"c"*64,
                           "export_recipe_commit":"d"*40,"export_recipe_path":"other.py","size_bytes":6661897,"license":"MIT","export":"community"}.items():
            sensitive=manifest["model_sources"]["sensitive"]
            original=sensitive[key]
            sensitive[key]=wrong
            with self.assertRaises(ValueError): admission_pins(manifest)
            sensitive[key]=original
        for name in NOTICE_NAMES:
            old=manifest["required_notices"].pop(name)
            with self.assertRaises(ValueError): admission_pins(manifest)
            manifest["required_notices"][name]=old
        manifest["required_notices"]["unexpected.txt"] = "c"*64
        with self.assertRaises(ValueError): admission_pins(manifest)
        manifest["required_notices"].pop("unexpected.txt")
        manifest["required_notices"]["Eigen-Source-Availability.txt"] = None
        with self.assertRaises(ValueError): admission_pins(manifest)

    def test_verified_copy_and_no_overwrite(self):
        with tempfile.TemporaryDirectory() as td:
            root=Path(td); source=root/"source"; model=source/"photointelligence"
            (model/"licenses").mkdir(parents=True)
            data=b"synthetic manifest fixture"
            notice=b"synthetic licence fixture"
            (model/"semantic-uint8.onnx").write_bytes(data)
            (model/"licenses/TinyCLIP-MIT.txt").write_bytes(notice)
            pins={name:(len(v),len(v),hashlib.sha256(v).hexdigest())
                  for name,v in {"semantic-uint8.onnx":data,"licenses/TinyCLIP-MIT.txt":notice}.items()}
            out=root/"out"
            stage(source,out,pins)
            self.assertEqual((out/"photointelligence/semantic-uint8.onnx").read_bytes(),data)
            with self.assertRaises(ValueError):
                stage(source,out,pins)

    def test_mismatch_and_symlink_never_publish(self):
        with tempfile.TemporaryDirectory() as td:
            root=Path(td); source=root/"source"; model=source/"photointelligence"
            (model/"licenses").mkdir(parents=True)
            (model/"semantic-uint8.onnx").write_bytes(b"corrupt")
            pins={"semantic-uint8.onnx":(3,20,hashlib.sha256(b"correct").hexdigest())}
            out=root/"out"
            with self.assertRaises(ValueError):
                stage(source,out,pins)
            self.assertFalse(out.exists())
            (model/"semantic-uint8.onnx").unlink()
            elsewhere=root/"elsewhere"; elsewhere.write_bytes(b"correct")
            (model/"semantic-uint8.onnx").symlink_to(elsewhere)
            with self.assertRaises(OSError):
                stage(source,out,pins)
            self.assertFalse(out.exists())

if __name__=="__main__":
    unittest.main()
