package uk.co.traynor.privategallery.core.photointelligence;

import java.nio.file.*;
import java.util.*;
import java.io.*;
import static uk.co.traynor.privategallery.core.photointelligence.PhotoIndexRecordCipher.Space.*;

public final class PhotoIndexStoreTest {
    static int tests;
    static class Authority implements PhotoIndexStore.Authority {
        boolean enabled=true,revision=true,optedIn=true,revokeAtCommit=false,optOutAtCommit=false;
        boolean maintenance=false,revokeMaintenanceAtCommit=false;
        String allowedRemoval=null;
        long generation=1, fromExpected=1,toExpected=1;
        public boolean bindingCurrent(PhotoIndexRecordCipher.Binding binding){return enabled&&optedIn&&binding.generation()==generation;}
        public boolean maintenanceAllowed(String removeId,long from,long to){return enabled&&maintenance&&Objects.equals(removeId,allowedRemoval)&&from==fromExpected&&to==toExpected;}
        final byte[] key=new byte[32];
        Authority(int value){Arrays.fill(key,(byte)value);}
        public boolean current(){return enabled;}
        public boolean revisionCurrent(PhotoIndexRecordCipher.Binding binding){return enabled&&revision;}
        public PhotoIndexStore.Lease acquire(){
            byte[] copy=key.clone();
            return new PhotoIndexStore.Lease(){
                boolean open=true;
                public byte[] key(){if(!current())throw new SecurityException();return copy;}
                public boolean current(){return enabled&&open;}
                public void commit(PhotoIndexStore.Commit action)throws Exception{
                    if(revokeAtCommit)enabled=false;
                    if(optOutAtCommit)optedIn=false;
                    if(revokeMaintenanceAtCommit)maintenance=false;
                    if(!current())throw new SecurityException();
                    action.run();
                }
                public void close(){open=false;Arrays.fill(copy,(byte)0);}
            };
        }
    }
    static void check(boolean v){if(!v)throw new AssertionError("test "+tests);tests++;}
    static void denied(Runnable r){boolean d=false;try{r.run();}catch(SecurityException e){d=true;}check(d);}
    static PhotoIndexRecordCipher.Binding bind(PhotoIndexRecordCipher.Space s,String id,String revision,long generation){
        return new PhotoIndexRecordCipher.Binding(s,id,revision.repeat(64)+":100","a".repeat(64),"b".repeat(64),"c".repeat(64),generation);
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("photo-index-test");
        try{
            Authority primary=new Authority(1),hidden=new Authority(2);
            var p=bind(PRIMARY,"synthetic_item","d",1);var h=bind(HIDDEN,"synthetic_item","d",1);
            var store=new PhotoIndexStore(root.toFile(),PRIMARY,primary);
            var other=new PhotoIndexStore(root.toFile(),HIDDEN,hidden);
            float[] vector=new float[512];vector[0]=42;
            check(store.lookup(p)==null);
            store.put(p,vector,0.5);
            check(other.lookup(h)==null);
            denied(()->other.lookup(p));denied(()->store.lookup(h));denied(()->other.put(p,vector,.5));
            var reopened=new PhotoIndexStore(root.toFile(),PRIMARY,primary);
            try(var record=reopened.lookup(p)){check(record!=null);check(record.imageCopy()[0]==42);check(record.sensitiveScore()==.5);}
            other.put(h,vector,.75);
            try(var record=other.lookup(h)){check(record.sensitiveScore()==.75);}
            try(var record=reopened.lookup(p)){check(record.sensitiveScore()==.5);}
            var p2=bind(PRIMARY,"second_synthetic","d",1);
            store.put(p2,vector,.2);
            try(var record=store.lookup(p2)){check(record.sensitiveScore()==.2);}
            denied(()->store.lookup(bind(PRIMARY,"synthetic_item","e",1)));
            denied(()->store.lookup(bind(PRIMARY,"synthetic_item","d",2)));
            denied(()->store.put(bind(PRIMARY,"synthetic_item","d",2),vector,.3));
            primary.generation=2;
            denied(()->store.lookup(bind(PRIMARY,"synthetic_item","d",2)));
            denied(()->store.put(bind(PRIMARY,"synthetic_item","d",2),vector,.3));
            primary.generation=1;
            var wrong= new PhotoIndexStore(root.toFile(),PRIMARY,new Authority(3));
            denied(()->wrong.lookup(p));
            var stale=store.lookup(p);primary.revision=false;
            denied(stale::imageCopy);stale.close();
            denied(()->store.lookup(p));denied(()->store.put(p,vector,.4));
            primary.revision=true;
            primary.revokeAtCommit=true;
            denied(()->store.put(p,vector,.4));
            primary.enabled=true;primary.revokeAtCommit=false;
            try(var record=store.lookup(p)){check(record.sensitiveScore()==.5);}
            primary.enabled=false;denied(()->store.lookup(p));primary.enabled=true;
            Path primaryFile,hiddenFile;
            try(var paths=Files.walk(root)){
                var files=paths.filter(Files::isRegularFile).toList();check(files.size()==2);
                primaryFile=files.stream().filter(x->x.toString().contains("primary")).findFirst().orElseThrow();
                hiddenFile=files.stream().filter(x->x.toString().contains("hidden")).findFirst().orElseThrow();
            }
            // Process witness rejects authenticated old same-generation snapshots.
            byte[] earlier=Files.readAllBytes(primaryFile);
            // Current handles retire on same-space write, but independent Hidden handles remain usable.
            try(var old=store.lookup(p);var hiddenRecord=other.lookup(h)){
                reopened.put(p2,vector,.3);
                denied(old::sensitiveScore);check(hiddenRecord.sensitiveScore()==.75);
            }
            byte[] latest=Files.readAllBytes(primaryFile);
            try(var beforeReplay=store.lookup(p2);var hiddenRecord=other.lookup(h)) {
                Files.write(primaryFile,earlier);
                denied(()->reopened.lookup(p2));
                denied(beforeReplay::sensitiveScore);
                denied(()->store.put(p2,vector,.8));
                check(Arrays.equals(Files.readAllBytes(primaryFile),earlier));
                check(hiddenRecord.sensitiveScore()==.75);
            }
            // Restoring the exact last authorized image permits a new handle, never revives old handles.
            Files.write(primaryFile,latest);
            try(var restored=store.lookup(p2)){check(restored.sensitiveScore()==.3);}
            // Missing file is not silently treated as empty once a catalogue was observed.
            try(var beforeDelete=store.lookup(p2)) {
                Files.delete(primaryFile);
                denied(()->reopened.lookup(p2));
                denied(beforeDelete::imageCopy);
                denied(()->store.put(p2,vector,.8));
                primary.maintenance=true;primary.allowedRemoval=p2.itemId();
                denied(()->store.remove(p2.itemId(),1));
                primary.allowedRemoval=null;primary.toExpected=2;
                denied(()->store.reset(1,2));
                check(!Files.exists(primaryFile));
                primary.maintenance=false;primary.toExpected=1;
            }
            Files.write(primaryFile,latest);
            try(var restored=store.lookup(p2)){check(restored.sensitiveScore()==.3);}
            // A different root first observed absent cannot admit an unexpected valid catalogue.
            Path separate=Files.createDirectory(root.resolve("other-root"));
            var absent=new PhotoIndexStore(separate.toFile(),PRIMARY,primary);
            check(absent.lookup(p2)==null);
            Path unexpected=separate.resolve(primaryFile.getParent().getFileName()).resolve(primaryFile.getFileName());
            Files.createDirectories(unexpected.getParent());
            Files.write(unexpected,latest);
            denied(()->absent.lookup(p2));
            Files.delete(unexpected);
            check(absent.lookup(p2)==null);
            // New independent process lifetime is not simulated or certified here.
            primary.optOutAtCommit=true;
            denied(()->store.put(p,vector,.4));
            denied(()->store.lookup(p));
            primary.optOutAtCommit=false;primary.optedIn=true;
            try(var old=store.lookup(p)){check(old.sensitiveScore()==.5);}
            denied(()->store.remove(p2.itemId(),1));
            primary.maintenance=true;primary.allowedRemoval=p2.itemId();
            denied(()->store.remove(p.itemId(),1));
            denied(()->store.remove(p2.itemId(),2));
            denied(()->store.remove("../malformed",1));
            primary.revokeMaintenanceAtCommit=true;
            denied(()->store.remove(p2.itemId(),1));
            primary.revokeMaintenanceAtCommit=false;primary.maintenance=true;
            try(var old=store.lookup(p2)){check(old.sensitiveScore()==.3);}
            // Explicit maintenance remains available on opted-out or missing originals.
            var old=store.lookup(p2);
            primary.revision=false;primary.optedIn=false;
            check(reopened.remove(p2.itemId(),1));
            check(!reopened.remove(p2.itemId(),1));
            primary.revision=true;primary.optedIn=true;
            denied(old::imageCopy);old.close();check(store.lookup(p2)==null);
            primary.allowedRemoval=null;primary.toExpected=2;
            denied(()->store.reset(1,1));denied(()->store.reset(1,3));
            primary.revokeAtCommit=true;
            denied(()->store.reset(1,2));
            primary.enabled=true;primary.revokeAtCommit=false;
            try(var oldReset=store.lookup(p)){
                reopened.reset(1,2);
                denied(oldReset::sensitiveScore);
            }
            denied(()->store.lookup(p));
            primary.generation=2;
            var pNext=bind(PRIMARY,p.itemId(),"d",2);
            check(store.lookup(pNext)==null);
            reopened.put(pNext,vector,.6);
            try(var fresh=store.lookup(pNext)){check(fresh.sensitiveScore()==.6);}
            try(var unaffected=other.lookup(h)){check(unaffected.sensitiveScore()==.75);}
            byte[] ciphertext=Files.readAllBytes(primaryFile);
            check(!new String(ciphertext,java.nio.charset.StandardCharsets.ISO_8859_1).contains("synthetic_item"));
            Files.copy(hiddenFile,primaryFile,StandardCopyOption.REPLACE_EXISTING);
            denied(()->store.lookup(pNext));
            Files.write(primaryFile,ciphertext);
            ciphertext[ciphertext.length-1]^=1;Files.write(primaryFile,ciphertext);
            denied(()->store.lookup(pNext));
            try(var record=other.lookup(h)){check(record!=null);}
            for(int i=0;i<255;i++) other.put(bind(HIDDEN,"capacity_"+i,"d",1),vector,.1);
            denied(()->other.put(bind(HIDDEN,"overflow","d",1),vector,.1));
            other.put(h,vector,.9);
            try(var record=other.lookup(h)){check(record.sensitiveScore()==.9);}
        } finally {try(var files=Files.walk(root)){for(var path:files.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}}
        System.out.println("PhotoIndexStoreTest: "+tests+" assertions passed");
    }
}
