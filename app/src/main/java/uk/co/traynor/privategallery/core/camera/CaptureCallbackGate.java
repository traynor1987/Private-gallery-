package uk.co.traynor.privategallery.core.camera;

/** One exact capture owns CameraX events until its sole finalization finishes.
 * Revocation is independent: that owner's final callback may still seal bytes,
 * but stale callbacks cannot retire or mutate a later capture. */
public final class CaptureCallbackGate<T> {
    private T owner;
    private boolean finalizing;

    public synchronized boolean begin(T ticket) {
        if(ticket==null||owner!=null)return false;
        owner=ticket;finalizing=false;return true;
    }
    public synchronized boolean eventCurrent(T ticket) {
        return ticket!=null&&ticket==owner&&!finalizing;
    }
    public synchronized boolean claimFinalize(T ticket) {
        if(!eventCurrent(ticket))return false;
        finalizing=true;return true;
    }
    public synchronized boolean finish(T ticket) {
        if(ticket==null||ticket!=owner||!finalizing)return false;
        owner=null;finalizing=false;return true;
    }
}
