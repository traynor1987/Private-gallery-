#!/usr/bin/env python3
"""Public DEBUG fixture TLS identities; never APK signing keys or release trust.

The reserved-domain names and public keys stay reproducible. --onion-host creates
an exact-hostname leaf for the isolated179 HTTPS onion fixture using the same
already-public DEBUG fixture CA. No hostname verification bypass is provided.
"""
import argparse
import datetime
import hashlib
from pathlib import Path
import re
from cryptography import x509
from cryptography.hazmat.primitives import hashes,serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID,ExtendedKeyUsageOID


CA_SEED=b'PrivateGallery publicly reproducible CI TLS fixture never production'
LEAF_SEED=b'PrivateGallery publicly reproducible CI TLS leaf never production'


def _key(seed):
    return ec.derive_private_key(int.from_bytes(hashlib.sha256(seed).digest(),'big'),ec.SECP256R1())


def generate(root,onion_host=None,trusted_ca=None):
    if onion_host is not None and re.fullmatch(r'[a-z2-7]{56}\.onion',onion_host) is None:
        raise ValueError('Require one exact lowercase v3 onion hostname')
    root=Path(root)
    # Deliberately public seeds: DEBUG-only controlled synthetic testing. The
    # leaf has its own identity; reusing the CA key as the leaf key produced an
    # ambiguous chain in Android WebView's TLS path.
    ca_key=_key(CA_SEED)
    leaf_key=_key(LEAF_SEED)
    name=x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,'Private Gallery CI fixture CA - NEVER PRODUCTION')])
    start=datetime.datetime(2026,1,1,tzinfo=datetime.timezone.utc)
    end=datetime.datetime(2036,1,1,tzinfo=datetime.timezone.utc)
    generated_ca=(x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(ca_key.public_key()).serial_number(17624401).not_valid_before(start).not_valid_after(end)
        .add_extension(x509.BasicConstraints(ca=True,path_length=0),critical=True)
        .add_extension(x509.SubjectKeyIdentifier.from_public_key(ca_key.public_key()),critical=False)
        .add_extension(x509.KeyUsage(digital_signature=False,content_commitment=False,key_encipherment=False,data_encipherment=False,key_agreement=False,key_cert_sign=True,crl_sign=True,encipher_only=None,decipher_only=None),critical=True)
        .sign(ca_key,hashes.SHA256()))
    if trusted_ca is None:
        ca=generated_ca
        ca_pem=ca.public_bytes(serialization.Encoding.PEM)
    else:
        ca_pem=Path(trusted_ca).read_bytes()
        ca=x509.load_pem_x509_certificate(ca_pem)
        expected=ca_key.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
        actual=ca.public_key().public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)
        try:
            constraints=ca.extensions.get_extension_for_class(x509.BasicConstraints).value
            usage=ca.extensions.get_extension_for_class(x509.KeyUsage).value
            identifier=ca.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value
        except x509.ExtensionNotFound as error:
            raise ValueError('Trusted DEBUG fixture CA is missing its strict certificate profile') from error
        expected_identifier=x509.SubjectKeyIdentifier.from_public_key(ca_key.public_key()).digest
        if ca.subject!=name or ca.issuer!=name or expected!=actual or constraints!=x509.BasicConstraints(ca=True,path_length=0) or not usage.key_cert_sign or not usage.crl_sign or identifier.digest!=expected_identifier:
            raise ValueError('Trusted DEBUG fixture CA does not match the public fixture authority')
    host=onion_host or 'fixture.invalid'
    hosts=[host] if onion_host else ['fixture.invalid','*.fixture.invalid']
    serial=(int.from_bytes(hashlib.sha256(host.encode()).digest()[:20],'big')>>1) if onion_host else 17624402
    leaf=(x509.CertificateBuilder().subject_name(x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,host)])).issuer_name(name).public_key(leaf_key.public_key()).serial_number(serial).not_valid_before(start).not_valid_after(end)
        .add_extension(x509.BasicConstraints(ca=False,path_length=None),critical=True)
        .add_extension(x509.SubjectAlternativeName([x509.DNSName(value) for value in hosts]),critical=False)
        .add_extension(x509.ExtendedKeyUsage([ExtendedKeyUsageOID.SERVER_AUTH]),critical=False)
        .add_extension(x509.SubjectKeyIdentifier.from_public_key(leaf_key.public_key()),critical=False)
        .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(ca_key.public_key()),critical=False)
        .add_extension(x509.KeyUsage(digital_signature=True,content_commitment=False,key_encipherment=False,data_encipherment=False,key_agreement=False,key_cert_sign=False,crl_sign=False,encipher_only=None,decipher_only=None),critical=True)
        .sign(ca_key,hashes.SHA256()))
    root.mkdir(parents=True,exist_ok=True)
    private=root/'fixture.key'
    private.write_bytes(leaf_key.private_bytes(serialization.Encoding.PEM,serialization.PrivateFormat.PKCS8,serialization.NoEncryption()))
    private.chmod(0o600)
    # Serve the complete exact DEBUG chain selected by the app manifest. The
    # root remains public test material and never enters the release variant.
    (root/'fixture.crt').write_bytes(leaf.public_bytes(serialization.Encoding.PEM)+ca_pem)
    (root/'fixture-ca.crt').write_bytes(ca_pem)
    return {'key':private,'certificate':root/'fixture.crt','ca':root/'fixture-ca.crt'}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root',type=Path)
    parser.add_argument('--onion-host')
    parser.add_argument('--trusted-ca',type=Path)
    args=parser.parse_args()
    try:generate(args.root,args.onion_host,args.trusted_ca)
    except ValueError as error:parser.error(str(error))

if __name__=='__main__':main()
