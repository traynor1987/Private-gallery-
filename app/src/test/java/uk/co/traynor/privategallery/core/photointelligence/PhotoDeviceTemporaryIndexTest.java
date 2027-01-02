package uk.co.traynor.privategallery.core.photointelligence;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoDeviceTemporaryIndexTest {
    private static final String A="content://media/picker/0/com.android.providers.media.photopicker/media/1";
    private static final String B="content://media/picker/0/com.android.providers.media.photopicker/media/2";
    private static final String CLOUD="content://media/picker/0/cloud.example/media/1";
    private static float[] vector(){float[] f=new float[512];f[0]=1;return f;}
    private static void denied(Runnable action){try{action.run();fail("Expected denial");}catch(SecurityException expected){}}
    @Test public void indexSearchExactSelectionAndByteRevision(){
        try(var index=new PhotoDeviceTemporaryIndex(List.of(A),()->true)){
            byte[] digest=new byte[32];digest[0]=1;
            index.put(A,digest,vector(),0.25);
            assertEquals(1.0,index.match(A,digest,vector()).similarity(),0.0);
            assertEquals(0.25,index.match(A,digest,vector()).sensitive(),0.0);
            denied(()->index.put(B,digest,vector(),0.25));
            byte[] changed=digest.clone();changed[0]=2;
            denied(()->index.match(A,changed,vector()));
            denied(()->index.match(A,digest,vector()));
        }
    }
    @Test public void revokedConsentCannotRevive(){
        AtomicBoolean live=new AtomicBoolean(true);
        try(var index=new PhotoDeviceTemporaryIndex(List.of(A),live::get)){
            byte[] digest=new byte[32];
            index.put(A,digest,vector(),0.25);
            live.set(false);
            denied(()->index.match(A,digest,vector()));
            live.set(true);
            denied(()->index.put(A,digest,vector(),0.25));
        }
    }
    @Test public void rejectMissingConsentCloudDuplicateAndWrongProvider(){
        denied(()->new PhotoDeviceTemporaryIndex(List.of(A),()->false));
        denied(()->new PhotoDeviceTemporaryIndex(List.of(CLOUD),()->true));
        denied(()->new PhotoDeviceTemporaryIndex(List.of(A,A),()->true));
        denied(()->new PhotoDeviceTemporaryIndex(List.of("content://media/external/images/media/1"),()->true));
    }
    @Test public void closeAndInvalidRecordCannotPublish(){
        var index=new PhotoDeviceTemporaryIndex(List.of(A),()->true);
        byte[] digest=new byte[32];
        denied(()->index.put(A,digest,new float[512],0.25));
        denied(()->index.match(A,digest,vector()));
        index.close();
        denied(()->index.put(A,digest,vector(),0.25));
    }
}
