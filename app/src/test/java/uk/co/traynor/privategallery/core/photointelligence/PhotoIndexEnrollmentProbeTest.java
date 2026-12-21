package uk.co.traynor.privategallery.core.photointelligence;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;
import static org.junit.Assert.*;

/** Actual durable catalogue and independent synthetic keyring, no owner content. */
public final class PhotoIndexEnrollmentProbeTest {
    @Test public void explicitCreationAndAuthenticatedReuseAreDistinctExclusiveScopes()throws Exception{
        File root=Files.createTempDirectory("f03-enroll").toFile();
        try{
            var authority=new PhotoIndexDurableStoreTest.Authority();
            var keys=new PhotoIndexDurableStoreTest.Keys();
            var creating=PhotoIndexDurableStoreTest.store(root,authority,keys,true);
            PhotoIndexDurableStoreTest.deny(()->PhotoIndexDurableStoreTest.store(root,authority,keys,false).claimGeneration(false));
            var ticket=creating.claimGeneration(true);
            assertTrue(ticket.current());assertTrue(ticket.generation()==1);
            PhotoIndexDurableStoreTest.deny(()->creating.claimGeneration(true));
            ticket.close();assertTrue(!ticket.current());
            String p="a".repeat(64);
            var b=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,"fixture",p+":8",p,p,p,1);
            try(var create=creating.claimGeneration(true)){
                creating.put(b,PhotoIndexDurableStoreTest.image(),0.25);
            }
            PhotoIndexDurableStoreTest.deny(()->creating.claimGeneration(true));
            var reuseStore=PhotoIndexDurableStoreTest.store(root,authority,keys,false);
            try(var reuse=reuseStore.claimGeneration(false)){
                assertTrue(reuse.current()&&reuse.generation()==1);
                PhotoIndexDurableStoreTest.deny(()->reuseStore.claimGeneration(false));
                reuseStore.reset(1,2);
            }
            try(var current=reuseStore.claimGeneration(false)){assertTrue(current.generation()==2);}
            assertTrue(PhotoIndexDurableStoreTest.record(root).delete());
            PhotoIndexDurableStoreTest.deny(()->reuseStore.claimGeneration(false));
            PhotoIndexDurableStoreTest.deny(()->creating.claimGeneration(true));
        }finally{PhotoIndexDurableStoreTest.removeTree(root);}
    }
    public static void main(String[] args)throws Exception{new PhotoIndexEnrollmentProbeTest().explicitCreationAndAuthenticatedReuseAreDistinctExclusiveScopes();}
}
