package uk.co.traynor.privategallery.core.photointelligence;

import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
public final class PhotoVaultReadOnlyPolicyTest {
    static void verify(boolean value){if(!value)throw new AssertionError("Vault read-only policy");}
    static void rejects(Runnable attempt){
        try{attempt.run();throw new AssertionError("Accepted forbidden move");}
        catch(IllegalArgumentException|IllegalStateException expected){}
    }
    public static void main(String[] args){
        var hidden=new AtomicBoolean(true);
        var primary=new AtomicBoolean(false);
        var vault=new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.HIDDEN,"hidden-fixture","rev");
        var device=new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"device-fixture","rev");
        var primaryItem=new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.PRIMARY,"primary-fixture","rev");
        try(var review=new PhotoReviewPolicy(hidden::get,primary::get)){
            verify(review.record(vault,.5,.2));
            verify(review.results().size()==1);
            rejects(()->review.record(primaryItem,.5,.2));
            review.select(vault,true);
            rejects(()->review.consume(PhotoReviewPolicy.Destination.HIDDEN));
            primary.set(true);
            rejects(()->review.consume(PhotoReviewPolicy.Destination.PRIMARY));
            verify(review.record(device,.5,.2));
            review.select(device,true);
            rejects(()->review.consume(PhotoReviewPolicy.Destination.HIDDEN));
            hidden.set(false);
            rejects(review::results);
        }
        hidden.set(true);
        var lifecycle=new PhotoReviewLifecyclePolicy(hidden::get);
        lifecycle.scanEnded();
        verify(!lifecycle.canStage(Set.of(vault),Set.of(vault),PhotoReviewPolicy.Destination.HIDDEN,true));
        verify(!lifecycle.canStage(Set.of(vault,device),Set.of(vault,device),PhotoReviewPolicy.Destination.PRIMARY,true));
        verify(lifecycle.canStage(Set.of(device),Set.of(device),PhotoReviewPolicy.Destination.HIDDEN,false));
        System.out.println("11 vault read-only policy assertions passed");
    }
}
