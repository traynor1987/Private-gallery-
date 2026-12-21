"""Compare an Eigen-only reconstructed vcpkg installation against pinned source."""
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import tarfile
import sys

REF = '1d8b82b0740839c0de7f1242a3585e3390ff5f33'
ARCHIVE_SHA256 = 'c8adb6532fbfacd2ec1418c66404159b00c34d855bdc19cefa1f0db0e5e0aa5f'
ARCHIVE_SHA512 = '26a0d86ece9a28c93d64ee3e6ff96276b096a80e34fa2f3c474638824ffa2c56e582d9b2b9ffbb73b18a28b4828b827654b65a3471bc83505c48feab26fb836d'
ABI = {'x64-android':'616a64cab8fd907bbfc54e140b5f0659670abc35267406f35763bb8a25968da2',
       'arm64-android':'9a2d11f691ae03e085dd84f4ffe51ddac18a6a84ededc7d0970082faf0138c7a'}
PORTFILE = 'fb2304afbb8f71650c255926732de8aa6f55f7dba9abcf3a318b741f794fd402'
VCPKG_TOOL = 'd76b8c880b8999ae64d9adb9c3bc8217a7e9b08644a3a60e628e9e42a47ade5f'

def require(value, detail):
    if not value:
        raise ValueError(detail)

def digest(path, algorithm='sha256'):
    require(path.is_file() and not path.is_symlink(), 'Nonregular file')
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, algorithm).hexdigest()

def covered(name):
    return (name.startswith('Eigen/') or name.startswith('unsupported/Eigen/')
            or name == 'signature_of_eigen3_matrix_library')

def inventory(archive, include):
    require(include.is_dir() and not include.is_symlink(), 'Missing include root')
    copies = {'conventional':{}, 'eigen3':{}}
    for path in include.rglob('*'):
        require(not path.is_symlink(), 'Symlink in installed include')
        if path.is_dir():
            continue
        rel = path.relative_to(include).as_posix()
        group = 'eigen3' if rel.startswith('eigen3/') else 'conventional'
        name = rel.removeprefix('eigen3/') if group == 'eigen3' else rel
        require(covered(name), 'Unexpected file outside Eigen header scope: '+rel)
        require(path.stat().st_size <= 10_000_000, 'Installed header exceeds size bound')
        copies[group][name] = digest(path)
    require(copies['eigen3'] and copies['conventional'], 'Empty Eigen header installation')
    expected = set(copies['eigen3']) | set(copies['conventional'])
    require(len(expected) <= 10000, 'Header inventory exceeds bound')
    source = {}
    roots = set()
    seen = set()
    with tarfile.open(archive, 'r:gz') as tar:
        for member in tar:
            name = PurePosixPath(member.name)
            require(not name.is_absolute() and len(name.parts) and '..' not in name.parts, 'Unsafe archive path')
            roots.add(name.parts[0])
            require(len(roots)==1 and len(seen)<50000 and member.name not in seen, 'Ambiguous archive')
            seen.add(member.name)
            relative = PurePosixPath(*name.parts[1:]).as_posix()
            if relative not in expected:
                continue
            require(member.isfile() and member.size <= 10_000_000 and relative not in source, 'Nonregular or ambiguous source header')
            with tar.extractfile(member) as stream:
                source[relative] = hashlib.file_digest(stream, 'sha256').hexdigest()
    differences=[]
    for name in sorted(expected):
        row={'path':name,'upstream_sha256':source.get(name),
             'conventional_sha256':copies['conventional'].get(name),'eigen3_sha256':copies['eigen3'].get(name)}
        if None in row.values() or len(set(list(row.values())[1:])) != 1:
            differences.append(row)
    manifest = json.dumps([{'path':n,'sha256':copies['eigen3'][n]} for n in sorted(copies['eigen3'])],sort_keys=True,separators=(',',':')).encode()
    return {'unique_installed_paths':len(expected),'conventional_file_count':len(copies['conventional']),
            'eigen3_file_count':len(copies['eigen3']),'unchanged_both_copies':len(expected)-len(differences),
            'eigen3_inventory_sha256':hashlib.sha256(manifest).hexdigest(),'differences':differences}

def status_eigen(status, triplet):
    rows=[]
    for stanza in status.read_text().split('\n\n'):
        if stanza.startswith('Package: eigen3\n'):
            row=dict(line.split(': ',1) for line in stanza.splitlines() if ': ' in line and not line.startswith(' '))
            if row.get('Architecture') == triplet:
                rows.append(row)
    require(len(rows)==1, 'Missing or duplicate Eigen package status')
    row=rows[0]
    require(row.get('Version')=='3.4.0' and row.get('Port-Version')=='5' and row.get('Status')=='install ok installed','Wrong Eigen installation')
    return row.get('Abi')

def main(root, out):
    require(sys.flags.optimize==0,'Optimized mode refused')
    archive=root/'downloads'/f'libeigen-eigen-{REF}.tar.gz'
    require(archive.stat().st_size <= 20_000_000,'Archive beyond size bound')
    require(digest(archive)==ARCHIVE_SHA256 and digest(archive,'sha512')==ARCHIVE_SHA512,'Upstream archive pin mismatch')
    require(digest(root/'vcpkg/vcpkg')==VCPKG_TOOL,'Unexpected vcpkg tool')
    require(digest(root/'ort/cmake/vcpkg-ports/eigen3/portfile.cmake')==PORTFILE,'Unexpected portfile')
    results={}
    for triplet,pin in ABI.items():
        install=root/('snapshot-'+triplet)
        package=install/triplet
        abi_info=digest(package/'share/eigen3/vcpkg_abi_info.txt')
        status_abi=status_eigen(install/'vcpkg/status',triplet)
        require(abi_info==pin and status_abi==pin,'Reconstructed Eigen ABI differs from prior exact V5/V8 status: '+triplet)
        result=inventory(archive,package/'include')
        require(result['unique_installed_paths']>500,'Unexpectedly small Eigen inventory')
        results[triplet]={'vcpkg_abi_sha256':abi_info,**result}
    all_equal=(all(not r['differences'] for r in results.values()) and len({r['eigen3_inventory_sha256'] for r in results.values()})==1)
    report={'scope':'RECONSTRUCTED_EIGEN_ONLY_HEADER_COMPARISON_NOT_BINARY_OR_ADMISSION_ATTESTATION',
            'prior_v8_run':50649159461,'prior_v8_native_artifact_sha256':'c0b48a9ced0dbd985bb54491bc172a4665a4c61576cf2209f6d5de6fb70b45fe','wrapper_sha':os.environ['GITHUB_SHA'],'source_ref':REF,'archive_sha256':ARCHIVE_SHA256,'archive_sha512':ARCHIVE_SHA512,
            'portfile_sha256':PORTFILE,'vcpkg_tool_sha256':VCPKG_TOOL,'release_admitted':False,
            'triplets':results,'decision':'UNCHANGED_INSTALLED_HEADERS' if all_equal else 'DIFFERENCES_REQUIRE_REVIEW'}
    with out.open('x') as stream:
        json.dump(report,stream,sort_keys=True,indent=2);stream.write('\n')

if __name__=='__main__':
    main(*(Path(x) for x in sys.argv[1:]))
