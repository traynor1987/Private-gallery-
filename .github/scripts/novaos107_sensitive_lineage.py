#!/usr/bin/env python3
"""Private metadata-only lineage probe. A matching subset is not approval."""
import argparse, hashlib, json, pathlib, zipfile
import numpy as np

def digest_file(path):
    with open(path,"rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()

def digest_array(a):
    a=np.ascontiguousarray(a)
    return (str(a.dtype),tuple(a.shape),hashlib.sha256(a.tobytes()).hexdigest())

def match_float(source,graph):
    by_value={}
    for name,a in graph.items():
        by_value.setdefault(digest_array(a),[]).append(name)
    rows=[]
    for name,a in sorted(source.items()):
        exact=by_value.get(digest_array(a),[])
        transposed=by_value.get(digest_array(a.T),[]) if a.ndim==2 else []
        rows.append({"tensor":name,"shape":list(a.shape),"elements":int(a.size),"exact":exact,"transpose":transposed})
    return rows

def quant_match(fp,q,scale,zp):
    if not np.issubdtype(q.dtype,np.integer) or fp.shape!=q.shape or not np.isfinite(scale).all() or (scale<=0).any():
        return []
    axes=[None] if scale.size==1 and zp.size==1 else [i for i,n in enumerate(fp.shape) if n==scale.size and zp.size in (1,scale.size)]
    matches=[]
    for axis in axes:
        shape=[1]*fp.ndim
        if axis is not None: shape[axis]=scale.size
        bounds=np.iinfo(q.dtype)
        s=scale.reshape(shape) if axis is not None else scale.reshape(())
        z=zp.reshape(shape) if axis is not None and zp.size!=1 else zp.reshape(())
        candidate=np.clip(np.rint(fp/s)+z,bounds.min,bounds.max).astype(q.dtype)
        if np.array_equal(candidate,q): matches.append(axis if axis is not None else "scalar")
    return matches

def sensitive(source_path,graph_path):
    import onnx
    from onnx.numpy_helper import to_array
    from safetensors.numpy import load_file
    for path,size,sha in [(source_path,22404720,"6bf2e0f64a1d20169736c2836e3a787b12379fdc08ba87f7d94a7a3d58eeefce"),(graph_path,6661897,"20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d")]:
        if path.stat().st_size!=size or digest_file(path)!=sha:raise ValueError("Pinned sensitive bytes mismatch")
    source=load_file(str(source_path)); graph=onnx.load(str(graph_path),load_external_data=False).graph
    initializers={}
    for x in graph.initializer:
        if x.external_data or x.data_location==onnx.TensorProto.EXTERNAL:raise ValueError("External tensor refused")
        initializers[x.name]=to_array(x)
    for node in graph.node:
        if node.op_type!="Constant":continue
        for attr in node.attribute:
            if attr.name=="value" and attr.type==onnx.AttributeProto.TENSOR:
                if attr.t.external_data or attr.t.data_location==onnx.TensorProto.EXTERNAL:raise ValueError("External constant refused")
                initializers[node.output[0]]=to_array(attr.t)
    by_shape={}
    for name,tensor in initializers.items():
        if not name.endswith("_quantized"):continue
        prefix=name.removesuffix("_quantized")
        scale=initializers.get(prefix+"_scale");zero=initializers.get(prefix+"_zero_point")
        if scale is not None and zero is not None:by_shape.setdefault(tensor.shape,[]).append((name,tensor,scale,zero))
    rows=match_float(source,initializers)
    for row in rows:
        if row["exact"] or row["transpose"]:continue
        src=source[row["tensor"]]
        quant=[];transformed=[]
        for label,other in initializers.items():
            if src.dtype==other.dtype and src.size==other.size and np.array_equal(src.reshape(-1),other.reshape(-1)):
                transformed.append(label)
        if src.dtype==np.float32:
            views=[("identity",src)]
            if src.ndim==2:views.append(("transpose",src.T))
            for transform,value in views:
                for name,q,s,z in by_shape.get(value.shape,[]):
                    axes=quant_match(value,q,s,z)
                    if axes:quant.append({"tensor":name,"transform":transform,"axes":axes})
        row["exact_reshape"]=transformed;row["exact_quantization"]=quant
    matched=[x for x in rows if x["exact"] or x["transpose"] or x.get("exact_reshape") or x.get("exact_quantization")]
    return {"release_admitted":False,"source_tensors":len(rows),"source_elements":sum(x["elements"] for x in rows),
            "matched_tensors":len(matched),"matched_elements":sum(x["elements"] for x in matched),"mapping":rows,
            "scope":"exact source values, reshape/transpose or reconstructed quantization only; not full graph equivalence"}
if __name__=="__main__":
    import sys
    print(json.dumps(sensitive(pathlib.Path(sys.argv[1]),pathlib.Path(sys.argv[2])),indent=2))
