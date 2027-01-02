package uk.co.traynor.privategallery.core.photointelligence;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Device-only checkpoint codec. Exact selection/model/byte identity is AAD;
 * only fixed-size envelopes reach the device's private storage. */
final class PhotoDeviceCheckpointCodec {
    private static final byte[] MARKER={0x4e,0x4f,0x56,0x41,0x44,0x50,0x49,0x31};
    private static final int BODY=8+512*4;
    private PhotoDeviceCheckpointCodec(){}
    record Record(float[] vector,double sensitive) implements AutoCloseable {
        @Override public void close(){Arrays.fill(vector,0);}
    }
    static byte[] binding(List<String> exactSelection,String modelIdentity,int ordinal,byte[] revision){
        if(exactSelection==null||exactSelection.isEmpty()||exactSelection.size()>16||modelIdentity==null||
             ordinal< -1||ordinal>=exactSelection.size()||(ordinal>=0&&(revision==null||revision.length!=32)))
            throw new SecurityException("Invalid checkpoint binding");
        byte[] raw=null;
        try{
            var bytes=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(bytes)){
                out.writeUTF("Nova:device-picker-checkpoint:v1");out.writeUTF(modelIdentity);
                out.writeInt(exactSelection.size());for(String uri:exactSelection)out.writeUTF(uri);
                out.writeInt(ordinal);if(ordinal>=0)out.write(revision);
            }
            raw=bytes.toByteArray();
            return MessageDigest.getInstance("SHA-256").digest(raw);
        }catch(Exception e){throw new SecurityException("Checkpoint binding unavailable");}
        finally{if(raw!=null)Arrays.fill(raw,(byte)0);}
    }
    private static byte[] seal(SecretKey key,byte[] aad,byte[] plain){
        byte[] encrypted=null,iv=null;
        try{
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key);
            c.updateAAD(aad);iv=c.getIV();if(iv.length!=12)throw new SecurityException("Invalid checkpoint nonce");
            encrypted=c.doFinal(plain);
            return ByteBuffer.allocate(12+encrypted.length).put(iv).put(encrypted).array();
        }catch(GeneralSecurityException e){throw new SecurityException("Checkpoint encryption unavailable");}
        finally{if(encrypted!=null)Arrays.fill(encrypted,(byte)0);if(iv!=null)Arrays.fill(iv,(byte)0);}
    }
    private static byte[] open(SecretKey key,byte[] aad,byte[] envelope,int expected){
        if(envelope==null||envelope.length!=12+16+expected)throw new SecurityException("Invalid checkpoint");
        try{
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,envelope,0,12));c.updateAAD(aad);
            return c.doFinal(envelope,12,envelope.length-12);
        }catch(GeneralSecurityException e){throw new SecurityException("Checkpoint authentication unavailable");}
    }
    static byte[] createMarker(SecretKey key,byte[] aad){return seal(key,aad,MARKER);}
    static void verifyMarker(SecretKey key,byte[] aad,byte[] envelope){
        byte[] plain=open(key,aad,envelope,MARKER.length);
        try{if(!Arrays.equals(plain,MARKER))throw new SecurityException("Invalid checkpoint");}
        finally{Arrays.fill(plain,(byte)0);}
    }
    static byte[] encode(SecretKey key,byte[] aad,float[] image,double score){
        if(image==null||image.length!=512||!Double.isFinite(score)||score<0||score>1)
            throw new SecurityException("Invalid checkpoint record");
        PhotoModelMath.cosine(image,image);
        byte[] plain=new byte[BODY];
        try{
            ByteBuffer b=ByteBuffer.wrap(plain).putDouble(score);for(float v:image)b.putFloat(v);
            return seal(key,aad,plain);
        }finally{Arrays.fill(plain,(byte)0);}
    }
    static Record decode(SecretKey key,byte[] aad,byte[] encrypted){
        byte[] plain=open(key,aad,encrypted,BODY);
        float[] image=new float[512];
        try{
            ByteBuffer b=ByteBuffer.wrap(plain);double score=b.getDouble();
            for(int i=0;i<512;i++)image[i]=b.getFloat();
            PhotoModelMath.cosine(image,image);
            if(!Double.isFinite(score)||score<0||score>1)throw new SecurityException("Invalid checkpoint");
            Record result=new Record(image,score);image=null;return result;
        }finally{Arrays.fill(plain,(byte)0);if(image!=null)Arrays.fill(image,0);}
    }
}
