package uk.co.traynor.privategallery.core.photointelligence;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoDeviceCheckpointCodecTest {
    private static final List<String> EXACT=List.of("content://media/picker/0/local/media/1","content://media/picker/0/local/media/2");
    private static final String MODEL="verified-model-id";
    private static SecretKeySpec key(int v){byte[] bytes=new byte[32];bytes[0]=(byte)v;return new SecretKeySpec(bytes,"AES");}
    private static void denied(Runnable action){try{action.run();fail("Expected denial");}catch(SecurityException expected){}}
    @Test public void exactManifestAndRecordRoundTrip(){
        byte[] marker=PhotoDeviceCheckpointCodec.binding(EXACT,MODEL,-1,null);
        byte[] envelope=PhotoDeviceCheckpointCodec.createMarker(key(1),marker);
        PhotoDeviceCheckpointCodec.verifyMarker(key(1),marker,envelope);
        byte[] digest=new byte[32];byte[] aad=PhotoDeviceCheckpointCodec.binding(EXACT,MODEL,0,digest);
        float[] v=new float[512];v[3]=1f;
        byte[] encrypted=PhotoDeviceCheckpointCodec.encode(key(1),aad,v,0.2);
        try(var result=PhotoDeviceCheckpointCodec.decode(key(1),aad,encrypted)){
            assertEquals(1.0,result.vector()[3],0.0);assertEquals(0.2,result.sensitive(),0.0);
        }
    }
    @Test public void wrongSelectionModelAndOrdinalDenied(){
        byte[] digest=new byte[32];
        byte[] marker=PhotoDeviceCheckpointCodec.createMarker(key(1),PhotoDeviceCheckpointCodec.binding(EXACT,MODEL,-1,null));
        denied(()->PhotoDeviceCheckpointCodec.verifyMarker(key(1),PhotoDeviceCheckpointCodec.binding(List.of(EXACT.get(0)),MODEL,-1,null),marker));
        denied(()->PhotoDeviceCheckpointCodec.verifyMarker(key(1),PhotoDeviceCheckpointCodec.binding(EXACT,"changed",-1,null),marker));
        float[] v=new float[512];v[0]=1f;
        byte[] encrypted=PhotoDeviceCheckpointCodec.encode(key(1),PhotoDeviceCheckpointCodec.binding(EXACT,MODEL,0,digest),v,0.2);
        denied(()->PhotoDeviceCheckpointCodec.decode(key(1),PhotoDeviceCheckpointCodec.binding(EXACT,MODEL,1,digest),encrypted));
    }
    @Test public void byteRevisionTamperAndDestroyedKeyDenied(){
        byte[] digest=new byte[32],changed=new byte[32];changed[0]=1;
        byte[] aad=PhotoDeviceCheckpointCodec.binding(EXACT,MODEL,0,digest);
        float[] v=new float[512];v[0]=1;
        byte[] envelope=PhotoDeviceCheckpointCodec.encode(key(1),aad,v,0.2);
        denied(()->PhotoDeviceCheckpointCodec.decode(key(1),PhotoDeviceCheckpointCodec.binding(EXACT,MODEL,0,changed),envelope));
        denied(()->PhotoDeviceCheckpointCodec.decode(key(2),aad,envelope));
        envelope[envelope.length-1]^=1;
        denied(()->PhotoDeviceCheckpointCodec.decode(key(1),aad,envelope));
    }
}
