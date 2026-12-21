package uk.co.traynor.privategallery.core.photointelligence;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Candidate-only exact identity for the readable Device Gallery representation.
 * Never a permission token or durable consent evidence. No storage or logging. */
public final class PhotoDeviceIndexOriginal implements AutoCloseable {
    static final long MAX_BYTES=16L*1024*1024;
    private static final int CHUNK=32*1024;
    private static final byte[] DOMAIN="NovaOS:F03:device-readable-original:v1".getBytes(StandardCharsets.US_ASCII);

    record Binding(String volume,String version,long id,long added,long modified,long size) {
        Binding {
            if(!bounded(volume)||!bounded(version)||id<=0||added<=0||modified<added||size<=0||size>MAX_BYTES)
                throw new IllegalArgumentException("Device original identity unavailable");
        }
        private static boolean bounded(String value){
            return value!=null&&!value.isBlank()&&value.length()<=256&&value.getBytes(StandardCharsets.UTF_8).length<=256;
        }
        @Override public String toString(){return "Device original binding (redacted)";}
    }

    interface Readable { void use(ByteBuffer borrowed) throws Exception; }

    private final Binding binding;
    private final BooleanSupplier current,exactCurrent;
    private final byte[] bytes, fingerprint;
    private boolean closed;
    private PhotoDeviceIndexOriginal(Binding binding,BooleanSupplier current,BooleanSupplier exactCurrent,byte[] bytes,byte[] fingerprint){
        this.binding=binding;this.current=current;this.exactCurrent=exactCurrent;this.bytes=bytes;this.fingerprint=fingerprint;
    }
    private static void requireCurrent(BooleanSupplier current){
        if(!current.getAsBoolean())throw new SecurityException("Device original authority ended");
    }
    private void requireLive(){
        if(closed)throw new SecurityException("Device original retired");
        try{requireCurrent(current);requireCurrent(exactCurrent);requireCurrent(current);}
        catch(RuntimeException failure){close();throw failure;}
    }
    private static void part(MessageDigest digest,String field){
        byte[] bytes=field.getBytes(StandardCharsets.UTF_8);
        try{
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
            digest.update(bytes);
        }finally{Arrays.fill(bytes,(byte)0);}
    }
    private static MessageDigest digest(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException unavailable){throw new IllegalStateException("Device original digest unavailable");}
    }
    /** The caller owns/closes the source stream. The candidate owns bounded
     * bytes of that exact stream; decoding through useReadable cannot silently
     * switch to a different MediaStore stream with the same metadata. */
    static PhotoDeviceIndexOriginal capture(Binding binding,InputStream input,BooleanSupplier current,BooleanSupplier exactCurrent)throws IOException {
        Objects.requireNonNull(binding);Objects.requireNonNull(input);Objects.requireNonNull(current);Objects.requireNonNull(exactCurrent);
        requireCurrent(current);requireCurrent(exactCurrent);requireCurrent(current);
        byte[] bytes=new byte[(int)binding.size()], fingerprint=null;
        boolean succeeded=false;
        try{
            int offset=0;
            while(offset<bytes.length){
                requireCurrent(current);
                int request=Math.min(CHUNK,bytes.length-offset);
                int read=input.read(bytes,offset,request);
                requireCurrent(current);
                if(read<=0||read>request)throw new IOException("Device original length changed");
                offset+=read;
            }
            requireCurrent(current);
            int end=input.read();
            requireCurrent(current);
            if(end!=-1)throw new IOException("Device original length changed");
            MessageDigest digest=digest();
            digest.update(DOMAIN);
            part(digest,binding.volume());part(digest,binding.version());
            byte[] numbers=ByteBuffer.allocate(4*Long.BYTES).putLong(binding.id()).putLong(binding.added())
                .putLong(binding.modified()).putLong(binding.size()).array();
            try{digest.update(numbers);}finally{Arrays.fill(numbers,(byte)0);}
            int position=0;
            while(position<bytes.length){
                requireCurrent(current);
                int count=Math.min(CHUNK,bytes.length-position);
                digest.update(bytes,position,count);
                position+=count;
            }
            fingerprint=digest.digest();
            requireCurrent(current);requireCurrent(exactCurrent);requireCurrent(current);
            var result=new PhotoDeviceIndexOriginal(binding,current,exactCurrent,bytes,fingerprint);
            succeeded=true;
            return result;
        }finally{
            if(!succeeded){Arrays.fill(bytes,(byte)0);if(fingerprint!=null)Arrays.fill(fingerprint,(byte)0);}
        }
    }
    synchronized byte[] fingerprintCopy(){
        requireLive();byte[] copy=fingerprint.clone();
        try{requireLive();return copy;}
        catch(RuntimeException failure){Arrays.fill(copy,(byte)0);throw failure;}
    }
    synchronized boolean matches(Binding expected,byte[] expectedFingerprint){
        requireLive();
        boolean same=binding.equals(expected)&&expectedFingerprint!=null&&expectedFingerprint.length==32&&
            MessageDigest.isEqual(fingerprint,expectedFingerprint);
        requireLive();return same;
    }
    /** Borrowed read-only memory, no asynchronous use or retaining the view.
     * Caller owns and must erase any decoded pixels, including on failure. */
    synchronized void useReadable(Readable reader)throws Exception{
        requireLive();
        try{
            reader.use(ByteBuffer.wrap(bytes).asReadOnlyBuffer());
            requireLive();
        }catch(Throwable failure){close();throw failure;}
    }
    @Override public synchronized void close(){
        if(!closed){closed=true;Arrays.fill(bytes,(byte)0);Arrays.fill(fingerprint,(byte)0);}
    }
    @Override public String toString(){return "Device original (redacted)";}
}
