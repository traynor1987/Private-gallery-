package uk.co.traynor.privategallery.core.photointelligence;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PhotoIndexDurableStoreAndroidTest {
    private static final String PIN="a".repeat(64);
    private static final PhotoIndexRecordCipher.Binding B=new PhotoIndexRecordCipher.Binding(
        PhotoIndexRecordCipher.Space.PRIMARY,"fixture",PIN+":8",PIN,PIN,PIN,1);
    private static final class Authority implements PhotoIndexStore.Authority {
        boolean live=true;
        public boolean current(){return live;}
        public boolean bindingCurrent(PhotoIndexRecordCipher.Binding b){return live&&B.equals(b);}
        public boolean revisionCurrent(PhotoIndexRecordCipher.Binding b){return bindingCurrent(b);}
        public boolean maintenanceAllowed(String id,long from,long to){return false;}
        public PhotoIndexStore.Lease acquire(){
            return new PhotoIndexStore.Lease(){
                final byte[] key=new byte[32];
                public byte[] key(){return key;}
                public boolean current(){return live;}
                public void commit(PhotoIndexStore.Commit action)throws Exception{if(!live)throw new SecurityException();action.run();}
                public void close(){Arrays.fill(key,(byte)0);}
            };
        }
    }
    private static File record(File parent){
        File folder=new File(parent,"photo-index-durable-v1-primary");
        File[] files=folder.listFiles(f->f.isFile()&&!f.getName().startsWith("staged-"));
        assertNotNull(files);assertEquals(1,files.length);
        return files[0];
    }
    private static PhotoIndexStore store(File root,Authority authority,AndroidPhotoIndexDurableKeys keys,boolean enroll){
        return new PhotoIndexStore(root,PhotoIndexRecordCipher.Space.PRIMARY,authority,new PhotoIndexDurableWitness(keys,enroll));
    }
    private static void deny(Runnable attempt){try{attempt.run();fail("Expected protected catalogue refusal");}catch(SecurityException expected){}}
    private static void wipeTree(File root){File[] children=root.listFiles();if(children!=null)for(File child:children)wipeTree(child);root.delete();}
    @Test public void androidKeyStoreRejectsRestoredOrdinaryAppFiles()throws Exception{
        var context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        File scratch=Files.createTempDirectory(context.getCacheDir().toPath(),"f03-synthetic").toFile();
        String scope="diagnostic-"+UUID.randomUUID();
        Authority authority=new Authority();
        var keys=new AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space.PRIMARY,scope,authority::current);
        var hidden=new AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space.HIDDEN,scope,authority::current);
        try{
            File latestRoot=new File(scratch,"latest");assertTrue(latestRoot.mkdir());
            float[] image=new float[512];image[0]=1;
            store(latestRoot,authority,keys,true).put(B,image,0.25);
            byte[] old=Files.readAllBytes(record(latestRoot).toPath());
            store(latestRoot,authority,keys,false).put(B,image,0.75);
            byte[] latest=Files.readAllBytes(record(latestRoot).toPath());
            assertTrue(hidden.markers().isEmpty());
            // Fresh store and disjoint lock path; the in-process observer has no history.
            var fresh=new AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space.PRIMARY,scope,authority::current);
            File replayRoot=new File(scratch,"replay");File replayFolder=new File(replayRoot,"photo-index-durable-v1-primary");assertTrue(replayFolder.mkdirs());
            Files.write(new File(replayFolder,record(latestRoot).getName()).toPath(),old);
            deny(()->store(replayRoot,authority,fresh,false).lookup(B));
            File deletedRoot=new File(scratch,"deleted");assertTrue(deletedRoot.mkdir());
            deny(()->store(deletedRoot,authority,fresh,false).lookup(B));
            File validRoot=new File(scratch,"valid");File validFolder=new File(validRoot,"photo-index-durable-v1-primary");assertTrue(validFolder.mkdirs());
            Files.write(new File(validFolder,record(latestRoot).getName()).toPath(),latest);
            try(var row=store(validRoot,authority,fresh,false).lookup(B)){
                assertNotNull(row);assertEquals(0.75,row.sensitiveScore(),0);
                authority.live=false;deny(row::sensitiveScore);
            }finally{authority.live=true;}
            for(UUID id:fresh.markers())fresh.delete(id);
            deny(()->store(validRoot,authority,fresh,false).lookup(B));
        }finally{
            authority.live=true;for(UUID id:keys.markers())keys.delete(id);
            for(UUID id:hidden.markers())hidden.delete(id);
            wipeTree(scratch);
        }
    }
}
