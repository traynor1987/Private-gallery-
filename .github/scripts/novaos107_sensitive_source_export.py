#!/usr/bin/env python3
"""Private Marqo classifier graph reconstruction from immutable safetensors.
Only synthetic arrays and metadata; no model bytes delivered or admitted.
"""
import hashlib
import json
import sys
from pathlib import Path

import numpy as np
import onnx
import onnxruntime as ort
import timm
import torch
from onnxruntime.quantization import QuantType, quantize_dynamic
from safetensors.torch import load_file

SOURCE_PIN = "6bf2e0f64a1d20169736c2836e3a787b12379fdc08ba87f7d94a7a3d58eeefce"
CONFIG_PIN = "ae848d1dca0aeccd38f2ebb4b1bb47219cdc7f34e3ddc50c8d6430abe74d79b4"
REFERENCE_PIN = "20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d"

def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

def require(condition, message):
    if not condition:
        raise ValueError(message)

def inspect(path):
    model = onnx.load(str(path), load_external_data=False)
    def walk(graph):
        tensors=list(graph.initializer)
        require(not graph.sparse_initializer, "Unexpected sparse initializer")
        for node in graph.node:
            require(node.op_type != "ConvInteger", "Mobile-incompatible ConvInteger")
            for attr in node.attribute:
                if attr.type == onnx.AttributeProto.TENSOR:
                    tensors.append(attr.t)
                elif attr.type == onnx.AttributeProto.TENSORS:
                    tensors.extend(attr.tensors)
                elif attr.type == onnx.AttributeProto.GRAPH:
                    walk(attr.g)
                elif attr.type == onnx.AttributeProto.GRAPHS:
                    for sub in attr.graphs:
                        walk(sub)
                elif attr.type in (onnx.AttributeProto.SPARSE_TENSOR,onnx.AttributeProto.SPARSE_TENSORS):
                    raise ValueError("Unexpected sparse constant")
        require(all(not t.external_data and t.data_location != onnx.TensorProto.EXTERNAL for t in tensors),"External tensor refused")
    walk(model.graph)
    require(not model.functions and not model.training_info, "Unexpected local functions or training graphs")
    onnx.checker.check_model(model)
    return {"sha256":digest(path),"bytes":path.stat().st_size,
            "opsets":{x.domain:x.version for x in model.opset_import},
            "operators":sorted({n.op_type for n in model.graph.node}),
            "initializer_count":len(model.graph.initializer)}

def session(path):
    options=ort.SessionOptions()
    options.intra_op_num_threads=1
    options.inter_op_num_threads=1
    s=ort.InferenceSession(str(path),sess_options=options,providers=["CPUExecutionProvider"])
    require(len(s.get_inputs())==1 and s.get_inputs()[0].name=="pixel_values","Unexpected classifier input")
    require(s.get_inputs()[0].shape==[1,3,384,384] and s.get_inputs()[0].type=="tensor(float)","Unexpected input shape/type")
    require(len(s.get_outputs())==1 and s.get_outputs()[0].name=="logits","Unexpected classifier output")
    require(s.get_outputs()[0].shape==[1,2] and s.get_outputs()[0].type=="tensor(float)","Unexpected output shape/type")
    return s

def evaluate(s, pixels):
    value=s.run(["logits"],{"pixel_values":pixels})[0]
    require(value.shape==(1,2) and np.isfinite(value).all(),"Invalid output")
    return value

def probabilities(a):
    e=np.exp(a.astype(np.float64)-np.max(a))
    return e/e.sum()

def compare(a,b):
    require(a.shape==b.shape==(1,2) and np.isfinite(a).all() and np.isfinite(b).all(),"Invalid comparison")
    return {"max_abs_logits":float(np.max(np.abs(a-b))),
            "max_abs_softmax":float(np.max(np.abs(probabilities(a)-probabilities(b)))),
            "class_agreement":bool(a.argmax()==b.argmax()),
            "left_logits":a.tolist(),"right_logits":b.tolist()}

