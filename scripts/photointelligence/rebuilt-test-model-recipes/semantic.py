#!/usr/bin/env python3
"""Private, experimental TinyCLIP export from immutable safe weights.
No output model is delivered or admitted; only metadata and synthetic comparisons.
"""
import hashlib
import json
from pathlib import Path
import sys

import numpy as np
import onnx
import onnxruntime as ort
import torch
from onnxruntime.quantization import quantize_dynamic, QuantType
from safetensors.torch import load_file
from transformers import CLIPConfig, CLIPModel

SOURCE_PIN = "9339ee3d736344d0ddcaa6c03edc9f89688f08caaea5401220885233da726fcc"
FLOAT_PIN = "31d28cb07209533d10fc4fef73ac324ce17de6741a2372e7e1531a4ac8fdaeb2"
UINT_PIN = "10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a"
NAMES = ["logits_per_image","logits_per_text","text_embeds","image_embeds"]

def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()

def require(value, message):
    if not value:
        raise ValueError(message)

def validate_graph(path):
    graph=onnx.load(str(path),load_external_data=False)
    for tensor in graph.graph.initializer:
        require(not tensor.external_data and tensor.data_location!=onnx.TensorProto.EXTERNAL,"External tensor refused")
    onnx.checker.check_model(graph)
    return {"sha256":digest(path),"bytes":path.stat().st_size,
            "opsets":{x.domain:x.version for x in graph.opset_import},
            "operators":sorted({n.op_type for n in graph.graph.node})}

class Export(torch.nn.Module):
    def __init__(self,model):
        super().__init__()
        self.model=model
    def forward(self,pixels,ids,mask):
        value=self.model(pixel_values=pixels,input_ids=ids,attention_mask=mask,return_dict=True)
        return value.logits_per_image,value.logits_per_text,value.text_embeds,value.image_embeds

def compare(lhs,rhs):
    result={}
    for name in NAMES:
        a,b=lhs[name],rhs[name]
        require(a.shape==b.shape and np.isfinite(a).all() and np.isfinite(b).all(),"Nonfinite or incompatible output "+name)
        result[name]={"shape":list(a.shape),"max_abs":float(np.max(np.abs(a-b))),
                      "cosine":float(np.dot(a.flatten().astype(np.float64),b.flatten().astype(np.float64))/
                     (np.linalg.norm(a.astype(np.float64))*np.linalg.norm(b.astype(np.float64)) or 1))}
    return result

def evaluate(path,feed):
    opts=ort.SessionOptions()
    opts.intra_op_num_threads=1
    opts.inter_op_num_threads=1
    sess=ort.InferenceSession(str(path),sess_options=opts,providers=["CPUExecutionProvider"])
    inputs={x.name for x in sess.get_inputs()}
    require(inputs in ({"pixel_values","input_ids"},{"pixel_values","input_ids","attention_mask"}),"Unexpected input contract")
    require(set(NAMES)<={x.name for x in sess.get_outputs()},"Output contract changed")
    return dict(zip(NAMES,sess.run(NAMES,{k:v for k,v in feed.items() if k in inputs})))

