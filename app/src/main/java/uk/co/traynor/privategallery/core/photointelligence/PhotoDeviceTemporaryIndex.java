package uk.co.traynor.privategallery.core.photointelligence;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.BooleanSupplier;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** One explicit device-only, process-lifetime lease. No persistence, restore,
 * vault owners, cloud, automatic enrollment or caller-supplied generation. */
final class PhotoDeviceTemporaryIndex implements AutoCloseable {
    static final int MAX = 16, MAX_BYTES = 16 * 1024 * 1024;
    private final byte[] key = new byte[32];
    private final Map<String,byte[]> records = new LinkedHashMap<>();
    private final Set<String> selected;
    private final BooleanSupplier authority;
    private volatile boolean retired;
    PhotoDeviceTemporaryIndex(List<String> selection, BooleanSupplier authority) {
        if(selection==null||selection.isEmpty()||selection.size()>MAX||new HashSet<>(selection).size()!=selection.size()||
            selection.stream().anyMatch(s->s==null||!s.matches("content://media/picker/[0-9]+/com\\.android\\.providers\\.media\\.photopicker/media/[0-9]+")))
            throw new SecurityException("Unsupported local photo selection");
        this.selected=new LinkedHashSet<>(selection);
        this.authority=Objects.requireNonNull(authority);
        requireCurrent();
        new SecureRandom().nextBytes(key);
    }
    void requireCurrent(){
        try{if(retired||!authority.getAsBoolean())throw new SecurityException("Device photo task ended");}
        catch(RuntimeException e){retire();throw e;}
    }
    private void requireMember(String uri){
        requireCurrent();
        if(!selected.contains(uri))throw new SecurityException("Photo not selected");
    }
    // Digest is authenticated as AAD, never retained in plaintext.
    private byte[] aad(String uri,byte[] digest){
        if(digest==null||digest.length!=32)throw new SecurityException("Invalid revision");
        byte[] u=uri.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        return ByteBuffer.allocate(4+u.length+digest.length).putInt(u.length).put(u).put(digest).array();
    }
    synchronized void put(String uri,byte[] digest,float[] vector,double sensitive) {
        requireMember(uri);
        if(vector==null||vector.length!=512||!Double.isFinite(sensitive)||sensitive<0||sensitive>1)
            throw new SecurityException("Invalid index record");
        double norm=0;
        for(float v:vector){if(!Float.isFinite(v))throw new SecurityException("Invalid vector");norm+=(double)v*v;}
        if(norm<=0||!Double.isFinite(norm))throw new SecurityException("Invalid vector");
        byte[] clear=new byte[8+512*4], iv=new byte[12], cipher=null, associated=aad(uri,digest);
        try{
            ByteBuffer b=ByteBuffer.wrap(clear).putDouble(sensitive);for(float v:vector)b.putFloat(v);
            new SecureRandom().nextBytes(iv);
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));c.updateAAD(associated);
            cipher=c.doFinal(clear);
            requireMember(uri);
            byte[] old=records.put(uri,ByteBuffer.allocate(iv.length+cipher.length).put(iv).put(cipher).array());
            if(old!=null)Arrays.fill(old,(byte)0);
            requireCurrent();
        }catch(GeneralSecurityException e){retire();throw new SecurityException("Device index failed");}
        finally{Arrays.fill(clear,(byte)0);Arrays.fill(iv,(byte)0);Arrays.fill(associated,(byte)0);if(cipher!=null)Arrays.fill(cipher,(byte)0);}
    }
    record Match(double similarity,double sensitive){}
    synchronized Match match(String uri,byte[] digest,float[] query){
        requireMember(uri);
        byte[] envelope=records.get(uri);
        if(envelope==null)throw new SecurityException("Photo not indexed");
        byte[] clear=null,associated=aad(uri,digest);
        float[] vec=new float[512];
        try{
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,envelope,0,12));
            c.updateAAD(associated);
            clear=c.doFinal(envelope,12,envelope.length-12);
            ByteBuffer b=ByteBuffer.wrap(clear);double score=b.getDouble();for(int i=0;i<vec.length;i++)vec[i]=b.getFloat();
            double similarity=PhotoModelMath.cosine(vec,query);
            requireMember(uri);
            return new Match(similarity,score);
        }catch(GeneralSecurityException e){retire();throw new SecurityException("Photo changed; start again");}
        finally{Arrays.fill(associated,(byte)0);Arrays.fill(vec,0);if(clear!=null)Arrays.fill(clear,(byte)0);}
    }
    void retire(){retired=true;}
    @Override public synchronized void close(){
        retire();Arrays.fill(key,(byte)0);for(byte[] record:records.values())Arrays.fill(record,(byte)0);
        records.clear();selected.clear();
    }
}
