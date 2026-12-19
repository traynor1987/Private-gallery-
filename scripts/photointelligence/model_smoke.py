"""Model-only CPU diagnostic. No owner images, APKs, network inference or release admission."""
import argparse
import hashlib
import json
from pathlib import Path
import time

import numpy as np
import onnx
import onnxruntime as ort
from tokenizers import Tokenizer
from model_qualification import verify_path

def inspect(path):
    graph=onnx.load(str(path),load_external_data=False)
    # No external weights, custom domains, functions or nested subgraphs for these candidates.
    if graph.functions or graph.graph.sparse_initializer:
        raise ValueError("Unsupported model structure")
    if any(t.data_location==onnx.TensorProto.EXTERNAL or t.external_data for t in graph.graph.initializer):
        raise ValueError("External initializers prohibited")
    for node in graph.graph.node:
        if node.domain not in ("","ai.onnx","com.microsoft"):
            raise ValueError("Unreviewed operator domain")
        if any(a.type in (onnx.AttributeProto.GRAPH,onnx.AttributeProto.GRAPHS) for a in node.attribute):
            raise ValueError("Nested graph needs separate review")
        for attr in node.attribute:
            tensors = [attr.t] if attr.type == onnx.AttributeProto.TENSOR else (list(attr.tensors) if attr.type == onnx.AttributeProto.TENSORS else [])
            if any(t.data_location == onnx.TensorProto.EXTERNAL or t.external_data for t in tensors):
                raise ValueError("External tensor attribute prohibited")
    onnx.checker.check_model(graph)
    return {"opsets":{x.domain:x.version for x in graph.opset_import},
            "ops":sorted({(n.domain or "ai.onnx")+":"+n.op_type for n in graph.graph.node})}

def session(path):
    opts=ort.SessionOptions()
    opts.intra_op_num_threads=2
    opts.inter_op_num_threads=1
    opts.execution_mode=ort.ExecutionMode.ORT_SEQUENTIAL
    return ort.InferenceSession(str(path),sess_options=opts,providers=["CPUExecutionProvider"])

def timed(session, feed):
    times=[]
    outputs=None
    for _ in range(3):
        start=time.monotonic()
        outputs=session.run(None,feed)
        times.append(round((time.monotonic()-start)*1000,2))
        if not outputs or any(not np.isfinite(o).all() for o in outputs):
            raise ValueError("Empty/nonfinite inference")
    return {o.name: {"shape":list(v.shape),"dtype":str(v.dtype)} for o,v in zip(session.get_outputs(),outputs)},times,outputs

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("manifest",type=Path)
    p.add_argument("semantic",type=Path)
    p.add_argument("sensitive",type=Path)
    p.add_argument("tokenizer",type=Path)
    args=p.parse_args()
    manifest=json.loads(args.manifest.read_text())
    models={m["purpose"]:m for m in manifest["models"]}
    results={}
    for role,path in [("semantic-review",args.semantic),("sensitive-review",args.sensitive)]:
        pin=models[role]
        verify_path(path,pin["size_bytes"],pin["sha256"])
        graph=inspect(path)
        s=session(path)
        inputs={i.name:i for i in s.get_inputs()}
        if s.get_providers()!=["CPUExecutionProvider"]:
            raise ValueError("Unexpected execution provider")
        # Generated synthetic RGB fields; no photographs or private content.
        if role=="sensitive-review":
            if set(inputs)!={"pixel_values"}: raise ValueError("Unexpected sensitive model inputs")
            feed={"pixel_values":np.zeros((1,3,384,384),dtype=np.float32)}
        else:
            if not {"pixel_values","input_ids"} <= set(inputs) or set(inputs)-{"pixel_values","input_ids","attention_mask"}:
                raise ValueError("Unexpected semantic model inputs")
            tokenizer=Tokenizer.from_file(str(args.tokenizer))
            tokenizer.enable_truncation(max_length=77)
            tokenizer.enable_padding(length=77,pad_id=49407,pad_token="<|endoftext|>")
            tokens=tokenizer.encode_batch(["a photo of a blue square","a photo of a red circle"])
            if any(len(t.ids)!=77 or t.ids[0]!=49406 or 49407 not in t.ids for t in tokens):
                raise ValueError("Unexpected tokenizer contract")
            feed={"pixel_values":np.zeros((1,3,224,224),dtype=np.float32),
                  "input_ids":np.asarray([t.ids for t in tokens],dtype=np.int64)}
            if "attention_mask" in inputs:
                feed["attention_mask"]=np.asarray([t.attention_mask for t in tokens],dtype=np.int64)
        output,times,values=timed(s,feed)
        if role=="sensitive-review":
            if set(output)!={"logits"} or values[0].shape!=(1,2): raise ValueError("Unexpected classifier output")
        else:
            expected={"logits_per_image":(1,2),"image_embeds":(1,512),"text_embeds":(2,512)}
            for name,shape in expected.items():
                if name not in output or tuple(output[name]["shape"])!=shape:
                    raise ValueError("Unexpected semantic output "+name)
        results[role]={"sha256":pin["sha256"],"graph":graph,"output":output,"cpu_ms":times}
        del s
    print(json.dumps({"status":"synthetic CPU smoke only","release_admitted":False,"onnxruntime":ort.__version__,
                      "tokenizer_sha256":hashlib.sha256(args.tokenizer.read_bytes()).hexdigest(),"results":results},indent=2))
if __name__=="__main__":main()
