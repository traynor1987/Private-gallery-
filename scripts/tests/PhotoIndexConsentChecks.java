package uk.co.traynor.privategallery.core.photointelligence;

import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static uk.co.traynor.privategallery.core.photointelligence.PhotoIndexRecordCipher.Space.*;

public final class PhotoIndexConsentChecks {
    static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("Check "+checks);checks++;}
    static void denied(Runnable action){
        boolean denied=false;
        try{action.run();}catch(SecurityException|IllegalArgumentException e){denied=true;}
        check(denied);
    }
    static PhotoIndexRecordCipher.Binding binding(PhotoIndexRecordCipher.Space owner,long generation,
            String model,String sensitive,String tokenizer) {
        return new PhotoIndexRecordCipher.Binding(owner,"item","d".repeat(64)+":10",model.repeat(64),sensitive.repeat(64),tokenizer.repeat(64),generation);
    }
    static PhotoIndexConsent index(AtomicBoolean live) {
        return PhotoIndexConsent.confirmedIndexing(PRIMARY,7,"a".repeat(64),"b".repeat(64),"c".repeat(64),live::get);
    }
    public static void main(String[] args)throws Exception{
        var live=new AtomicBoolean(true);
        var correct=binding(PRIMARY,7,"a","b","c");
        var consent=index(live);
        check(consent.owner()==PRIMARY&&consent.current()&&consent.bindingAllowed(correct));
        check(consent.attach());check(!consent.attach());
        check(!consent.bindingAllowed(binding(HIDDEN,7,"a","b","c")));
        check(!consent.bindingAllowed(binding(PRIMARY,8,"a","b","c")));
        check(!consent.bindingAllowed(binding(PRIMARY,7,"e","b","c")));
        check(!consent.bindingAllowed(binding(PRIMARY,7,"a","e","c")));
        check(!consent.bindingAllowed(binding(PRIMARY,7,"a","b","e")));
        check(!consent.claimMaintenance("item",7,7));
        check(!consent.maintenanceAllowed(null,7,8));
        live.set(false);check(!consent.current());live.set(true);
        check(!consent.current()&&!consent.bindingAllowed(correct)&&!consent.attach());
        denied(()->PhotoIndexConsent.confirmedIndexing(PRIMARY,0,"a".repeat(64),"b".repeat(64),"c".repeat(64),live::get));
        denied(()->PhotoIndexConsent.confirmedIndexing(PRIMARY,7,"x","b".repeat(64),"c".repeat(64),live::get));
        denied(()->PhotoIndexConsent.confirmedIndexing(HIDDEN,7,"a".repeat(64),"b".repeat(64),"c".repeat(64),()->false));
        var newer=index(live);check(newer.bindingAllowed(correct));newer.close();
        check(!newer.bindingAllowed(correct));
        var fail=new AtomicBoolean(false);
        var fault=PhotoIndexConsent.confirmedIndexing(PRIMARY,7,"a".repeat(64),"b".repeat(64),"c".repeat(64),
            ()->{if(fail.get())throw new IllegalStateException();return true;});
        fail.set(true);check(!fault.current());fail.set(false);check(!fault.current());
        var remove=PhotoIndexConsent.confirmedRemoval(HIDDEN,"target",7,live::get);
        check(remove.owner()==HIDDEN&&!remove.bindingAllowed(binding(HIDDEN,7,"a","b","c")));
        check(!remove.maintenanceAllowed("target",7,7));
        check(!remove.claimMaintenance("other",7,7)&&!remove.claimMaintenance("target",7,8));
        check(remove.claimMaintenance("target",7,7));
        check(remove.maintenanceAllowed("target",7,7));
        check(!remove.claimMaintenance("target",7,7)&&!remove.maintenanceAllowed(null,7,7));
        AtomicInteger commits=new AtomicInteger();
        remove.commitIfCurrent(commits::incrementAndGet);check(commits.get()==1);
        remove.close();check(!remove.maintenanceAllowed("target",7,7));
        try{remove.commitIfCurrent(commits::incrementAndGet);throw new AssertionError();}
        catch(SecurityException expected){check(commits.get()==1);}
        denied(()->PhotoIndexConsent.confirmedRemoval(PRIMARY,"../invalid",7,live::get));
        denied(()->PhotoIndexConsent.confirmedReset(HIDDEN,7,7,live::get));
        var reset=PhotoIndexConsent.confirmedReset(HIDDEN,7,8,live::get);
        check(!reset.claimMaintenance("target",7,8)&&!reset.claimMaintenance(null,7,9));
        var executor=Executors.newFixedThreadPool(2);
        try{
            var first=executor.submit(()->reset.claimMaintenance(null,7,8));
            var second=executor.submit(()->reset.claimMaintenance(null,7,8));
            check(first.get()^second.get());
            check(reset.maintenanceAllowed(null,7,8));
            var entered=new CountDownLatch(1);var finish=new CountDownLatch(1);
            var committing=executor.submit(()->{reset.commitIfCurrent(()->{
                entered.countDown();if(!finish.await(3,TimeUnit.SECONDS))throw new AssertionError("Commit timeout");
            });return true;});
            check(entered.await(3,TimeUnit.SECONDS));
            var closing=executor.submit(()->{reset.close();return true;});
            try{closing.get(100,TimeUnit.MILLISECONDS);throw new AssertionError("Close bypassed commit fence");}
            catch(TimeoutException expected){check(true);}
            finally{finish.countDown();}
            check(committing.get(3,TimeUnit.SECONDS)&&closing.get(3,TimeUnit.SECONDS));
            check(!reset.current()&&!reset.maintenanceAllowed(null,7,8));
        } finally{executor.shutdownNow();}
        System.out.println("PhotoIndexConsentChecks: "+checks+" assertions passed");
    }
}
