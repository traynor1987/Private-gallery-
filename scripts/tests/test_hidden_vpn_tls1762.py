import subprocess,sys,tempfile,unittest,xml.etree.ElementTree as ET
from pathlib import Path
from cryptography import x509
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import ec

class HiddenVpnTlsFixtureTest(unittest.TestCase):
 def test_runtime_leaf_verifies_against_debug_only_public_fixture_anchor(self):
  with tempfile.TemporaryDirectory() as folder:
   anchor=Path('app/src/debug/res/raw/hidden_vpn_fixture_ca.crt')
   subprocess.run([sys.executable,'scripts/create_hidden_vpn_fixture_tls1762.py',folder,'--trusted-ca',str(anchor)],check=True)
   trusted=x509.load_pem_x509_certificate(anchor.read_bytes())
   chain=(Path(folder)/'fixture.crt').read_bytes()
   leaf=x509.load_pem_x509_certificate(chain)
   private=serialization.load_pem_private_key((Path(folder)/'fixture.key').read_bytes(),None)
   trusted.public_key().verify(leaf.signature,leaf.tbs_certificate_bytes,ec.ECDSA(leaf.signature_hash_algorithm))
   names=leaf.extensions.get_extension_for_class(x509.SubjectAlternativeName).value.get_values_for_type(x509.DNSName)
   self.assertEqual({'fixture.invalid','*.fixture.invalid'},set(names))
   self.assertNotEqual(trusted.subject,leaf.subject)
   self.assertEqual(2,chain.count(b'-----BEGIN CERTIFICATE-----'))
   self.assertEqual(anchor.read_bytes(),(Path(folder)/'fixture-ca.crt').read_bytes())
   leaf_public=leaf.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
   private_public=private.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
   anchor_public=trusted.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
   self.assertEqual(leaf_public,private_public)
   self.assertNotEqual(leaf_public,anchor_public)
   anchor_usage=trusted.extensions.get_extension_for_class(x509.KeyUsage).value
   self.assertTrue(anchor_usage.key_cert_sign);self.assertTrue(anchor_usage.crl_sign)
   self.assertEqual(x509.SubjectKeyIdentifier.from_public_key(trusted.public_key()).digest,trusted.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value.digest)
   leaf_usage=leaf.extensions.get_extension_for_class(x509.KeyUsage).value
   self.assertTrue(leaf_usage.digital_signature);self.assertFalse(leaf_usage.key_cert_sign)
   self.assertEqual(x509.AuthorityKeyIdentifier.from_issuer_public_key(trusted.public_key()).key_identifier,leaf.extensions.get_extension_for_class(x509.AuthorityKeyIdentifier).value.key_identifier)
   subprocess.run(['openssl','verify','-x509_strict','-CAfile',str(anchor),str(Path(folder)/'fixture.crt')],check=True)
 def test_public_fixture_trust_stays_out_of_release_and_inside_debug_fixture_domains(self):
  main=Path('app/src/main/res/xml/hidden_network_security.xml').read_text()
  self.assertNotIn('hidden_vpn_fixture_ca',main);self.assertNotIn('fixture.invalid',main)
  # Follow the manifest-selected resource, not an unused similarly named XML.
  application=ET.parse('app/src/debug/AndroidManifest.xml').getroot().find('application')
  selected=application.get('{http://schemas.android.com/apk/res/android}networkSecurityConfig')
  self.assertTrue(selected.startswith('@xml/'))
  root=ET.parse(Path('app/src/debug/res/xml')/(selected.split('/')[-1]+'.xml')).getroot()
  config=[item for item in root.findall('domain-config') if item.find('trust-anchors') is not None]
  domains={node.text for item in config for node in item.findall('domain')}
  self.assertEqual({'onion','fixture.invalid'},domains)
  self.assertTrue(all(any(cert.get('src')=='@raw/hidden_vpn_fixture_ca' for cert in item.find('trust-anchors').findall('certificates')) for item in config))

if __name__=='__main__':unittest.main()
