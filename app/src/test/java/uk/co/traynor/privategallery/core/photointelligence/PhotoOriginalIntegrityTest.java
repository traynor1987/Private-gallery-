package uk.co.traynor.privategallery.core.photointelligence;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoOriginalIntegrityTest {
    @Test public void exactOriginalAuthenticatedAndWrongOrTruncatedBytesDenied()throws Exception {
        byte[] content={1,2,3,4};
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(content);
        PhotoOriginalIntegrity.verify(new ByteArrayInputStream(content),4,digest,()->true);
        for(byte[] bad:new byte[][]{{1,2,3,5},{1,2,3},{1,2,3,4,5}})
            try{PhotoOriginalIntegrity.verify(new ByteArrayInputStream(bad),4,digest,()->true);fail("Wrong original accepted");}
            catch(IOException expected){}
        try{PhotoOriginalIntegrity.verify(new ByteArrayInputStream(content),4,digest,()->false);fail("Retired original accepted");}
        catch(SecurityException expected){}
    }
    public static void main(String[] args)throws Exception{new PhotoOriginalIntegrityTest().exactOriginalAuthenticatedAndWrongOrTruncatedBytesDenied();}
}
