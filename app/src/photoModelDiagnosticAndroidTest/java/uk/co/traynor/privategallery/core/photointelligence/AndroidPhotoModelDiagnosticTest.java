package uk.co.traynor.privategallery.core.photointelligence;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Opt-in debug-only synthetic diagnostic. No owner photos or cloud requests. */
@RunWith(AndroidJUnit4.class)
public final class AndroidPhotoModelDiagnosticTest {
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
    @Test public void exactAndroidCandidateUsesIndependentEphemeralTextEmbedding(){
        var context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        try(var engine=AndroidPhotoOnnxEngine.open(context.getAssets())){
            float[] image=new float[3*224*224];java.util.Arrays.fill(image,0.75f);
            String query="a synthetic striped shape";
            var direct=engine.semantic(image,query);
            float[] indexedText=engine.indexTextEmbedding(query);
            try{
                assertArrayEquals(direct.text(),indexedText,0f);
                assertEquals(PhotoModelMath.cosine(direct.image(),direct.text()),
                    PhotoModelMath.cosine(direct.image(),indexedText),0.0);
            }finally{
                java.util.Arrays.fill(image,0f);java.util.Arrays.fill(indexedText,0f);
                java.util.Arrays.fill(direct.image(),0f);java.util.Arrays.fill(direct.text(),0f);
            }
        }
    }
}
