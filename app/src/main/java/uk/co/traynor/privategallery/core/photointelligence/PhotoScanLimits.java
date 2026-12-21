package uk.co.traynor.privategallery.core.photointelligence;

/** Per-foreground scan work limits; never persisted or used to grant access. */
public final class PhotoScanLimits {
    public enum Stop { NONE, OWNER, THERMAL, ATTEMPT_LIMIT, PAUSE_TIMEOUT }
    static final int MAX_ATTEMPTS=10_000;
    static final long MAX_PAUSE_MS=30_000L;
    private int attempted;
    private long pausedAt=-1;
    private Stop terminal=Stop.NONE;

    Stop boundary(boolean stopped,boolean safeThermal,boolean paused,long elapsed) {
        if(terminal!=Stop.NONE)return terminal;
        if(stopped)return terminal=Stop.OWNER;
        if(!safeThermal)return terminal=Stop.THERMAL;
        // A resume observed at or after the deadline cannot erase a terminal timeout
        // just because the worker's next cooperative poll also observes "not paused".
        if(pausedAt>=0&&(elapsed<pausedAt||elapsed-pausedAt>=MAX_PAUSE_MS))
            return terminal=Stop.PAUSE_TIMEOUT;
        if(paused){
            if(pausedAt<0)pausedAt=elapsed;
        }else pausedAt=-1;
        return Stop.NONE;
    }
    boolean beginAttempt(){
        if(terminal!=Stop.NONE)return false;
        if(attempted>=MAX_ATTEMPTS){terminal=Stop.ATTEMPT_LIMIT;return false;}
        attempted++;
        return true;
    }
}