def main(root):
    torch.manual_seed(107)
    torch.set_num_threads(1)
    torch.use_deterministic_algorithms(True)
    paths=[(root/"source.safetensors",22404720,SOURCE_PIN),(root/"config.json",629,CONFIG_PIN),
           (root/"reference.onnx",6661897,REFERENCE_PIN)]
    for path,size,sha in paths:
        require(path.stat().st_size==size and digest(path)==sha,"Input pin mismatch: "+path.name)
    cfg=json.loads((root/"config.json").read_text())
    require(cfg["architecture"]=="vit_tiny_patch16_384" and cfg["num_classes"]==2 and cfg["num_features"]==192
            and cfg["global_pool"]=="token" and cfg["label_names"]==["NSFW","SFW"],"Unexpected source architecture/labels")
    require(cfg["pretrained_cfg"]["input_size"]==[3,384,384] and cfg["pretrained_cfg"]["mean"]==[0.5]*3
            and cfg["pretrained_cfg"]["std"]==[0.5]*3,"Unexpected source normalization")
    timm.layers.set_fused_attn(False)
    # Local built-in timm architecture, no Hub resolver, remote code or pretrained download.
    model=timm.create_model("vit_tiny_patch16_384", pretrained=False, img_size=384, num_classes=2, global_pool="token")
    source=load_file(str(root/"source.safetensors"),device="cpu")
    load=model.load_state_dict(source,strict=True)
    require(not load.missing_keys and not load.unexpected_keys,"Incomplete checkpoint load")
    state=model.state_dict()
    require(set(state)==set(source) and all(torch.equal(state[k],v) for k,v in source.items()),"Checkpoint state differs")
    require(len(source)==152 and sum(t.numel() for t in source.values())==5597762,"Unexpected checkpoint tensor inventory")
    model.eval()
    pixels=torch.linspace(-1,1,3*384*384).reshape(1,3,384,384)
    exports=[]
    for i in (1,2):
        fp=root/f"candidate-{i}.onnx"
        q=root/f"candidate-{i}-int8.onnx"
        with torch.no_grad():
            torch.onnx.export(model,(pixels,),str(fp),input_names=["pixel_values"],output_names=["logits"],
                              opset_version=17,do_constant_folding=True,dynamo=False)
        quantize_dynamic(str(fp),str(q),weight_type=QuantType.QInt8,op_types_to_quantize=["MatMul","Gemm"])
        exports.append({"fp32":inspect(fp),"int8":inspect(q)})
    ref_desc=inspect(root/"reference.onnx")
    ref=session(root/"reference.onnx")
    ours=session(root/"candidate-1.onnx")
    ours_quant=session(root/"candidate-1-int8.onnx")
    repeat_fp=exports[0]["fp32"]["sha256"]==exports[1]["fp32"]["sha256"]
    repeat_q=exports[0]["int8"]["sha256"]==exports[1]["int8"]["sha256"]
    require(repeat_fp and repeat_q,"Same-run graph reproduction differs")
    rng=np.random.default_rng(107)
    fixtures={"zero":np.zeros((1,3,384,384),dtype=np.float32),
              "linear":pixels.numpy(),"seeded_uniform":rng.uniform(-1,1,(1,3,384,384)).astype(np.float32)}
    comparisons={}
    for name,data in fixtures.items():
        with torch.no_grad():
            expected=model(torch.from_numpy(data)).numpy()
        a,b,c=evaluate(ours,data),evaluate(ours_quant,data),evaluate(ref,data)
        comparisons[name]={"pytorch_vs_self_fp32":compare(expected,a),
                           "pytorch_vs_self_int8":compare(expected,b),
                           "community_int8_vs_self_int8":compare(c,b)}
        require(comparisons[name]["pytorch_vs_self_fp32"]["max_abs_logits"]<0.002,"FP32 export diverges from PyTorch")
    print(json.dumps({"source_pin":SOURCE_PIN,"config_pin":CONFIG_PIN,"reference_pin":REFERENCE_PIN,
            "source_tensors":len(source),"source_elements":sum(t.numel() for t in source.values()),
            "source_keys_exact":True,"source_values_exact":True,"exports":exports,
            "reference":ref_desc,"same_run_repeat_fp32":repeat_fp,"same_run_repeat_int8":repeat_q,
            "community_int8_exact_bytes":ref_desc["sha256"]==exports[0]["int8"]["sha256"],
            "labels":["NSFW","SFW"],"synthetic_comparisons":comparisons,"release_admitted":False,
            "scope":"Private source reconstruction and synthetic CPU parity only; no physical accuracy, earlier fine-tune attestation, training-data review or distribution disposition"},indent=2,sort_keys=True))

if __name__=="__main__":
    main(Path(sys.argv[1]))
