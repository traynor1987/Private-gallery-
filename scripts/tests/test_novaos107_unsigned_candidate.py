#!/usr/bin/env python3
import importlib.util
import os
import subprocess
import pathlib
import tempfile
import unittest
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("candidate", ROOT / "verify_novaos107_unsigned_candidate.py")
candidate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(candidate)
XML = b'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="uk.co.traynor.privategallery" android:versionCode="113" android:versionName="2.6.10"><application android:allowBackup="false"><activity android:name=".Example" android:exported="false"/></application></manifest>'


class UnsignedCandidateTest(unittest.TestCase):
    def test_exact_manifest_contract(self):
        self.assertEqual(len(candidate.manifest_contract(XML, XML)), 64)
        for changed in [XML.replace(b'113', b'106'), XML.replace(b'allowBackup="false"', b'allowBackup="true"'),
                        XML.replace(b'exported="false"', b'exported="true"'),
                        XML.replace(b'<application ', b'<application android:debuggable="true" '),
                        XML.replace(b'<application ', b'<application android:testOnly="true" ')]:
            with self.subTest(changed=changed), self.assertRaises(ValueError):
                candidate.manifest_contract(changed, XML)

    def test_source_contract_cannot_be_replaced_by_unreviewed_manifest(self):
        source = b'<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application android:allowBackup="false"><activity android:name=".Example" android:exported="false"/></application></manifest>'
        self.assertEqual(candidate.verify_source_declarations(XML, [source]), 1)
        normalized = XML.replace(b'.Example', b'uk.co.traynor.privategallery.Example')
        self.assertEqual(candidate.verify_source_declarations(normalized, [source]), 1)
        with self.assertRaises(ValueError):
            candidate.verify_source_declarations(XML.replace(b'exported="false"', b'exported="true"'), [source])

    def test_decoded_manifest_enum_equivalence_is_exact_and_attribute_scoped(self):
        source = b'<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application android:allowBackup="false"><service android:name=".Service" android:foregroundServiceType="specialUse" android:exported="false"/><activity android:name=".Activity" android:launchMode="singleTask" android:configChanges="orientation|screenSize|smallestScreenSize|screenLayout|keyboardHidden|density" android:exported="false"/></application></manifest>'
        decoded = source.replace(b'specialUse', b'0x40000000').replace(b'singleTask', b'2').replace(b'orientation|screenSize|smallestScreenSize|screenLayout|keyboardHidden|density', b'0x1da0')
        self.assertEqual(candidate.verify_source_declarations(decoded, [source]), 2)
        for a, b in [(b'0x40000000', b'0x40000001'), (b'0x1da0', b'0x1da1'), (b'launchMode="2"', b'launchMode="1"'), (b'exported="false"', b'exported="true"')]:
            with self.subTest(a=a), self.assertRaises(ValueError):
                candidate.verify_source_declarations(decoded.replace(a,b), [source])
        with self.assertRaises(ValueError):
            candidate.manifest_contract(XML.replace(b'exported="false"', b'exported="true"'), XML)

    def test_generated_config_rejects_test_flags_and_extra_fields(self):
        fields = {"DEBUG": "false", "APPLICATION_ID": '"uk.co.traynor.privategallery"',
                  "BUILD_TYPE": '"unsignedProductionCandidate"', "VERSION_CODE": "113", "VERSION_NAME": '"2.6.10"',
                  "NOVAOS_SOURCE_BUILD": "113", "HIDDEN_PROTOTYPE": "false", "HIDDEN_ENABLED": "true",
                  "NOVAOS_TEST_EDITION": "false", "ACCEPTANCE_BROWSER_DIAGNOSTICS": "false"}
        text = "package uk.co.traynor.privategallery;\n" + "\n".join("public static final " +
            ("String" if value.startswith('"') else "boolean" if value in ("true", "false") else "int") +
            " " + key + " = " + value + ";" for key, value in fields.items())
        candidate.verify_generated_build_config(text)
        with self.assertRaises(ValueError):
            candidate.verify_generated_build_config(text.replace("NOVAOS_TEST_EDITION = false", "NOVAOS_TEST_EDITION = true"))
        with self.assertRaises(ValueError):
            candidate.verify_generated_build_config(text + "\npublic static final int EXTRA = 1;")

    def test_unsigned_zip_rejects_signature_and_extra_model(self):
        with tempfile.TemporaryDirectory() as directory:
            path = pathlib.Path(directory) / "synthetic.apk"
            def write(extra=None, bytes_=b""):
                with zipfile.ZipFile(path, "w") as archive:
                    for member in candidate.ALLOWED_WEIGHTS:
                        archive.writestr(member, b"fixture only")
                    archive.writestr("lib/arm64-v8a/sample.so", b"fixture")
                    if extra:
                        archive.writestr(extra, bytes_)
            write()
            self.assertEqual(candidate.verify_unsigned_zip(path), ["arm64-v8a"])
            for extra, data in [("META-INF/TEST.SF", b"signature"), ("META-INF/TEST.RSA", b"signature"),
                                ("bad.pt", b"unapproved"), ("lib/arm64-v8a/libprivate_gallery_ai.so", b"retired"),
                                ("anything.bin", candidate.MAGIC)]:
                write(extra, data)
                with self.subTest(extra=extra), self.assertRaises(ValueError):
                    candidate.verify_unsigned_zip(path)
            with zipfile.ZipFile(path, "w") as archive:
                archive.writestr("empty", b"fixture")
            with self.assertRaises(ValueError):
                candidate.verify_unsigned_zip(path)


