package uk.co.traynor.privategallery.core.photointelligence;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoIndexConsentRetirementTest {
    @Test public void scopeRetirementNotifiesOnceAndLateSubscribersCannotMissIt()throws Exception{
        String pin="a".repeat(64);
        AtomicBoolean trusted=new AtomicBoolean(true);
        var consent=PhotoIndexConsent.confirmedIndexing(PhotoIndexRecordCipher.Space.HIDDEN,1,pin,pin,pin,trusted::get);
        AtomicInteger retained=new AtomicInteger(),removed=new AtomicInteger(),late=new AtomicInteger();
        try(var keep=consent.onRetire(retained::incrementAndGet)){
            var unregister=consent.onRetire(removed::incrementAndGet);
            unregister.close();
            trusted.set(false);
            assertTrue(!consent.current());
            consent.close();
            assertTrue(retained.get()==1&&removed.get()==0);
            try(var ignored=consent.onRetire(late::incrementAndGet)){assertTrue(late.get()==1);}
            consent.close();
            assertTrue(retained.get()==1&&late.get()==1);
        }
    }
    public static void main(String[] args)throws Exception{new PhotoIndexConsentRetirementTest().scopeRetirementNotifiesOnceAndLateSubscribersCannotMissIt();}
}
