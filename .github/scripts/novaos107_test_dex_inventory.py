#!/usr/bin/env python3
"""Read DEX definitions, not string references, for every selected restoration method."""
import re, subprocess, sys, tempfile, zipfile
from pathlib import Path

def read_definitions(report):
    found={}
    current=None
    methods=False
    for line in report.splitlines():
        m=re.fullmatch(r"\s*Class descriptor\s*:\s*'([^']+)'\s*",line)
        if m:
            current=m.group(1)
            found.setdefault(current,set())
            methods=False
        if re.match(r'\s*(Direct|Virtual) methods\s*-',line): methods=True
        if re.match(r'\s*(Static|Instance) fields\s*-',line): methods=False
        m=re.fullmatch(r"\s*name\s*:\s*'([^']+)'\s*",line)
        if m and current and methods:
            found[current].add(m.group(1))
    return found

def missing(found,cases):
    return [case for case in cases if case.split("#")[1] not in found.get("L"+case.split("#")[0].replace(".","/")+";",set())]

def main():
    apk,tool,casesfile=map(Path,sys.argv[1:])
    cases=casesfile.read_text().splitlines()
    if len(cases)!=3 or len(set(cases))!=3: raise ValueError("Wrong restoration inventory")
    result={}
    with tempfile.TemporaryDirectory() as tmp, zipfile.ZipFile(apk) as archive:
        dex=[n for n in archive.namelist() if re.fullmatch(r"classes(?:[2-9]|[1-9][0-9]+)?\.dex",n)]
        if not dex or len(set(dex))!=len(dex): raise ValueError("Invalid DEX inventory")
        for name in dex:
            path=Path(tmp)/name
            path.write_bytes(archive.read(name))
            report=subprocess.run([str(tool),str(path)],check=True,text=True,capture_output=True,timeout=120).stdout
            for cls,methods in read_definitions(report).items():
                result.setdefault(cls,set()).update(methods)
    absent=missing(result,cases)
    for case in cases: print(("MISSING " if case in absent else "PRESENT ")+case)
    return 42 if absent else 0

if __name__=="__main__": sys.exit(main())
