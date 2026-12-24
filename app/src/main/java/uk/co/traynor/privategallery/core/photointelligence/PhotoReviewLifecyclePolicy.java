package uk.co.traynor.privategallery.core.photointelligence;

import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Small foreground presentation/cancellation gate, not vault or transfer authority.
 * Explicit close serializes with publication; host must also observe/recheck live
 * external authority at render and every real transfer boundary. */
public final class PhotoReviewLifecyclePolicy {
    private final BooleanSupplier authority;
    private boolean closed, stop, ended, transferSealed, pause;
    private boolean fullCoverage=true;
    public PhotoReviewLifecyclePolicy(BooleanSupplier authority){this.authority=Objects.requireNonNull(authority);}
    public synchronized boolean active(){return !closed&&authority.getAsBoolean();}
    public synchronized boolean publish(Runnable action){
        if(!active())return false;
        action.run();
        return active();
    }
    public synchronized boolean observeCoverage(boolean full){
        if(!active())throw new IllegalStateException("Photo review ended");
        fullCoverage=fullCoverage&&full;
        return fullCoverage;
    }
    public synchronized void stopScan(){if(active()&&!ended){stop=true;pause=false;}}
    public synchronized void pauseScan(){if(active()&&!ended&&!stop)pause=true;}
    public synchronized void resumeScan(){if(active()&&!ended&&!stop)pause=false;}
    public synchronized boolean pauseRequested(){return pause&&!stop&&!ended&&!closed;}
    public synchronized boolean stopRequested(){return stop;}
    public synchronized void scanEnded(){
        if(!active())throw new IllegalStateException("Photo review ended");
        ended=true;pause=false;
    }
    public synchronized boolean canSelect(){return ended&&!transferSealed&&active();}
    /** A Device review may dispatch only one staged transfer. Keep its exact
     * source-verification authority alive until completion or revocation, but
     * never accept a second selection or stage in that same review. */
    public synchronized boolean sealTransfer(){
        if(!canSelect())return false;
        transferSealed=true;
        return true;
    }
    public synchronized boolean canStage(Set<PhotoReviewPolicy.Item> expected,
            Set<PhotoReviewPolicy.Item> current,PhotoReviewPolicy.Destination destination,boolean primaryCurrent){
        if(!canSelect()||expected==null||current==null||destination==null||
           expected.isEmpty()||!expected.equals(current)||expected.size()>10_000)return false;
        if(expected.stream().anyMatch(i->i.source()==PhotoReviewPolicy.Source.HIDDEN))return false;
        if(destination==PhotoReviewPolicy.Destination.PRIMARY)
            return primaryCurrent&&expected.stream().noneMatch(i->i.source()==PhotoReviewPolicy.Source.PRIMARY);
        return true;
    }
    /** Idle workers periodically check authority only (no private data access).
     * A revoked session is retired once and never revives with new auth. */
    public synchronized boolean retireIfRevoked(Runnable clear){
        if(closed)return true;
        if(authority.getAsBoolean())return false;
        close(clear);
        return true;
    }
    public synchronized boolean close(Runnable clear){
        boolean first=!closed;closed=true;stop=true;pause=false;clear.run();return first;
    }
}
