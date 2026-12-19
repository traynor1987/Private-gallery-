package uk.co.traynor.privategallery.core.photointelligence;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.json.JSONObject;
import org.json.JSONArray;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Opt-in debug-only synthetic diagnostic. No owner photos or cloud requests. */
@RunWith(AndroidJUnit4.class)
public final class AndroidPhotoModelDiagnosticTest {
    @Test public void exactTokenizerMatchesPinnedReference() throws Exception {
        var assets=InstrumentationRegistry.getInstrumentation().getTargetContext().getAssets();
        byte[] verified=PhotoModelAssets.tokenizer(assets.open(PhotoModelAssets.TOKENIZER_ASSET));
        TinyClipAsciiTokenizer tokenizer;
        try{tokenizer=AndroidPhotoOnnxEngine.loadTokenizer(verified);}finally{Arrays.fill(verified,(byte)0);}
        JSONObject reference;
        try(var input=assets.open("photointelligence/tokenizer-parity.json")){
            byte[] bytes=input.readNBytes(65537);
            assertTrue(bytes.length>0&&bytes.length<=65536);
            reference=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        }
        assertEquals(PhotoModelAssets.TOKENIZER_SHA,reference.getString("tokenizer_sha256"));
        JSONArray cases=reference.getJSONArray("cases");
        assertEquals(10,cases.length());
        for(int i=0;i<cases.length();i++){
            JSONObject row=cases.getJSONObject(i);
            JSONArray ids=row.getJSONArray("ids"),mask=row.getJSONArray("mask");
            assertEquals(77,ids.length());assertEquals(77,mask.length());
            try(var actual=tokenizer.encode(row.getString("query"))){
                for(int j=0;j<77;j++){assertEquals(ids.getLong(j),actual.ids()[j]);assertEquals(mask.getLong(j),actual.mask()[j]);}
            }
        }
    }
    @Test public void exactAssetCpuInferenceProducesFiniteExpectedOutputs(){
        var context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        try(var engine=AndroidPhotoOnnxEngine.open(context.getAssets())){
            float[] logits=engine.sensitive(new float[3*384*384]);
            assertEquals(2,logits.length);
            assertTrue(Double.isFinite(PhotoModelMath.sensitiveProbability(logits)));
            var result=engine.semantic(new float[3*224*224],"a photo of a blue square");
            assertEquals(512,result.image().length);
            assertEquals(512,result.text().length);
            assertTrue(Double.isFinite(PhotoModelMath.cosine(result.image(),result.text())));
        }
    }
}
