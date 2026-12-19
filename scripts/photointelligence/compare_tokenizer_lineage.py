#!/usr/bin/env python3
"""Compare public TinyCLIP tokenizer data against original CLIP BPE; emit digests/counts only."""
import gzip
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile

EXPORT = "https://huggingface.co/onnx-community/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M-ONNX/resolve/9463a9c508a344c837ffefe9d724f3827bf2dc79/tokenizer.json"
UPSTREAM = "https://huggingface.co/wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M/resolve/a2a8c6eaa2549ad66eb7c31b85022bf58273a26c/tokenizer.json"
EXPORT_SHA = "6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"
CANONICAL_BLOB = "7b5088a527f720063f044eb928eee315f63b2fc0"
MAX_BYTES = 5_000_000

def download(url, output):
    subprocess.run(["curl","--fail","--location","--silent","--show-error","--proto","=https",
                    "--proto-redir","=https","--max-time","90","--max-filesize",str(MAX_BYTES),
                    url,"-o",str(output)],check=True)
    raw=output.read_bytes()
    if not 0<len(raw)<=MAX_BYTES: raise ValueError("Invalid tokenizer bytes")
    return raw

def sha(raw): return hashlib.sha256(raw).hexdigest()

def read_hf(raw):
    model=json.loads(raw)["model"]
    if model["type"]!="BPE": raise ValueError("Unexpected tokenizer type")
    vocab=model["vocab"]
    merges=[tuple(m.split(" ") if isinstance(m,str) else m) for m in model["merges"]]
    if len(vocab)>100_000 or len(merges)>100_000 or any(len(m)!=2 for m in merges):
        raise ValueError("Invalid vocabulary")
    return vocab,merges

def canonical(raw):
    # Verify exact Git object identity independently of any raw URL.
    if hashlib.sha1(b"blob "+str(len(raw)).encode()+b"\x00"+raw).hexdigest()!=CANONICAL_BLOB:
        raise ValueError("Canonical Git blob identity changed")
    with gzip.GzipFile(fileobj=__import__("io").BytesIO(raw)) as gz:
        text=gz.read(20_000_001)
    if len(text)>20_000_000: raise ValueError("Canonical BPE gzip exceeds bound")
    lines=text.decode("utf-8").split("\n")
    merges=[tuple(line.split()) for line in lines[1:49152-256-2+1]]
    if any(len(m)!=2 for m in merges):raise ValueError("Invalid canonical merge")
    bs=list(range(ord("!"),ord("~")+1))+list(range(ord("¡"),ord("¬")+1))+list(range(ord("®"),ord("ÿ")+1))
    cs=bs.copy()
    n=0
    for b in range(256):
        if b not in bs: bs.append(b);cs.append(256+n);n+=1
    base=[chr(c) for c in cs]
    vocabulary=base+[v+"</w>" for v in base]+["".join(m) for m in merges]+["<|startoftext|>","<|endoftext|>"]
    vocab={v:i for i,v in enumerate(vocabulary)}
    return vocab,merges

def compare(a,b):
    vocab_a,merges_a=a;vocab_b,merges_b=b
    return {"vocab_equal":vocab_a==vocab_b,"merges_equal":merges_a==merges_b,
            "vocab_entries":[len(vocab_a),len(vocab_b)],"merge_entries":[len(merges_a),len(merges_b)],
            "matching_vocab_ids":sum(vocab_b.get(k)==v for k,v in vocab_a.items()),
            "matching_merge_positions":sum(a==b for a,b in zip(merges_a,merges_b))}
def main(out, canonical_url):
    with tempfile.TemporaryDirectory() as t:
        p=Path(t)
        export=download(EXPORT,p/"export.json")
        if sha(export)!=EXPORT_SHA:raise ValueError("Export tokenizer pin mismatch")
        upstream=download(UPSTREAM,p/"upstream.json")
        gz=download(canonical_url,p/"canonical.gz")
        e,u,c=read_hf(export),read_hf(upstream),canonical(gz)
        report={"release_admitted":False,"raw":{"export_sha256":sha(export),"upstream_sha256":sha(upstream),
                     "canonical_sha256":sha(gz),"canonical_git_blob":CANONICAL_BLOB},
                "export_vs_observed_upstream":compare(e,u),"export_vs_clip":compare(e,c),
                "observed_upstream_vs_clip":compare(u,c),
                "scope":"BPE vocabulary IDs and merge order only; not proof of model/checkpoint derivation or distribution approval."}
        out.write_text(json.dumps(report,indent=2)+"\n")
if __name__=="__main__":
    main(Path(sys.argv[1]),sys.argv[2])
