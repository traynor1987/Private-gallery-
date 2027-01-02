#!/usr/bin/env python3
"""Exact focused Build 115 background-feature manifest delta; no release admission."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

BASELINE="3bc41567a5a423b991b379d33c0462984fc8cec9"
PATH="app/src/main/AndroidManifest.xml"
BASELINE_SHA256="fbc0cd18b83fed7fc7316bc9d785e5dd8c31c4f583a18fa00759eb7e04ae50d4"
A="{http://schemas.android.com/apk/res/android}"
PERMISSION="android.permission.RUN_USER_INITIATED_JOBS"
SERVICE=".core.update.NovaUpdateTransferJob"
ACTIVITY=".core.photointelligence.PhotoDeviceBackgroundActivity"
WHOLE_ACTIVITY=".core.photointelligence.PhotoWholeGalleryActivity"
WHOLE_JOB=".core.photointelligence.PhotoWholeGalleryJob"

def need(test,reason):
    if not test:raise ValueError(reason)

def contract(e):
    return (e.tag,tuple(sorted(e.attrib.items())),(e.text or "").strip(),
            tuple(contract(c) for c in e))

def remove_exact(root, tag, name, attributes):
    matches=[e for e in root if e.tag==tag and e.get(A+"name")==name]
    need(len(matches)==1,"Missing or duplicate "+name)
    e=matches[0]
    need(e.attrib==attributes and not len(e) and not (e.text or "").strip(),
         "Unexpected attributes/children for "+name)
    root.remove(e)

def verify_additions(before,after):
    a,b=ET.fromstring(before),ET.fromstring(after)
    remove_exact(b,"uses-permission",PERMISSION,{A+"name":PERMISSION})
    app=b.find("application")
    need(app is not None,"Application absent")
    remove_exact(app,"service",SERVICE,{A+"name":SERVICE,A+"permission":"android.permission.BIND_JOB_SERVICE",A+"exported":"false"})
    remove_exact(app,"activity",ACTIVITY,{A+"name":ACTIVITY,A+"exported":"false",A+"label":"@string/app_name"})
    remove_exact(app,"service",WHOLE_JOB,{A+"name":WHOLE_JOB,A+"permission":"android.permission.BIND_JOB_SERVICE",A+"exported":"false"})
    remove_exact(app,"activity",WHOLE_ACTIVITY,{A+"name":WHOLE_ACTIVITY,A+"exported":"false",A+"label":"@string/app_name"})
    need(contract(a)==contract(b),"Unrelated manifest change")
    return True

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest",type=Path,default=Path(PATH))
    args=parser.parse_args()
    before=subprocess.check_output(["git","show",f"{BASELINE}:{PATH}"])
    need(hashlib.sha256(before).hexdigest()==BASELINE_SHA256,"Baseline manifest changed")
    verify_additions(before,args.manifest.read_bytes())
    print("Exact new UIDT permission, nonexported UIDT service and nonexported selected/whole-gallery Activities and nonexported whole-gallery job only; all previous declarations retained.")
if __name__=="__main__":main()
