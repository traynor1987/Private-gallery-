package uk.co.traynor.privategallery.core.photointelligence;

import java.io.File;
import java.nio.file.Files;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoIndexDurableStoreTest {
    private static final String PIN="a".repeat(64);
    private static final PhotoIndexRecordCipher.Binding BINDING=new PhotoIndexRecordCipher.Binding(
        PhotoIndexRecordCipher.Space.PRIMARY,"fixture",PIN+":8", PIN,PIN,PIN,1);
    static final class Authority implements PhotoIndexStore.Authority {
        boolean live=true;
        boolean revision=true;
        public boolean current(){return live;}
        public boolean bindingCurrent(PhotoIndexRecordCipher.Binding b){return live;}
        public boolean revisionCurrent(PhotoIndexRecordCipher.Binding b){return live&&revision;}
        public boolean maintenanceAllowed(String id,long from,long to){return live;}
        public PhotoIndexStore.Lease acquire() {
            return new PhotoIndexStore.Lease() {
                final byte[] key=new byte[32];
                public byte[] key(){return key;}
                public boolean current(){return live;}
                public void commit(PhotoIndexStore.Commit action)throws Exception{if(!live)throw new SecurityException();action.run();}
                public void close(){Arrays.fill(key,(byte)0);}
            };
        }
    }
    static final class Keys implements PhotoIndexDurableWitness.Keys {
        final Map<UUID,byte[]> keys=new HashMap<>();
        boolean denyDeletion;
        public Set<UUID> markers(){return Set.copyOf(keys.keySet());}
        public void create(UUID id){byte[] secret=new byte[32];new java.security.SecureRandom().nextBytes(secret);if(keys.putIfAbsent(id,secret)!=null)throw new SecurityException();}
        public byte[] sign(UUID id,byte[] payload)throws Exception{
            Mac m=Mac.getInstance("HmacSHA256");m.init(new SecretKeySpec(keys.get(id),"HmacSHA256"));return m.doFinal(payload);
        }
        public void delete(UUID id){if(denyDeletion)throw new SecurityException();keys.remove(id);}
    }
    static float[] image(){float[] image=new float[512];image[0]=1f;return image;}
    static PhotoIndexStore store(File root, Authority authority, PhotoIndexDurableWitness.Keys keys, boolean enroll) {
        return new PhotoIndexStore(root,PhotoIndexRecordCipher.Space.PRIMARY,authority,new PhotoIndexDurableWitness(keys,enroll));
    }
    static File record(File root){
        File folder=new File(root,"photo-index-durable-v1-primary");
        File[] files=folder.listFiles(f->f.isFile()&&!f.getName().startsWith("staged-"));
        if(files==null||files.length!=1)throw new AssertionError("Expected exactly one encrypted catalogue");
        return files[0];
    }
    static void deny(Runnable attempt){try{attempt.run();fail("Expected fail-closed catalogue");}catch(SecurityException expected){}}
    static double score(PhotoIndexStore store){try(var row=store.lookup(BINDING)){assertNotNull(row);return row.sensitiveScore();}}
    static void exercise(File root, PhotoIndexDurableWitness.Keys keys)throws Exception{
        Authority a=new Authority();
        assertNull(store(root,a,keys,true).lookup(BINDING));
        store(root,a,keys,true).put(BINDING,image(),0.25);
        byte[] older=Files.readAllBytes(record(root).toPath());
        store(root,a,keys,false).put(BINDING,image(),0.75);
        byte[] latest=Files.readAllBytes(record(root).toPath());
        assertEquals(0.75,score(store(root,a,keys,false)),0);
        // New app-file location mimics a fresh process observation without the static lock's history.
        File cold=Files.createTempDirectory("cold-index").toFile();
        File coldFolder=new File(cold,"photo-index-durable-v1-primary");assertTrue(coldFolder.mkdirs());
        File replica=new File(coldFolder,record(root).getName());Files.write(replica.toPath(),older);
        deny(()->store(cold,a,keys,false).lookup(BINDING));
        // Separate fresh process simulation also rejects deletion and corrupt authenticated file.
        File absent=Files.createTempDirectory("absent-index").toFile();
        deny(()->store(absent,a,keys,false).lookup(BINDING));
        File valid=Files.createTempDirectory("valid-index").toFile();
        File validFolder=new File(valid,"photo-index-durable-v1-primary");assertTrue(validFolder.mkdirs());
        File validReplica=new File(validFolder,record(root).getName());Files.write(validReplica.toPath(),latest);
        assertEquals(0.75,score(store(valid,a,keys,false)),0);
        removeTree(cold);removeTree(absent);removeTree(valid);
    }
    static void removeTree(File root){
        File[] children=root.listFiles();if(children!=null)for(File child:children)removeTree(child);
        root.delete();
    }
    @Test public void authenticReplayAndDeletionRejected()throws Exception{
        File root=Files.createTempDirectory("index-witness").toFile();try{exercise(root,new Keys());}finally{removeTree(root);}
    }
    @Test public void interruptedRetirementQuarantinesBothSnapshots()throws Exception{
        File root=Files.createTempDirectory("index-witness").toFile();try{
            var keys=new Keys();var authority=new Authority();
            store(root,authority,keys,true).put(BINDING,image(),0.25);
            try(var lent=store(root,authority,keys,false).lookup(BINDING)){
                keys.denyDeletion=true;
                deny(()->store(root,authority,keys,false).put(BINDING,image(),0.75));
                deny(lent::sensitiveScore);
            }
            deny(()->store(root,authority,keys,false).lookup(BINDING));
        }finally{removeTree(root);}
    }
    @Test public void missingBothNeverImplicitlyEnrolls()throws Exception{
        File root=Files.createTempDirectory("index-witness").toFile();try{
            deny(()->store(root,new Authority(),new Keys(),false).lookup(BINDING));
        }finally{removeTree(root);}
    }
    @Test public void staleRevisionAndMaintenanceCannotReuseEntry()throws Exception{
        File root=Files.createTempDirectory("index-witness").toFile();try{
            var keys=new Keys();var authority=new Authority();
            var catalogue=store(root,authority,keys,true);
            catalogue.put(BINDING,image(),0.25);
            var stale=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,"fixture",
                "b".repeat(64)+":8",PIN,PIN,PIN,1);
            // Authenticated durable catalogue may report an exact changed
            // binding as a miss; old embeddings must never be delivered.
            assertNull(catalogue.lookup(stale));
            catalogue.put(stale,image(),0.75);
            assertNull(catalogue.lookup(BINDING));
            try(var fresh=catalogue.lookup(stale)){assertNotNull(fresh);assertEquals(0.75,fresh.sensitiveScore(),0);}
            catalogue.put(BINDING,image(),0.25);
            try(var lent=catalogue.lookup(BINDING)){
                assertTrue(catalogue.remove("fixture",1));
                deny(lent::sensitiveScore);
            }
            assertNull(store(root,authority,keys,false).lookup(BINDING));
            catalogue.reset(1,2);
            deny(()->catalogue.lookup(BINDING));
            var next=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,"fixture",
                PIN+":8",PIN,PIN,PIN,2);
            assertNull(catalogue.lookup(next));
        }finally{removeTree(root);}
    }
    @Test public void fullCatalogueAdmitsSessionOnlyWithoutLosingAuthenticatedRows()throws Exception{
        File root=Files.createTempDirectory("index-capacity").toFile();
        try {
            var keys=new Keys();var authority=new Authority();
            var catalogue=store(root,authority,keys,true);
            for(int i=0;i<PhotoIndexStore.MAX_ROWS;i++){
                var binding=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,
                    "fixture"+i,PIN+":8",PIN,PIN,PIN,1);
                assertTrue(catalogue.tryPut(binding,image(),0.25));
            }
            var excess=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,
                "new-photo",PIN+":8",PIN,PIN,PIN,1);
            var first=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,
                "fixture0",PIN+":8",PIN,PIN,PIN,1);
            byte[] before=Files.readAllBytes(record(root).toPath());
            var markerBefore=keys.markers();
            try(var lent=catalogue.lookup(first)){
                assertNotNull(lent);
                assertTrue(!catalogue.tryPut(excess,image(),0.75));
                assertTrue(Arrays.equals(before,Files.readAllBytes(record(root).toPath())));
                assertTrue(markerBefore.equals(keys.markers()));
                assertEquals(0.25,lent.sensitiveScore(),0);
                assertNull(catalogue.lookup(excess));
            }
            // Reopening does not turn an excluded photo into a persisted hit.
            var reopened=store(root,authority,keys,false);
            assertNull(reopened.lookup(excess));
            assertTrue(!reopened.tryPut(excess,image(),0.75));
            // A changed revision of an already cached photo still replaces it.
            var changed=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,
                "fixture0","b".repeat(64)+":8",PIN,PIN,PIN,1);
            assertTrue(reopened.tryPut(changed,image(),0.75));
            assertNull(reopened.lookup(first));
            try(var verified=reopened.lookup(changed)){assertNotNull(verified);assertEquals(0.75,verified.sensitiveScore(),0);}
            // Revocation and corruption must never be downgraded to a benign capacity skip.
            authority.live=false;
            deny(()->reopened.tryPut(excess,image(),0.75));
            authority.live=true;
            byte[] tampered=Files.readAllBytes(record(root).toPath());
            tampered[tampered.length-1]^=1;
            Files.write(record(root).toPath(),tampered);
            deny(()->reopened.tryPut(excess,image(),0.75));
        }finally{removeTree(root);}
    }
    @Test public void checkpointReconstructsOnlyAuthenticatedExactSnapshotBindings()throws Exception {
        File root=Files.createTempDirectory("checkpoint-index").toFile();
        File cold=Files.createTempDirectory("checkpoint-cold").toFile();
        try {
            var keys=new Keys();var authority=new Authority();
            var catalogue=store(root,authority,keys,true);
            var other=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,"other",PIN+":8",PIN,PIN,PIN,1);
            var revised=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,"fixture","b".repeat(64)+":8",PIN,PIN,PIN,1);
            var changedModel=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.PRIMARY,"fixture",PIN+":8","b".repeat(64),PIN,PIN,1);
            var foreign=new PhotoIndexRecordCipher.Binding(PhotoIndexRecordCipher.Space.HIDDEN,"fixture",PIN+":8",PIN,PIN,PIN,1);
            assertTrue(new PhotoIndexStore.Checkpoint(0,2,0).equals(catalogue.checkpoint(1,List.of(BINDING,other))));
            catalogue.put(BINDING,image(),0.25);
            assertTrue(new PhotoIndexStore.Checkpoint(1,2,1).equals(catalogue.checkpoint(1,List.of(BINDING,other))));
            assertTrue(new PhotoIndexStore.Checkpoint(0,2,1).equals(catalogue.checkpoint(1,List.of(revised,other))));
            assertTrue(new PhotoIndexStore.Checkpoint(0,1,1).equals(catalogue.checkpoint(1,List.of(changedModel))));
            assertTrue(new PhotoIndexStore.Checkpoint(0,0,1).equals(catalogue.checkpoint(1,List.of())));
            deny(()->catalogue.checkpoint(1,List.of(BINDING,BINDING)));
            deny(()->catalogue.checkpoint(1,List.of(foreign)));
            deny(()->catalogue.checkpoint(2,List.of()));
            authority.revision=false;
            assertTrue(new PhotoIndexStore.Checkpoint(0,1,1).equals(catalogue.checkpoint(1,List.of(BINDING))));
            authority.revision=true;
            // No in-process observer at this path: all counts are reconstructed
            // from the current ciphertext + independent durable witness.
            byte[] encrypted=Files.readAllBytes(record(root).toPath());
            File folder=new File(cold,"photo-index-durable-v1-primary");
            assertTrue(folder.mkdirs());
            File replica=new File(folder,record(root).getName());Files.write(replica.toPath(),encrypted);
            var reopened=store(cold,authority,keys,false);
            assertTrue(new PhotoIndexStore.Checkpoint(1,2,1).equals(reopened.checkpoint(1,List.of(BINDING,other))));
            assertTrue(Arrays.equals(encrypted,Files.readAllBytes(replica.toPath())));
            authority.live=false;deny(()->reopened.checkpoint(1,List.of(BINDING)));authority.live=true;
            encrypted[encrypted.length-1]^=1;Files.write(replica.toPath(),encrypted);
            deny(()->reopened.checkpoint(1,List.of(BINDING)));
        }finally{removeTree(root);removeTree(cold);}
    }
    public static void main(String[] args)throws Exception{
         PhotoIndexDurableStoreTest t=new PhotoIndexDurableStoreTest();t.authenticReplayAndDeletionRejected();t.interruptedRetirementQuarantinesBothSnapshots();t.missingBothNeverImplicitlyEnrolls();t.staleRevisionAndMaintenanceCannotReuseEntry();t.fullCatalogueAdmitsSessionOnlyWithoutLosingAuthenticatedRows();t.checkpointReconstructsOnlyAuthenticatedExactSnapshotBindings();System.out.println("F03 durable catalogue tests passed");
    }
}

