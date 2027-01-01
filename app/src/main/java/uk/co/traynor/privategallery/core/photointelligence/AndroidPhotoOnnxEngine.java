package uk.co.traynor.privategallery.core.photointelligence;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import android.content.res.AssetManager;
import java.io.IOException;
import java.io.FileNotFoundException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Actual offline ONNX CPU candidate, not a shipping feature until ARM64 runtime
 * and tokenizer parity pass. Receives only verified immutable packaged assets.
 * No network, arbitrary model paths, logs, persistence or fallback substitution. */
final class AndroidPhotoOnnxEngine implements PhotoInferenceSession.Engine {
    private final OrtEnvironment env;
    private final OrtSession semantic,sensitive;
    private final OrtSession.SessionOptions options;
    private final TinyClipAsciiTokenizer tokenizer;
    private final FloatBuffer semanticBuffer=floats(3*224*224), sensitiveBuffer=floats(3*384*384);
    private final LongBuffer tokenBuffer=longs(2*77), maskBuffer=longs(2*77);
    private boolean closed,indexParityChecked;

    private AndroidPhotoOnnxEngine(OrtEnvironment env, OrtSession semantic,
                                   OrtSession sensitive,OrtSession.SessionOptions options,TinyClipAsciiTokenizer tokenizer){
        this.env=env;this.semantic=semantic;this.sensitive=sensitive;this.options=options;this.tokenizer=tokenizer;
    }
    public static AndroidPhotoOnnxEngine open(AssetManager assets) {
        OrtSession sem=null,sens=null;
        OrtSession.SessionOptions opts=null;
        byte[] semBytes=null,sensBytes=null,tokBytes=null;
        try {
            semBytes=PhotoModelAssets.semantic(assets.open(PhotoModelAssets.SEMANTIC_ASSET));
            sensBytes=PhotoModelAssets.sensitive(assets.open(PhotoModelAssets.SENSITIVE_ASSET));
            tokBytes=PhotoModelAssets.tokenizer(assets.open(PhotoModelAssets.TOKENIZER_ASSET));
            TinyClipAsciiTokenizer tok=loadTokenizer(tokBytes);
            OrtEnvironment env=OrtEnvironment.getEnvironment();
            opts=new OrtSession.SessionOptions();
            opts.setIntraOpNumThreads(2);opts.setInterOpNumThreads(1);
            opts.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            sem=env.createSession(semBytes,opts);
            sens=env.createSession(sensBytes,opts);
            Set<String> names=sem.getInputNames();
            if(!(names.equals(Set.of("pixel_values","input_ids")) ||
                 names.equals(Set.of("pixel_values","input_ids","attention_mask"))) ||
                !sem.getOutputNames().containsAll(Set.of("image_embeds","text_embeds","logits_per_image","logits_per_text")) ||
                !sens.getInputNames().equals(Set.of("pixel_values")) ||
                !sens.getOutputNames().equals(Set.of("logits")))
                throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.FORMAT);
            AndroidPhotoOnnxEngine result=new AndroidPhotoOnnxEngine(env,sem,sens,opts,tok);
            sem=null;sens=null;opts=null;return result;
        }catch(FileNotFoundException e){
            throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.MISSING);
        }catch(IOException e){
            throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.UNREADABLE);
        }catch(JSONException|IllegalArgumentException e){
            throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.FORMAT);
        }catch(OrtException|LinkageError e){
            // Do not disclose local paths or private model inputs through exceptions or logs.
            throw new PhotoModelUnavailable(PhotoModelUnavailable.Reason.RUNTIME);
        }finally{
            closeQuietly(sem);closeQuietly(sens);
            if(opts!=null)opts.close();
            wipe(semBytes);wipe(sensBytes);wipe(tokBytes);
        }
    }
    static TinyClipAsciiTokenizer loadTokenizer(byte[] bytes)throws JSONException{
        JSONObject model=new JSONObject(new String(bytes,StandardCharsets.UTF_8)).getJSONObject("model");
        if(!model.getString("type").equals("BPE")||!model.getString("end_of_word_suffix").equals("</w>"))
            throw new IllegalArgumentException("Unsupported tokenizer model");
        JSONObject obj=model.getJSONObject("vocab");
        if(obj.length()!=49408)throw new IllegalArgumentException("Unexpected vocabulary length");
        HashMap<String,Integer> vocab=new HashMap<>();
        for(Iterator<String> it=obj.keys();it.hasNext();){String key=it.next();vocab.put(key,obj.getInt(key));}
        JSONArray array=model.getJSONArray("merges");
        if(array.length()>50_000)throw new IllegalArgumentException("Unexpected merge length");
        ArrayList<String> merges=new ArrayList<>();
        for(int i=0;i<array.length();i++){
            Object value=array.get(i);
            if(value instanceof String str)merges.add(str);
            else if(value instanceof JSONArray pair && pair.length()==2)
                merges.add(pair.getString(0)+" "+pair.getString(1));
            else throw new IllegalArgumentException("Unexpected merge format");
        }
        return new TinyClipAsciiTokenizer(vocab,merges);
    }
    private static FloatBuffer floats(int n){return ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder()).asFloatBuffer();}
    private static LongBuffer longs(int n){return ByteBuffer.allocateDirect(n*8).order(ByteOrder.nativeOrder()).asLongBuffer();}
    private static void wipe(byte[] data){if(data!=null)Arrays.fill(data,(byte)0);}
    private static void wipe(FloatBuffer b){b.clear();while(b.hasRemaining())b.put(0f);b.clear();}
    private static void wipe(LongBuffer b){b.clear();while(b.hasRemaining())b.put(0L);b.clear();}
    private void requireOpen(){if(closed)throw new IllegalStateException("Offline session closed");}
    private static void closeQuietly(OrtSession s){if(s!=null)try{s.close();}catch(OrtException ignored){}}

    @Override public synchronized float[] sensitive(float[] input){
        requireOpen();
        if(input==null||input.length!=sensitiveBuffer.capacity())throw new IllegalArgumentException("Invalid tensor");
        sensitiveBuffer.clear();sensitiveBuffer.put(input).flip();
        try(OnnxTensor tensor=OnnxTensor.createTensor(env,sensitiveBuffer,new long[]{1,3,384,384});
            OrtSession.Result out=sensitive.run(Map.of("pixel_values",tensor),Set.of("logits"))){
            return rows(out,"logits",1,2)[0];
        }catch(OrtException ex){throw new IllegalStateException("Offline sensitive inference failed");}
        finally{wipe(sensitiveBuffer);}
    }
    @Override public synchronized PhotoInferenceSession.Embeddings semantic(float[] input,String query){
        requireOpen();
        if(input==null||input.length!=semanticBuffer.capacity())throw new IllegalArgumentException("Invalid tensor");
        semanticBuffer.clear();semanticBuffer.put(input).flip();
        float[][] image=null,text=null;
        try(TinyClipAsciiTokenizer.Tokens prompt=tokenizer.encode(query);
            TinyClipAsciiTokenizer.Tokens neutral=tokenizer.encode("a photo")){
            tokenBuffer.clear();tokenBuffer.put(prompt.ids()).put(neutral.ids()).flip();
            maskBuffer.clear();maskBuffer.put(prompt.mask()).put(neutral.mask()).flip();
            try(OnnxTensor pixels=OnnxTensor.createTensor(env,semanticBuffer,new long[]{1,3,224,224});
                OnnxTensor tokens=OnnxTensor.createTensor(env,tokenBuffer,new long[]{2,77});
                OnnxTensor mask=OnnxTensor.createTensor(env,maskBuffer,new long[]{2,77})){
                Map<String,OnnxTensor> feed=new HashMap<>();
                feed.put("pixel_values",pixels);feed.put("input_ids",tokens);
                if(semantic.getInputNames().contains("attention_mask"))feed.put("attention_mask",mask);
                try(OrtSession.Result out=semantic.run(feed,Set.of("image_embeds","text_embeds"))){
                    image=rows(out,"image_embeds",1,512);text=rows(out,"text_embeds",2,512);
                    return new PhotoInferenceSession.Embeddings(image[0].clone(),text[0].clone());
                }
            }
        }catch(OrtException ex){throw new IllegalStateException("Offline semantic inference failed");}
        finally{
            wipe(semanticBuffer);wipe(tokenBuffer);wipe(maskBuffer);
            wipeRows(image);wipeRows(text);
        }
    }
    /** Candidate-only text reuse: exact pinned graph has no cross-modal input
     * dependencies on Linux CPU. Before any indexed use, require matching
     * native Android results across distinct synthetic inputs in this engine.
     * One neutral tensor still enters the combined graph for each new query;
     * no owner image is decoded or recomputed for a cached record. */
    @Override public synchronized float[] indexTextEmbedding(String query){
        requireOpen();
        if(!indexParityChecked){
            float[] neutral=new float[3*224*224],other=new float[3*224*224];
            Arrays.fill(other,0.5f);
            PhotoInferenceSession.Embeddings a=null,b=null,c=null;
            try{
                a=semantic(neutral,"a photo of a blue square");
                b=semantic(other,"a photo of a blue square");
                c=semantic(neutral,"a photo of a red circle");
                if(!Arrays.equals(a.text(),b.text())||!Arrays.equals(a.image(),c.image())||
                   Arrays.equals(a.image(),b.image())||Arrays.equals(a.text(),c.text()))
                    throw new SecurityException("Indexed model parity unavailable");
                indexParityChecked=true;
            }finally{wipe(neutral);wipe(other);wipeEmbeddings(a);wipeEmbeddings(b);wipeEmbeddings(c);}
        }
        float[] neutral=new float[3*224*224];
        PhotoInferenceSession.Embeddings result=null;
        try{
            result=semantic(neutral,query);
            return result.text().clone();
        }finally{wipe(neutral);wipeEmbeddings(result);}
    }
    private static void wipe(float[] data){if(data!=null)Arrays.fill(data,0f);}
    private static void wipeEmbeddings(PhotoInferenceSession.Embeddings result){
        if(result!=null){wipe(result.image());wipe(result.text());}
    }
    private static float[][] rows(OrtSession.Result result,String name,int count,int width)throws OrtException{
        Object value=result.get(name).orElseThrow().getValue();
        if(!(value instanceof float[][] rows))throw new IllegalStateException("Unexpected model output");
        if(rows.length!=count){wipeRows(rows);throw new IllegalStateException("Unexpected output shape");}
        for(float[] row:rows){
            if(row==null||row.length!=width){wipeRows(rows);throw new IllegalStateException("Unexpected output shape");}
            for(float x:row)if(!Float.isFinite(x)){wipeRows(rows);throw new IllegalStateException("Invalid model output");}
        }
        return rows;
    }
    private static void wipeRows(float[][] rows){if(rows!=null)for(float[] row:rows)if(row!=null)Arrays.fill(row,0f);}
    @Override public synchronized void close(){
        if(closed)return;closed=true;
        wipe(semanticBuffer);wipe(sensitiveBuffer);wipe(tokenBuffer);wipe(maskBuffer);
        closeQuietly(semantic);closeQuietly(sensitive);options.close();
    }
}
