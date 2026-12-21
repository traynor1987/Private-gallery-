package uk.co.traynor.privategallery.core.photointelligence;

import static org.junit.Assert.*;
import org.junit.Test;

public class PhotoScanLifetimeTest {
    private static final class Engine implements PhotoInferenceSession.Engine {
        int calls,closes;
        boolean failClose;
        public float[] sensitive(float[] pixels){calls++;return new float[]{0,1};}
        public PhotoInferenceSession.Embeddings semantic(float[] pixels,String query){
            assertEquals("synthetic photo",query);calls++;
            float[] image=new float[512],text=new float[512];image[0]=1f;text[0]=1f;
            return new PhotoInferenceSession.Embeddings(image,text);
        }
        public void close(){closes++;if(failClose)throw new IllegalStateException("synthetic native close failure");}
    }
    private PhotoScanLifetime lifetime(Engine e,String query){
        return new PhotoScanLifetime(new PhotoInferenceSession(()->true,()->true,e),query);
    }
    private void denied(Runnable r){
        try{r.run();fail("Must reject incorrect phase");}catch(IllegalStateException expected){}
    }
    @Test public void terminalReviewRetiresInferenceAndRejectsFurtherScanning(){
        Engine e=new Engine();
        PhotoScanLifetime life=lifetime(e,null);
        denied(life::requireReview);
        life.bindQuery("synthetic photo");
        denied(()->life.bindQuery("replacement query"));
        life.requireScanning();
        int[] semantic=new int[224*224],sensitive=new int[384*384];
        java.util.Arrays.fill(semantic,0xff000000);java.util.Arrays.fill(sensitive,0xff000000);
        assertEquals(1.0,life.evaluate(PhotoReviewPolicy.Source.DEVICE,semantic,sensitive).semanticScore(),0.00001);
        assertEquals(2,e.calls);
        life.finish();
        assertEquals(1,e.closes);
        life.requireReview();
        denied(life::requireScanning);
        denied(()->life.bindQuery("synthetic photo"));
        denied(()->life.evaluate(PhotoReviewPolicy.Source.DEVICE,null,null));
        denied(life::finish);
        assertEquals(2,e.calls);
        life.close();
        denied(life::requireReview);
        assertEquals(1,e.closes);
    }
    @Test public void revokedScanCloseCannotBecomeReview(){
        Engine e=new Engine();
        PhotoScanLifetime life=lifetime(e,"synthetic photo");
        life.close();
        denied(life::finish);
        denied(life::requireReview);
        denied(life::requireScanning);
        life.close();
        assertEquals(1,e.closes);
    }
    @Test public void failedNativeRetirementNeverOpensReview(){
        Engine e=new Engine();e.failClose=true;
        PhotoScanLifetime life=lifetime(e,"synthetic photo");
        denied(life::finish);
        denied(life::requireReview);
        denied(life::requireScanning);
        life.close();
        assertEquals(1,e.closes);
    }
}
