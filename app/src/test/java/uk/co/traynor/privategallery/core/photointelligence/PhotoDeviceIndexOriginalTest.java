package uk.co.traynor.privategallery.core.photointelligence;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public final class PhotoDeviceIndexOriginalTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    private static PhotoDeviceIndexOriginal.Binding binding(long id,long revision,long size){
        return new PhotoDeviceIndexOriginal.Binding("synthetic-volume","v1",id,1,revision,size);
    }
    private static PhotoDeviceIndexOriginal capture(PhotoDeviceIndexOriginal.Binding binding,byte[] bytes)throws IOException {
        return PhotoDeviceIndexOriginal.capture(binding,new ByteArrayInputStream(bytes),()->true,()->true);
    }
    private static void denied(Throwing action)throws Exception {
        try{action.run();throw new AssertionError("Expected denial");}
        catch(SecurityException|IOException|IllegalArgumentException expected){}
    }
    private interface Throwing{void run()throws Exception;}

    @Test public void exactReadableIdentityIncludesSourceAndBytes()throws Exception{
        byte[] bytes=new byte[65_543];for(int i=0;i<bytes.length;i++)bytes[i]=(byte)(i*37);
        var b=binding(7,1,bytes.length);
        try(var original=capture(b,bytes)){
            byte[] identity=original.fingerprintCopy();
            check(identity.length==32&&original.matches(b,identity));
            check(!original.matches(binding(8,1,bytes.length),identity));
            check(!original.matches(binding(7,2,bytes.length),identity));
            var newVersion=new PhotoDeviceIndexOriginal.Binding("synthetic-volume","v2",7,1,1,bytes.length);
            var otherVolume=new PhotoDeviceIndexOriginal.Binding("other-volume","v1",7,1,1,bytes.length);
            for(var changed:new PhotoDeviceIndexOriginal.Binding[]{newVersion,otherVolume,binding(8,1,bytes.length),binding(7,2,bytes.length)}){
                try(var other=capture(changed,bytes)){
                    check(!Arrays.equals(other.fingerprintCopy(),identity));
                }
            }
            try(var fresh=capture(b,bytes)){check(fresh.matches(b,identity));}
            for(int i:new int[]{0,32767,32768,bytes.length-1}){
                byte[] mutated=bytes.clone();mutated[i]^=1;
                try(var other=capture(b,mutated)){check(!other.matches(b,identity));}
            }
            AtomicReference<ByteBuffer> borrowed=new AtomicReference<>();
            original.useReadable(view->{
                check(view.isReadOnly()&&view.remaining()==bytes.length);
                for(byte expected:bytes)check(view.get()==expected);
                borrowed.set(view); // synthetic zeroization observation only
            });
            original.close();
            var retired=borrowed.get();retired.rewind();
            while(retired.hasRemaining())check(retired.get()==0);
            denied(original::fingerprintCopy);
            Arrays.fill(identity,(byte)0);
        }
    }
    @Test public void boundsAndMalformedProviderReadsFailClosed()throws Exception{
        byte[] bytes=new byte[10];var b=binding(7,1,bytes.length);
        denied(()->binding(7,1,0));
        denied(()->binding(7,1,PhotoDeviceIndexOriginal.MAX_BYTES+1));
        denied(()->capture(b,Arrays.copyOf(bytes,9)));
        denied(()->capture(b,Arrays.copyOf(bytes,11)));
        InputStream stalled=new ByteArrayInputStream(bytes){
            @Override public synchronized int read(byte[] output,int offset,int length){return 0;}
        };
        denied(()->PhotoDeviceIndexOriginal.capture(b,stalled,()->true,()->true));
        InputStream fragmented=new ByteArrayInputStream(bytes){
            @Override public synchronized int read(byte[] output,int offset,int length){return super.read(output,offset,Math.min(length,3));}
        };
        try(var exact=PhotoDeviceIndexOriginal.capture(b,fragmented,()->true,()->true);
            var regular=capture(b,bytes)){check(exact.matches(b,regular.fingerprintCopy()));}
    }
    @Test public void observedRevocationAndExactRowChangeRetireOriginal()throws Exception{
        byte[] bytes={1,2,3};var b=binding(7,1,bytes.length);
        AtomicBoolean live=new AtomicBoolean(true);
        InputStream revokeAtEof=new ByteArrayInputStream(bytes){
            @Override public synchronized int read(){live.set(false);return super.read();}
        };
        denied(()->PhotoDeviceIndexOriginal.capture(b,revokeAtEof,live::get,()->true));
        AtomicBoolean exact=new AtomicBoolean(true);live.set(true);
        InputStream changed=new ByteArrayInputStream(bytes){
            @Override public synchronized int read(){exact.set(false);return super.read();}
        };
        denied(()->PhotoDeviceIndexOriginal.capture(b,changed,live::get,exact::get));
        exact.set(true);
        try(var original=PhotoDeviceIndexOriginal.capture(b,new ByteArrayInputStream(bytes),live::get,exact::get)){
            denied(()->original.useReadable(view->exact.set(false)));
            exact.set(true);denied(original::fingerprintCopy);
        }
        AtomicReference<String> permission=new AtomicReference<>("FULL");
        var scope=new PhotoReviewPermissionScope<String>(permission::get);
        try(var original=PhotoDeviceIndexOriginal.capture(b,new ByteArrayInputStream(bytes),scope::active,()->true)){
            permission.set(null);denied(original::fingerprintCopy);
            permission.set("FULL");denied(original::fingerprintCopy);
        }
    }
    public static void main(String[] args)throws Exception{
        var test=new PhotoDeviceIndexOriginalTest();
        test.exactReadableIdentityIncludesSourceAndBytes();
        test.boundsAndMalformedProviderReadsFailClosed();
        test.observedRevocationAndExactRowChangeRetireOriginal();
        System.out.println("PASS 3 Device readable-original identity fixtures");
    }
}