class ExactJava(unittest.TestCase):
 def run_case(self, *, version='17.0.21.1', runtime='17.0.21.1+2', vm='17.0.21.1+2', vendor='Eclipse Adoptium', vm_vendor='Eclipse Adoptium', home_override=None, duplicate=False, missing=False, bad_path=False, symlink=False, ambient=False, unset_home=False, tamper=False):
  with tempfile.TemporaryDirectory() as s:
   here=pathlib.Path(s); home=here/'jdk'; bin=home/'bin'; bin.mkdir(parents=True); j=bin/'java'
   props=f"java.home = {home_override or home}\njava.version = {version}\njava.runtime.version = {runtime}\njava.vm.version = {vm}\njava.vendor = {vendor}\njava.vm.vendor = {vm_vendor}\n"
   if duplicate: props+='java.version = 17.0.21.1\n'
   if missing: props=props.replace('java.vm.vendor = Eclipse Adoptium\n','')
   def fake_java(path,content):
    path.write_text('#!/usr/bin/env bash\ncat >&2 <<\'PROPS\'\n'+content+'PROPS\n')
    path.chmod(0o755)
   if symlink: outside=here/'outside-java';fake_java(outside,props);j.symlink_to(outside)
   else: fake_java(j,props)
   env={k:v for k,v in os.environ.items() if k not in ('GRADLE_OPTS','JAVA_OPTS','JDK_JAVA_OPTIONS','JAVA_TOOL_OPTIONS','_JAVA_OPTIONS','JAVA_HOME')}
   if not unset_home: env['JAVA_HOME']=str(home)
   if ambient: env['JAVA_TOOL_OPTIONS']='-Djava.version=17.0.21.1'
   if bad_path:
    b=here/'other';b.mkdir();fake_java(b/'java','wrong java runtime\n');env['PATH']=str(b)+':'+env['PATH']
   (home/'lib').mkdir(); (home/'release').write_bytes(b'fixture-release'); (home/'lib/modules').write_bytes(b'fixture-modules')
   helper=ROOT / 'run_novaos107_unsigned_candidate.sh'
   raw=helper.read_text()
   start=raw.index('require_exact_java17() {')
   end=raw.index('\n}\n',start)+3
   import hashlib
   helper_text=raw[start:end]
   # Substitute fixture hashes only in the extracted local test code.
   for expected,file in zip(["3dcf7fa88c1e234112c5427e63525986748ca1b4d5b91bd335eef7b47a40397b","c561f8faf179d99738edff775993c5363f9d5166778831fef7d362c7936dd70f","4ac99862eab73c94d3f7fe4d76c84c3f618714cedf36b40e29f05fdedf0cfe2a"],(home/'release',j,home/'lib/modules')):
    helper_text=helper_text.replace(expected,hashlib.sha256(file.read_bytes()).hexdigest())
   if tamper: (home/'lib/modules').write_bytes(b'tampered')
   return subprocess.run(['bash','-eo','pipefail','-c',helper_text+'\nrequire_exact_java17'],env=env,text=True,capture_output=True)
 def test_tampered_modules(self): self.assertNotEqual(self.run_case(tamper=True).returncode,0)
 def test_prior_cached_version(self): self.assertNotEqual(self.run_case(version='17.0.21',runtime='17.0.21+2',vm='17.0.21+2').returncode,0)
 def test_exact(self): self.assertEqual(self.run_case().returncode,0)
 def test_unobserved_lts_suffix(self): self.assertNotEqual(self.run_case(runtime='17.0.21.1+2-LTS',vm='17.0.21.1+2-LTS').returncode,0)
 def test_path_canonical(self): self.assertEqual(self.run_case(bad_path=True).returncode,0)
 def test_wrong_version(self): self.assertNotEqual(self.run_case(version='17.0.20').returncode,0)
 def test_wrong_build(self): self.assertNotEqual(self.run_case(runtime='17.0.21.1+20').returncode,0)
 def test_wrong_vm(self): self.assertNotEqual(self.run_case(vm='17.0.21.1+3').returncode,0)
 def test_vendor(self): self.assertNotEqual(self.run_case(vendor='Oracle').returncode,0)
 def test_wrong_vm_vendor(self): self.assertNotEqual(self.run_case(vm_vendor='Oracle').returncode,0)
 def test_wrong_home(self): self.assertNotEqual(self.run_case(home_override='/too/late').returncode,0)
 def test_duplicate(self): self.assertNotEqual(self.run_case(duplicate=True).returncode,0)
 def test_missing(self): self.assertNotEqual(self.run_case(missing=True).returncode,0)
 def test_symlink(self): self.assertNotEqual(self.run_case(symlink=True).returncode,0)
 def test_ambient(self): self.assertNotEqual(self.run_case(ambient=True).returncode,0)
 def test_unset_home(self): self.assertNotEqual(self.run_case(unset_home=True).returncode,0)

if __name__ == "__main__":
    unittest.main()

