#!/usr/bin/env python3
"""Collect only pinned public text metadata; no model weight or media download."""
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
from urllib.parse import quote

REPOS = {
    "tinyclip-export": ("onnx-community/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M-ONNX", "9463a9c508a344c837ffefe9d724f3827bf2dc79"),
    "tinyclip-upstream-observed": ("wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M", "a2a8c6eaa2549ad66eb7c31b85022bf58273a26c"),
    "marqo-export": ("kasimtmc/nsfw-image-detection-384-onnx", "8a2d1b7d93d38688c6f9a38767c16acd7de4280b"),
    "marqo-upstream": ("Marqo/nsfw-image-detection-384", "0c26ec22111b83f106d72a55f611ec35962bcb65"),
    "timm-upstream-observed": ("timm/vit_tiny_patch16_384.augreg_in21k_ft_in1k", "04f38f7a725adc1d53a71a943395bd47041f66ce"),
}
TEXT_NAMES = {"readme.md","config.json","preprocessor_config.json","tokenizer_config.json","quantize_config.json","special_tokens_map.json"}
NOTICE_RE = re.compile(r"(?i)^(licen[cs]e|notice|copying|copyright|thirdpartynotices|third-party-notices)(\.[a-z0-9]{1,8})?$")
PATH_RE = re.compile(r"^[a-zA-Z0-9._/-]{1,220}$")
def retrieve(url, path):
    subprocess.run(["curl","--fail","--location","--silent","--show-error","--proto","=https",
                    "--proto-redir","=https","--max-time","90","--max-filesize","3000000",
                    url,"-o",str(path)],check=True)
    data=path.read_bytes()
    if not 0<len(data)<=3_000_000 or b"\x00" in data:
        raise ValueError("Invalid text metadata")
    data.decode("utf-8")
    return {"size":len(data),"sha256":hashlib.sha256(data).hexdigest()}
def main(out):
    out.mkdir(parents=True,exist_ok=False)
    records={}
    for alias,(repo,revision) in REPOS.items():
        path=out/(alias+"-api.json")
        info_digest=retrieve(f"https://huggingface.co/api/models/{repo}/revision/{revision}",path)
        metadata=json.loads(path.read_text())
        assert metadata["sha"]==revision, "Unexpected metadata revision"
        siblings=[x["rfilename"] for x in metadata.get("siblings",[])]
        assert len(siblings)<=5000 and len(siblings)==len(set(siblings))
        selected=[]
        for name in siblings:
            basename=Path(name).name
            if basename.lower() not in TEXT_NAMES and not NOTICE_RE.fullmatch(basename):continue
            if not PATH_RE.fullmatch(name) or ".." in name.split("/") or name.startswith("/"):raise ValueError("Unsafe text filename")
            selected.append(name)
        assert len(selected)<=40
        texts={}
        for name in selected:
            safe=hashlib.sha256(name.encode()).hexdigest()[:12]+"-"+Path(name).name
            file=out/(alias+"-"+safe)
            texts[name]={"file":file.name,**retrieve(f"https://huggingface.co/{repo}/resolve/{revision}/{quote(name,safe='/')}",file)}
        records[alias]={"repository":repo,"revision":revision,"model_card_license":(metadata.get("cardData") or {}).get("license"),"inventory":siblings,"metadata":info_digest,"texts":texts}
    (out/"inventory-review.json").write_text(json.dumps({"release_admitted":False,"models":records},indent=2)+"\n")
if __name__=="__main__":
    main(Path(sys.argv[1]))
