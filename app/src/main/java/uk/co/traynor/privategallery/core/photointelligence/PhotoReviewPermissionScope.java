package uk.co.traynor.privategallery.core.photointelligence;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** One captured permission class for an explicit foreground review. Any
 * observed denial, grant-class change or permission-query fault retires it;
 * later regrant cannot resurrect old results. Not permission or row authority. */
final class PhotoReviewPermissionScope<T> {
    private final Supplier<T> current;
    private final T captured;
    private final AtomicBoolean retired=new AtomicBoolean(false);
    PhotoReviewPermissionScope(Supplier<T> current) {
        this.current=Objects.requireNonNull(current);
        T initial;
        try{initial=current.get();}catch(RuntimeException unavailable){initial=null;}
        captured=initial;
        if(captured==null)retired.set(true);
    }
    boolean active() {
        if(retired.get())return false;
        try{
            if(!captured.equals(current.get()))retired.set(true);
        }catch(RuntimeException unavailable){retired.set(true);}
        return !retired.get();
    }
}
