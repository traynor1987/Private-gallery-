package uk.co.traynor.privategallery.core.photointelligence;

import java.util.concurrent.atomic.*;

public final class PhotoReviewPermissionScopeChecks {
    enum Grant { FULL, SELECTED_ONLY }
    static int checks;
    static void check(boolean value){if(!value)throw new AssertionError("Check "+checks);checks++;}
    public static void main(String[] args){
        var grant=new AtomicReference<>(Grant.FULL);
        var full=new PhotoReviewPermissionScope<Grant>(grant::get);
        check(full.active());check(full.active());
        var hidden=new AtomicBoolean(true);
        var gate=new PhotoReviewLifecyclePolicy(()->hidden.get()&&full.active());
        var visible=new AtomicBoolean(true);
        gate.scanEnded();check(gate.canSelect());
        check(!gate.retireIfRevoked(()->visible.set(false)));check(visible.get());
        // An earlier full scan must not be exposed under the reduced permission class.
        grant.set(Grant.SELECTED_ONLY);
        check(gate.retireIfRevoked(()->visible.set(false)));check(!visible.get());
        check(!gate.canSelect());
        check(!gate.publish(()->visible.set(true)));
        grant.set(Grant.FULL);check(!full.active());check(!gate.active());check(!visible.get());
        var narrowed=new PhotoReviewPermissionScope<Grant>(grant::get);check(narrowed.active());
        grant.set(null);check(!narrowed.active());grant.set(Grant.FULL);check(!narrowed.active());
        var absent=new AtomicReference<Grant>();var closed=new PhotoReviewPermissionScope<Grant>(absent::get);
        check(!closed.active());absent.set(Grant.FULL);check(!closed.active());
        grant.set(Grant.SELECTED_ONLY);
        var selected=new PhotoReviewPermissionScope<Grant>(grant::get);check(selected.active());
        grant.set(Grant.FULL);check(!selected.active());grant.set(Grant.SELECTED_ONLY);check(!selected.active());
        var broken=new AtomicBoolean(true);
        var failed=new PhotoReviewPermissionScope<Grant>(()->{if(broken.get())throw new SecurityException();return Grant.FULL;});
        check(!failed.active());broken.set(false);check(!failed.active());
        var runtimeFault=new PhotoReviewPermissionScope<Grant>(()->{if(broken.get())throw new IllegalStateException();return Grant.SELECTED_ONLY;});
        check(runtimeFault.active());broken.set(true);check(!runtimeFault.active());broken.set(false);check(!runtimeFault.active());
        var live=new PhotoReviewPermissionScope<Grant>(grant::get);
        var hiddenGate=new PhotoReviewLifecyclePolicy(()->hidden.get()&&live.active());
        check(hiddenGate.active());hidden.set(false);
        check(hiddenGate.retireIfRevoked(()->{}));hidden.set(true);check(!hiddenGate.active());
        System.out.println("PhotoReviewPermissionScopeChecks: "+checks+" assertions passed");
    }
}