def main(root):
    torch.manual_seed(107)
    torch.set_num_threads(1)
    torch.use_deterministic_algorithms(True)
    source=root/"source"
    weight=source/"model.safetensors"
    fp=root/"reference-fp.onnx"
    uint=root/"reference-uint.onnx"
    for path,size,sha in [(weight,93812468,SOURCE_PIN),(fp,94071688,FLOAT_PIN),(uint,24281512,UINT_PIN)]:
        require(path.stat().st_size==size and digest(path)==sha,"Input pin mismatch")
    config_json=json.loads((source/"config.json").read_text())
    require(config_json.get("model_type")=="clip" and not config_json.get("auto_map"),"Not a built-in CLIP config")
    config=CLIPConfig.from_dict(config_json)
    model,loading=CLIPModel.from_pretrained(str(source),config=config,use_safetensors=True,
                       local_files_only=True,output_loading_info=True,attn_implementation="eager")
    model.eval()
    source_tensors=load_file(str(weight),device="cpu")
    parameters=dict(model.named_parameters())
    require(all(name in source_tensors and torch.equal(param.detach(),source_tensors[name]) for name,param in parameters.items()),"Learned parameter mismatch")
    require(not loading.get("missing_keys") and not loading.get("mismatched_keys") and not loading.get("error_msgs"),"Incomplete checkpoint load")
    for name in set(source_tensors)-set(parameters):
        tensor=source_tensors[name]
        require(name.endswith("position_ids") and torch.equal(tensor.reshape(-1),torch.arange(tensor.numel(),dtype=tensor.dtype)),"Unmatched non-deterministic tensor "+name)
    wrapper=Export(model)
    ids=torch.full((2,77),49407,dtype=torch.long)
    ids[:,0]=49406
    ids[0,1:4]=torch.tensor([320,1125,2368])
    ids[1,1:5]=torch.tensor([320,2368,1125,267])
    mask=torch.zeros_like(ids);mask[0,:5]=1;mask[1,:6]=1
    pixels=torch.linspace(-1,1,3*224*224).reshape(1,3,224,224)
    feed={"pixel_values":pixels.numpy(),"input_ids":ids.numpy(),"attention_mask":mask.numpy()}
    exports=[]
    for i in (1,2):
        out=root/f"candidate-{i}.onnx"
        q=root/f"candidate-{i}-uint8.onnx"
        with torch.no_grad():
            torch.onnx.export(wrapper,(pixels,ids,mask),str(out),input_names=["pixel_values","input_ids","attention_mask"],
                              output_names=NAMES,opset_version=17,do_constant_folding=True,dynamo=False,
                              dynamic_axes={"pixel_values":{0:"images"},"input_ids":{0:"texts"},"attention_mask":{0:"texts"},
                                            "logits_per_image":{0:"images",1:"texts"},"logits_per_text":{0:"texts",1:"images"},
                                            "text_embeds":{0:"texts"},"image_embeds":{0:"images"}})
        quantize_dynamic(str(out),str(q),weight_type=QuantType.QUInt8,op_types_to_quantize=["MatMul","Gemm","Gather"])
        exports.append({"fp32":validate_graph(out),"uint8":validate_graph(q)})
    require(all(e["fp32"]["sha256"]=="41dd51c1d0f7e2fdd829ce0ca4ec5782d8b0c135801c9cb9adea55f8b4184623" for e in exports),"Independent FP32 rebuild differs from V1")
    comparisons=[]
    for scale in (0.0,0.5,1.0):
        f={**feed,"pixel_values":feed["pixel_values"]*scale}
        with torch.no_grad():
            result=wrapper(torch.from_numpy(f["pixel_values"]),ids,mask)
        reference=dict(zip(NAMES,[x.detach().numpy() for x in result]))
        ours=evaluate(root/"candidate-1.onnx",f)
        ours_quant=evaluate(root/"candidate-1-uint8.onnx",f)
        comparisons.append({"synthetic_scale":scale,"source_vs_local_fp32":compare(reference,ours),
            "source_vs_local_uint8":compare(reference,ours_quant),
            "reference_fp32_vs_local_fp32":compare(evaluate(fp,f),ours),
            "reference_uint8_vs_local_uint8":compare(evaluate(uint,f),ours_quant)})
    report={"source_sha256":SOURCE_PIN,"config_sha256":digest(source/"config.json"),"parameter_count":len(parameters),
            "parameter_elements":sum(p.numel() for p in parameters.values()),"loading_info":loading,"exports":exports,
            "independent_fp32_rebuild_matches_v1":True,"same_run_repeat_fp32":exports[0]["fp32"]["sha256"]==exports[1]["fp32"]["sha256"],
            "same_run_repeat_uint8":exports[0]["uint8"]["sha256"]==exports[1]["uint8"]["sha256"],
            "synthetic_comparisons":comparisons,"release_admitted":False,
            "scope":"Second runner FP32 byte comparison and experimental Gather UINT8 export; not Android/accuracy/admission approval"}
    print(json.dumps(report,indent=2,sort_keys=True))

if __name__=="__main__":
    main(Path(sys.argv[1]))
