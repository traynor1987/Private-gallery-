package uk.co.traynor.privategallery.core.photointelligence;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Authenticate the full bounded original stream without decoding or persisting
 * any source bytes. Caller owns the existing authenticated repository stream. */
final class PhotoOriginalIntegrity {
    private static void require(BooleanSupplier current){if(!current.getAsBoolean())throw new SecurityException("Photo authority ended");}
    static void verify(InputStream source,long expectedSize,byte[] expectedDigest,BooleanSupplier current)throws IOException {
        if(source==null||expectedSize<1||expectedSize>16L*1024*1024||expectedDigest==null||expectedDigest.length!=32)
            throw new IOException("Invalid photo identity");
        require(current);
        MessageDigest digest;
        try{digest=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException unavailable){throw new SecurityException("Photo verification unavailable");}
        byte[] buffer=new byte[65536],actual=null;
        try{
            long remaining=expectedSize;
            while(remaining>0){
                require(current);
                int count=source.read(buffer,0,(int)Math.min(buffer.length,remaining));
                if(count<=0||count>remaining)throw new IOException("Photo original changed");
                digest.update(buffer,0,count);remaining-=count;
            }
            require(current);
            if(source.read()!=-1)throw new IOException("Photo original changed");
            actual=digest.digest();
            require(current);
            if(!MessageDigest.isEqual(actual,expectedDigest))throw new IOException("Photo original changed");
            require(current);
        }finally{Arrays.fill(buffer,(byte)0);if(actual!=null)Arrays.fill(actual,(byte)0);}
    }
}
