package uk.co.traynor.privategallery.core.photointelligence;

import java.io.File;
import java.nio.file.Files;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real encrypted catalogue, synthetic model adapter: no model or original owner data. */
public class PhotoIndexedInferenceTest {
    private static int[] pixels(int n){int[] v=new int[n];java.util.Arrays.fill(v,0xff000000);return v;}
    private static float[] vector(){float[] v=new float[512];v[0]=1;return v;}
    private static final class Engine implements PhotoInferenceSession.Engine {
        int classifierCalls,imageCalls,textCalls;
        float[] borrowedImage,borrowedText;
        public float[] sensitive(float[] input){classifierCalls++;return new float[]{0,0};}
        public PhotoInferenceSession.Embeddings semantic(float[] input,String query){
            imageCalls++;borrowedImage=vector();
            return new PhotoInferenceSession.Embeddings(borrowedImage,vector());
        }
        public float[] indexTextEmbedding(String query){textCalls++;borrowedText=vector();return borrowedText;}
        public void close(){}
    }
    @Test public void exactEncryptedReuseSkipsBothPhotoInferenceGraphs()throws Exception{
        File root=Files.createTempDirectory("photo-index-reuse").toFile();
        try{
            var authority=new PhotoIndexDurableStoreTest.Authority();
            var keys=new PhotoIndexDurableStoreTest.Keys();
            var catalogue=PhotoIndexDurableStoreTest.store(root,authority,keys,true);
            String pin="a".repeat(64);
            var binding=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,"fixture",pin+":8",pin,pin,pin,1);
            var first=new Engine();
            try(var inference=new PhotoInferenceSession(()->true,()->true,first)){
                var fresh=inference.evaluateAndCapture(PhotoReviewPolicy.Source.PRIMARY,pixels(224*224),pixels(384*384),
                    "a synthetic photo",(image,sensitive)->catalogue.put(binding,image,sensitive));
                assertEquals(0.5,fresh.sensitiveScore(),0);assertEquals(1.0,fresh.semanticScore(),0);
            }
            assertTrue(first.imageCalls==1&&first.classifierCalls==1&&first.textCalls==0);
            assertEquals(0,first.borrowedImage[0],0);
            var second=new Engine();
            try(var inference=new PhotoInferenceSession(()->true,()->true,second)){
                for(int i=0;i<2;i++)try(var record=PhotoIndexDurableStoreTest.store(root,authority,keys,false).lookup(binding)){
                    var reused=inference.evaluateCached(PhotoReviewPolicy.Source.PRIMARY,record,"a different synthetic query");
                    assertEquals(0.5,reused.sensitiveScore(),0);assertEquals(1.0,reused.semanticScore(),0);
                }
                try(var record=PhotoIndexDurableStoreTest.store(root,authority,keys,false).lookup(binding)){
                    PhotoIndexDurableStoreTest.deny(()->inference.evaluateCached(PhotoReviewPolicy.Source.HIDDEN,record,"a different synthetic query"));
                    PhotoIndexDurableStoreTest.deny(()->inference.evaluateCached(PhotoReviewPolicy.Source.DEVICE,record,"a different synthetic query"));
                }
                assertTrue(second.imageCalls==0&&second.classifierCalls==0&&second.textCalls==1);
            }
            assertEquals(0,second.borrowedText[0],0);
            try(var record=PhotoIndexDurableStoreTest.store(root,authority,keys,false).lookup(binding)){
                authority.live=false;
                try(var inference=new PhotoInferenceSession(()->true,()->true,new Engine())){
                    PhotoIndexDurableStoreTest.deny(()->inference.evaluateCached(PhotoReviewPolicy.Source.PRIMARY,record,"synthetic"));
                }
            }
        }finally{PhotoIndexDurableStoreTest.removeTree(root);}
    }
    public static void main(String[] args)throws Exception{new PhotoIndexedInferenceTest().exactEncryptedReuseSkipsBothPhotoInferenceGraphs();}
}
