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

def lineage(args):
    import onnx
    from onnx.numpy_helper import to_array
    from safetensors.numpy import load_file
    def load(path):
        graph=onnx.load(str(path),load_external_data=False).graph
        if any(x.data_location==onnx.TensorProto.EXTERNAL or x.external_data for x in graph.initializer):
            raise ValueError("External ONNX initializer refused")
        return {x.name:to_array(x) for x in graph.initializer}
    expected=[(args.source,93812468,"9339ee3d736344d0ddcaa6c03edc9f89688f08caaea5401220885233da726fcc"),
      (args.fp,94071688,"31d28cb07209533d10fc4fef73ac324ce17de6741a2372e7e1531a4ac8fdaeb2"),
      (args.uint,24281512,"10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a")]
    for path,size,sha in expected:
        if path.stat().st_size!=size or digest_file(path)!=sha: raise ValueError("Pinned weight mismatch")
    source=load_file(str(args.source)); fp=load(args.fp); uint=load(args.uint)
    rows=match_float(source,fp)
    raw=onnx.load(str(args.fp),load_external_data=False).graph
    constants={}
    for node in raw.node:
        if node.op_type!="Constant":continue
        for attr in node.attribute:
            if attr.name=="value" and attr.type==onnx.AttributeProto.TENSOR:
                tensor=attr.t
                if tensor.external_data or tensor.data_location==onnx.TensorProto.EXTERNAL:raise ValueError("External constant refused")
                constants[node.output[0]]=to_array(tensor)
    transformed={}
    for row in rows:
        if row["exact"] or row["transpose"]:continue
        name=row["tensor"];src=source[name];found=[]
        for label,dest in {**fp,**constants}.items():
            if src.dtype!=dest.dtype:continue
            if src.size==dest.size and np.array_equal(src.reshape(-1),dest.reshape(-1)):
                found.append({"name":label,"transform":"reshape exact"})
            if src.size==1 and dest.size==1 and np.issubdtype(src.dtype,np.floating):
                if np.array_equal(np.exp(src).reshape(-1),dest.reshape(-1)):
                    found.append({"name":label,"transform":"exp exact"})
                elif np.allclose(np.exp(src),dest,rtol=1e-7,atol=0):
                    found.append({"name":label,"transform":"exp close (not exact)"})
        sequential=bool(np.issubdtype(src.dtype,np.integer) and np.array_equal(src.reshape(-1),np.arange(src.size,dtype=src.dtype)))
        transformed[name]={"matching_graph_values":found,"sequential_index_only":sequential,"elements":int(src.size)}

    qrows=[]
    for name,value in sorted(fp.items()):
        if value.ndim<2 or value.dtype!=np.float32:continue
        if name in uint and digest_array(value)==digest_array(uint[name]):
            qrows.append({"tensor":name,"elements":int(value.size),"match":"unchanged"})
            continue
        keys=[name+"_quantized",name+"_scale",name+"_zero_point"]
        if all(k in uint for k in keys):
            axes=quant_match(value,*(uint[k] for k in keys))
        else:axes=[]
        qrows.append({"tensor":name,"elements":int(value.size),"exact_quant_axes":axes})
    matches=[x for x in rows if x["exact"] or x["transpose"]]
    qmatches=[x for x in qrows if x.get("match") or x.get("exact_quant_axes")]
    return {"source_tensor_count":len(rows),"source_elements":sum(x["elements"] for x in rows),
        "matching_source_tensor_count":len(matches),"matching_source_elements":sum(x["elements"] for x in matches),
        "source_mapping":rows,"previously_unmatched_transform_evidence":transformed,"float_matrix_count":len(qrows),"matching_float_matrix_count":len(qmatches),
        "float_matrix_mapping":qrows,"scope":"exact value or 2D transpose / same-name quantization evidence only; not full converter attestation","release_admitted":False}

def package(path,notice_output):
    with zipfile.ZipFile(path) as z:
        entries=z.infolist()
        if len(entries)>20000 or len(set(x.filename for x in entries))!=len(entries):raise ValueError("Invalid package structure")
        evidence=[]
        for info in entries:
            lower=info.filename.lower()
            if info.is_dir():continue
            if not (lower.endswith(".aar") or "notice" in lower or "license" in lower or "sbom" in lower or "spdx" in lower or "_manifest/" in lower):continue
            if info.file_size>250_000_000:raise ValueError("Oversize evidence entry")
            with z.open(info) as entry:
                digest=hashlib.file_digest(entry,"sha256").hexdigest()
            evidence.append({"entry":info.filename,"bytes":info.file_size,"sha256":digest,
                "exact_maven_aar":lower.endswith(".aar") and digest=="04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2"})
        if notice_output:
            notice_output.mkdir(parents=True,exist_ok=False)
            for name,sha in {"LICENSE":"c250d6278f0b47a6439fb7592b08b58a55eb9f535aa49a1db63211c3f982b674",
                             "ThirdPartyNotices.txt":"e00f828e0a33de591a355ae6606d2625f5758da7d2c844db7821c9dd3e3647b6"}.items():
                info=z.getinfo(name)
                if info.file_size>1_000_000:raise ValueError("Notice size")
                data=z.read(info)
                if hashlib.sha256(data).hexdigest()!=sha:raise ValueError("Publisher notice pin mismatch")
                (notice_output/name).write_bytes(data)
    return {"package_sha256":digest_file(path),"entries":evidence,"matching_aar":any(x["exact_maven_aar"] for x in evidence),
        "scope":"cross-package entry identity only; no separate linkage or redistribution attestation","release_admitted":False}

def self_test():
    src={"a":np.array([[1.,2.,3.],[4.,5.,6.]],dtype=np.float32),"missing":np.array([99.],dtype=np.float32)}
    rows=match_float(src,{"b":src["a"].T})
    assert rows[0]["transpose"]==["b"] and not rows[1]["exact"]
    fp=np.array([[1.,2.],[-1.,-2.]],dtype=np.float32);scale=np.array([.5,1],dtype=np.float32);zp=np.array([128,128],dtype=np.uint8)
    q=np.array([[130,130],[126,126]],dtype=np.uint8)
    assert quant_match(fp,q,scale,zp)==[1]
    assert not quant_match(fp,q+1,scale,zp)
    print("Lineage mapping fixture passed")

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    sp=p.add_subparsers(dest="mode",required=True)
    x=sp.add_parser("lineage");x.add_argument("source",type=pathlib.Path);x.add_argument("fp",type=pathlib.Path);x.add_argument("uint",type=pathlib.Path)
    x=sp.add_parser("nuget");x.add_argument("package",type=pathlib.Path);x.add_argument("--notices",type=pathlib.Path)
    sp.add_parser("self-test")
    a=p.parse_args()
    if a.mode=="self-test":self_test()
    else:print(json.dumps(lineage(a) if a.mode=="lineage" else package(a.package,a.notices),indent=2))
