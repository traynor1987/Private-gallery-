package uk.co.traynor.privategallery.core.photointelligence;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
public final class PhotoReviewLifecyclePolicyTest {
  static int passed;
  static void check(boolean b){if(!b)throw new AssertionError("Review lifecycle");passed++;}
  public static void main(String[] args) throws Exception{
    AtomicBoolean auth=new AtomicBoolean(true);
    AtomicInteger published=new AtomicInteger();
    var p=new PhotoReviewLifecyclePolicy(auth::get);
    check(p.publish(()->published.set(1))&&published.get()==1);
    check(!p.canSelect());
    check(p.observeCoverage(true));
    check(!p.observeCoverage(false));
    check(!p.observeCoverage(true));
    p.stopScan();check(p.stopRequested());check(!p.canSelect());
    p.scanEnded();check(p.canSelect());
    var item=new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"photo","v");
    var different=new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"photo","changed");
    check(p.canStage(Set.of(item),Set.of(item),PhotoReviewPolicy.Destination.HIDDEN,false));
    check(!p.canStage(Set.of(item),Set.of(different),PhotoReviewPolicy.Destination.HIDDEN,false));
    check(!p.canStage(Set.of(),Set.of(),PhotoReviewPolicy.Destination.HIDDEN,false));
    check(!p.canStage(Set.of(item),Set.of(item),PhotoReviewPolicy.Destination.PRIMARY,false));
    check(p.canStage(Set.of(item),Set.of(item),PhotoReviewPolicy.Destination.PRIMARY,true));
    var primaryItem=new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.PRIMARY,"photo","v");
    check(!p.canStage(Set.of(primaryItem),Set.of(primaryItem),PhotoReviewPolicy.Destination.PRIMARY,true));
    auth.set(false);
    check(!p.publish(()->published.set(2))&&published.get()==1);
    check(!p.canSelect());
    p.close(()->published.set(3));
    auth.set(true);
    check(!p.publish(()->published.set(4))&&published.get()==3);
    check(!p.canStage(Set.of(item),Set.of(item),PhotoReviewPolicy.Destination.HIDDEN,true));
    var inFlight=new PhotoReviewLifecyclePolicy(()->true);
    AtomicInteger visible=new AtomicInteger();
    var entered=new CountDownLatch(1);var proceed=new CountDownLatch(1);
    Thread worker=new Thread(()->inFlight.publish(()->{
      entered.countDown();
      try{if(!proceed.await(3,TimeUnit.SECONDS))throw new AssertionError("Fixture timeout");}
      catch(InterruptedException ex){throw new AssertionError(ex);}
      visible.set(1);
    }));
    worker.start();
    check(entered.await(3,TimeUnit.SECONDS));
    Thread closer=new Thread(()->inFlight.close(()->visible.set(0)));
    closer.start();proceed.countDown();worker.join(3000);closer.join(3000);
    check(!worker.isAlive()&&!closer.isAlive()&&visible.get()==0);
    check(!inFlight.publish(()->visible.set(2))&&visible.get()==0);
    AtomicBoolean idleAuth=new AtomicBoolean(true);
    AtomicInteger idleClear=new AtomicInteger();
    var idle=new PhotoReviewLifecyclePolicy(idleAuth::get);
    idle.scanEnded();
    check(!idle.retireIfRevoked(idleClear::incrementAndGet)&&idleClear.get()==0);
    check(idle.active()&&idle.canSelect());
    idleAuth.set(false);
    check(idle.retireIfRevoked(idleClear::incrementAndGet)&&idleClear.get()==1);
    check(!idle.active()&&!idle.canSelect());
    idleAuth.set(true);
    check(idle.retireIfRevoked(idleClear::incrementAndGet)&&idleClear.get()==1);
    check(!idle.publish(()->idleClear.set(9))&&idleClear.get()==1);
    // One exact staged Device attempt only. Copy/revision checks can continue
    // while live, but a second selection or stage is refused before dispatch.
    AtomicBoolean transferAuth=new AtomicBoolean(true);
    AtomicInteger terminalClear=new AtomicInteger();
    var transfer=new PhotoReviewLifecyclePolicy(transferAuth::get);
    check(!transfer.sealTransfer());
    transfer.scanEnded();
    check(transfer.canStage(Set.of(item),Set.of(item),PhotoReviewPolicy.Destination.HIDDEN,false));
    check(transfer.sealTransfer()&&transfer.active());
    check(!transfer.canSelect()&&!transfer.sealTransfer());
    check(!transfer.canStage(Set.of(item),Set.of(item),PhotoReviewPolicy.Destination.HIDDEN,false));
    check(transfer.publish(()->terminalClear.set(1))&&terminalClear.get()==1);
    transferAuth.set(false);
    check(transfer.retireIfRevoked(()->terminalClear.set(0))&&terminalClear.get()==0);
    transferAuth.set(true);
    check(!transfer.active()&&!transfer.canSelect()&&!transfer.sealTransfer());
    check(!transfer.publish(()->terminalClear.set(2))&&terminalClear.get()==0);
    System.out.println(passed+" assertions passed");
  }
}
