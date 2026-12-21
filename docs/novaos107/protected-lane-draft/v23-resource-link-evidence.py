#!/usr/bin/env python3
"""Export bounded resource-link-only decoded manifest evidence; no APK retained."""
import hashlib,json,pathlib,re,subprocess,sys,zipfile
from xml.etree import ElementTree as ET
def need(x,msg):
    if not x:raise ValueError(msg)
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
archive,raw,out,aapt,analyzer=map(pathlib.Path,sys.argv[1:])
need(archive.suffix=='.ap_' and archive.is_file() and not archive.is_symlink(),'Expected resource-only archive')
with zipfile.ZipFile(archive) as z:
    names=z.namelist();need(len(names)==len(set(names)) and {'AndroidManifest.xml','resources.arsc'}<=set(names),'Malformed linked resources')
    need(not any(n.startswith(('lib/','assets/','META-INF/')) or n.endswith('.dex') for n in names),'Unexpected executable or signature payload')
need(digest(raw)=='5ebf9e8d2ceea24c8d5bd6bf6b2722ce8ad0113c630b30f64b36a5889728bfa3','Wrong reviewed manifest')
refs=sorted({v[1:] for n in ET.parse(raw).iter() for v in n.attrib.values() if v.startswith('@')})
need(len(refs)==11,'Unexpected resource inventory')
decoded=subprocess.run([str(analyzer),'manifest','print',str(archive)],check=True,capture_output=True).stdout
need(0<len(decoded)<=1000000 and b'<!DOCTYPE' not in decoded.upper() and b'<!ENTITY' not in decoded.upper(),'Unsafe decoded XML')
root=ET.fromstring(decoded);need(root.tag=='manifest' and root.get('package')=='uk.co.traynor.privategallery','Wrong linked package')
dump=subprocess.run([str(aapt),'dump','resources',str(archive)],check=True,capture_output=True,text=True).stdout
mapping={}
for line in dump.splitlines():
    m=re.search(r'\bresource\s+(0x[0-9a-fA-F]{8})\s+(?:[\w.]+:)?([\w]+/[\w.]+)(?:\s|$)',line)
    if m and m.group(2) in refs:
        key=m.group(2);value=m.group(1).lower();need(key not in mapping or mapping[key]==value,'Ambiguous resource ID');mapping[key]=value
need(set(mapping)==set(refs) and len(set(mapping.values()))==len(mapping),'Missing or ambiguous reviewed resource IDs')
for name,data in [('decoded-resource-manifest.xml',decoded),('resource-link-mapping.json',(json.dumps({'status':'decoded-resource-link-review-required-not-packaged','product':'45bfd6d3bd332e8a409dfa043df01da1d93296b7','candidate':'6c79863dc3030acebaa8dfea7eef59c6aedfd91a','raw_manifest_sha256':digest(raw),'decoded_manifest_sha256':hashlib.sha256(decoded).hexdigest(),'resource_archive_sha256':digest(archive),'resources':mapping,'apk_generated':False},sort_keys=True)+'\n').encode())]:
    with (out/name).open('xb') as f:f.write(data)
print('RESOURCE_LINK_TEXT_EVIDENCE_READY',json.dumps(mapping,sort_keys=True))
