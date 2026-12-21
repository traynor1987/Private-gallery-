#!/usr/bin/env python3
"""F03 exact rebuilt TinyCLIP diagnostic; Linux CPU synthetic only.

No graph export, modification, download, owner data, model retention, or release
admission. The caller supplies the ephemeral output of the existing V8 recipe.
"""
import hashlib
import json
from pathlib import Path
import sys
import numpy as np

PIN="6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"
SIZE=24775439
INPUTS={"pixel_values","input_ids","attention_mask"}
OUTPUTS=["image_embeds","text_embeds"]

def require(ok,message):
    if not ok:
        raise ValueError(message)

def check_graph_dependencies(graph):
    inputs={x.name for x in graph.input}
    require(inputs==INPUTS,"Unexpected graph input contract")
    initializers={x.name for x in graph.initializer}
    require(not inputs&initializers and not graph.sparse_initializer,"Unexpected initializer contract")
    dependencies={name:{name} for name in inputs}
    dependencies.update({name:set() for name in initializers})
    for node in graph.node:
        require(not any(a.type in (5,10) for a in node.attribute),"Nested graph needs independent review")
        require(all(name in dependencies for name in node.input if name),"Unknown graph dependency")
        ancestors=set().union(*(dependencies[name] for name in node.input if name))
        for name in node.output:
            if name:
                require(name not in dependencies,"Duplicate tensor producer")
                dependencies[name]=ancestors.copy()
    require(set(OUTPUTS)<={x.name for x in graph.output},"Missing embedding outputs")
    expected={"image_embeds":{"pixel_values"},"text_embeds":{"input_ids","attention_mask"}}
    require(all(dependencies.get(name)==parents for name,parents in expected.items()),
        "Embedding graph crosses modalities or has unexpected dependencies")
    return {name:sorted(parents) for name,parents in expected.items()}

def feeds():
    pixels=[
        np.zeros((1,3,224,224),dtype=np.float32),
        np.linspace(-1.0,1.0,3*224*224,dtype=np.float32).reshape(1,3,224,224),
        np.full((1,3,224,224),0.5,dtype=np.float32),
    ]
    # Valid synthetic token sequences, no owner prompts, variable masks.
    tokens=[]
    for body in ((320,1125),(2368,267,320),(1125,320,2368,267)):
        ids=np.full((2,77),49407,dtype=np.int64)
        ids[:,0]=49406
        mask=np.zeros_like(ids)
        ids[0,1:1+len(body)]=body
        mask[0,:2+len(body)]=1
        neutral=[320,2368,1125]
        ids[1,1:4]=neutral
        mask[1,:5]=1
        tokens.append((ids,mask))
    return pixels,tokens

def checked(values,names):
    require(len(values)==len(names),"Unexpected result count")
    shapes={"image_embeds":(1,512),"text_embeds":(2,512)}
    result={}
    for name,value in zip(names,values):
        require(isinstance(value,np.ndarray) and value.shape==shapes[name] and
            value.dtype==np.float32 and np.isfinite(value).all(),"Unexpected embedding output")
        require(np.all(np.linalg.norm(value.astype(np.float64),axis=1)>0),"Zero embedding")
        result[name]=value
    return result

def difference(a,b):
    return float(np.max(np.abs(a.astype(np.float64)-b.astype(np.float64))))

def evaluate_parity(session):
    images,texts=feeds()
    grid={}
    output_only_max=0.0
    for i,pixels in enumerate(images):
        for j,(ids,mask) in enumerate(texts):
            feed={"pixel_values":pixels,"input_ids":ids,"attention_mask":mask}
            result=checked(session.run(OUTPUTS,feed),OUTPUTS)
            for name in OUTPUTS:
                single=checked(session.run([name],feed),[name])[name]
                output_only_max=max(output_only_max,difference(result[name],single))
                require(np.array_equal(result[name],single),"Single-fetch embedding differs")
            grid[i,j]=result
    text_image_max=max(difference(grid[i,j]["text_embeds"],grid[0,j]["text_embeds"])
        for i in range(3) for j in range(3))
    image_text_max=max(difference(grid[i,j]["image_embeds"],grid[i,0]["image_embeds"])
        for i in range(3) for j in range(3))
    # Same session and pinned one-thread CPU; no tolerance or score threshold
    # relaxation. A different build/device needs separate parity evidence.
    require(text_image_max==0 and image_text_max==0,"Cross-modal embedding parity failed")
    different_image=max(difference(grid[i,0]["image_embeds"],grid[0,0]["image_embeds"]) for i in (1,2))
    different_text=max(difference(grid[0,j]["text_embeds"][0],grid[0,0]["text_embeds"][0]) for j in (1,2))
    require(different_image>1e-4 and different_text>1e-4,"Degenerate constant embedding control")
    # Full score versus cached independent image/text vectors: while they are
    # exactly equal, assert actual cosine calculation parity as an extra check.
    score_error=0.0
    def cosine(a,b):
        a,b=a.astype(np.float64),b.astype(np.float64)
        return float(np.dot(a,b)/(np.linalg.norm(a)*np.linalg.norm(b)))
    for i in range(3):
        for j in range(3):
            direct=cosine(grid[i,j]["image_embeds"][0],grid[i,j]["text_embeds"][0])
            cached=cosine(grid[i,0]["image_embeds"][0],grid[0,j]["text_embeds"][0])
            score_error=max(score_error,abs(direct-cached))
    require(score_error==0,"Cache score parity failed")
    return {"distinct_feed_count":9,"single_fetch_checks":18,"text_embedding_pixel_variation_max_abs":text_image_max,
        "image_embedding_token_variation_max_abs":image_text_max,"single_fetch_max_abs":output_only_max,
        "image_positive_control_max_abs":different_image,"text_positive_control_max_abs":different_text,
        "cached_cosine_max_abs":score_error}

def main(path):
    import onnx
    import onnxruntime as ort
    require(not path.is_symlink() and path.is_file() and path.stat().st_size==SIZE,"Candidate size/path mismatch")
    with path.open("rb") as f: digest=hashlib.file_digest(f,"sha256").hexdigest()
    require(digest==PIN and ort.__version__=="1.22.0","Candidate/runtime pin mismatch")
    model=onnx.load(str(path),load_external_data=False)
    require(not any(t.external_data or t.data_location==onnx.TensorProto.EXTERNAL for t in model.graph.initializer),
        "External tensor refused")
    onnx.checker.check_model(model)
    dependency=check_graph_dependencies(model.graph)
    opts=ort.SessionOptions()
    opts.intra_op_num_threads=1
    opts.inter_op_num_threads=1
    session=ort.InferenceSession(str(path),sess_options=opts,providers=["CPUExecutionProvider"])
    require(session.get_providers()==["CPUExecutionProvider"] and {v.name for v in session.get_inputs()}==INPUTS,
        "Unexpected CPU execution contract")
    parity=evaluate_parity(session)
    print(json.dumps({"scope":"F03_LINUX_CPU_SYNTHETIC_EMBEDDING_PARITY_ONLY","release_admitted":False,
        "android_runtime_parity":False,"model_sha256":digest,"model_bytes":SIZE,"onnxruntime":ort.__version__,
        "graph_input_dependencies":dependency,**parity},indent=2,sort_keys=True))

if __name__=="__main__":
    main(Path(sys.argv[1]))
