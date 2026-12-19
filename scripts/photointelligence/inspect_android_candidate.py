"""Synthetic diagnostic-only APK/AAR receipt. No files extracted to disk."""
import argparse, hashlib, json, struct, zipfile, re
from pathlib import Path
PINS={
 "semantic-uint8.onnx":(24281512,"10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a"),
 "sensitive.onnx":(6661897,"20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d"),
 "tokenizer.json":(3642073,"6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"),
}
def digest(data): return hashlib.sha256(data).hexdigest()
def elf_report(data, machine):
    assert len(data)>=64 and data[:6]==b"\x7fELF\x02\x01","not ELF64 little endian"
    fields=struct.unpack_from("<16sHHIQQQIHHHHHH",data)
    assert fields[2]==machine
    off,size,count=fields[5],fields[9],fields[10]
    assert size==56 and 0<count<1000 and off+size*count<=len(data)
    loads=[]
    for i in range(count):
        typ,flags,p_offset,p_vaddr,p_paddr,p_filesz,p_memsz,align=struct.unpack_from("<IIQQQQQQ",data,off+i*size)
        if typ==1:
            loads.append({"alignment":align,"offset":p_offset,"virtual_address":p_vaddr,
                          "valid16k":align>=16384 and p_offset%16384==p_vaddr%16384})
    assert loads,"no LOAD segments"
    return {"sha256":digest(data),"bytes":len(data),"load_segments":loads,"aligned16k":all(x["valid16k"] for x in loads)}
def package_report(path,prefix,models=False):
    out={"sha256":digest(path.read_bytes()),"native":{}}
    with zipfile.ZipFile(path) as z:
        names=z.namelist()
        assert len(names)==len(set(names)),"duplicate archive paths"
        out["notice_inventory"]={}
        for name in names:
            if not name.endswith("/") and re.search(r"(?i)(licen[cs]e|notice|copying|copyright)",name.rsplit("/",1)[-1]):
                info=z.getinfo(name)
                if info.file_size<=8_000_000:
                    out["notice_inventory"][name]={"bytes":info.file_size,"sha256":digest(z.read(name))}
        if not models:
            assert out["sha256"]=="04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2","Unexpected ORT AAR bytes"
        for abi,machine in (("arm64-v8a",183),("x86_64",62)):
            for library in ("libonnxruntime.so","libonnxruntime4j_jni.so"):
                name=f"{prefix}/{abi}/{library}"
                assert name in names,f"missing {name}"
                out["native"][name]=elf_report(z.read(name),machine)
        if models:
            out["models"]={}
            for name,(length,sha) in PINS.items():
                data=z.read("assets/photointelligence/"+name)
                actual=digest(data)
                assert (length is None and 0<len(data)<=5_000_000 or len(data)==length) and actual==sha
                out["models"][name]={"bytes":len(data),"sha256":actual}
            assert len(z.read("assets/photointelligence/tokenizer-parity.json"))<=65536
    return out
def main():
    p=argparse.ArgumentParser();p.add_argument("apk",type=Path);p.add_argument("aar",type=Path);p.add_argument("receipt",type=Path);a=p.parse_args()
    report={"release_admitted":False,"arm64_runtime_verified":False,"apk":package_report(a.apk,"lib",True),
            "aar":package_report(a.aar,"jni")}
    report["new_onnx_native_libraries_aligned16k"]=all(v["aligned16k"] for pack in ("aar","apk") for v in report[pack]["native"].values())
    a.receipt.write_text(json.dumps(report,indent=2)+"\n")
    if not report["new_onnx_native_libraries_aligned16k"]: raise SystemExit("ONNX native ELF alignment failed")
if __name__=="__main__": main()
