package uk.co.traynor.privategallery.core.photointelligence;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * One captured protected-index consent scope. A scope starts only after the
 * foreground owner confirms the exact operation, never from a preference or
 * automatic scan. Closing/retiring it is irreversible; a new confirmation
 * must create a new scope. No persistence, UI, model admission or key access.
 */
public final class PhotoIndexConsent implements AutoCloseable {
    private enum Kind { INDEX, REMOVE, RESET }
    private enum State { READY, CLAIMED, CLOSED }
    private final PhotoIndexRecordCipher.Space owner;
    private final Kind kind;
    private final String semantic, sensitive, tokenizer, item;
    private final long from, to;
    // This must check captured, trusted state without IO or repository locks.
    // It is not itself a trusted generation anchor or an authorization grant.
    private final BooleanSupplier trustedCurrent;
    private final AtomicReference<State> state=new AtomicReference<>(State.READY);
    private final Object commitGate=new Object();
    private final AtomicBoolean attached=new AtomicBoolean();
    private final java.util.concurrent.CopyOnWriteArrayList<Runnable> retirementListeners=new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Notification only: listeners must not acquire authority or perform
     * native cleanup; they may atomically deny and enqueue retirement. */
    AutoCloseable onRetire(Runnable listener){
        Objects.requireNonNull(listener);retirementListeners.add(listener);
        if(state.get()==State.CLOSED)notifyRetired(listener);
        return ()->retirementListeners.remove(listener);
    }
    private void notifyRetired(Runnable listener){
        if(retirementListeners.remove(listener))try{listener.run();}catch(RuntimeException ignored){}
    }
    interface Commit {void run() throws Exception;}

    private PhotoIndexConsent(PhotoIndexRecordCipher.Space owner,Kind kind,
            String semantic,String sensitive,String tokenizer,String item,long from,long to,
            BooleanSupplier trustedCurrent) {
        this.owner=Objects.requireNonNull(owner);
        this.kind=kind;this.semantic=semantic;this.sensitive=sensitive;this.tokenizer=tokenizer;
        this.item=item;this.from=from;this.to=to;
        this.trustedCurrent=Objects.requireNonNull(trustedCurrent);
        if(!current())throw new SecurityException("Photo index consent unavailable");
    }
    private static boolean pin(String value){return value!=null&&value.matches("[0-9a-f]{64}");}
    static PhotoIndexConsent confirmedIndexing(PhotoIndexRecordCipher.Space owner,long generation,
        String semantic,String sensitive,String tokenizer,BooleanSupplier trustedCurrent) {
        if(generation<=0||!pin(semantic)||!pin(sensitive)||!pin(tokenizer))
            throw new IllegalArgumentException("Invalid index consent scope");
        return new PhotoIndexConsent(owner,Kind.INDEX,semantic,sensitive,tokenizer,null,generation,generation,trustedCurrent);
    }
    static PhotoIndexConsent confirmedRemoval(PhotoIndexRecordCipher.Space owner,String item,long generation,
        BooleanSupplier trustedCurrent) {
        if(item==null||!item.matches("[A-Za-z0-9_-]{1,200}")||generation<=0)
            throw new IllegalArgumentException("Invalid removal consent scope");
        return new PhotoIndexConsent(owner,Kind.REMOVE,null,null,null,item,generation,generation,trustedCurrent);
    }
    static PhotoIndexConsent confirmedReset(PhotoIndexRecordCipher.Space owner,long from,long to,
        BooleanSupplier trustedCurrent) {
        if(from<=0||to<=from)throw new IllegalArgumentException("Invalid reset consent scope");
        return new PhotoIndexConsent(owner,Kind.RESET,null,null,null,null,from,to,trustedCurrent);
    }
    PhotoIndexRecordCipher.Space owner(){return owner;}
    /** A scope binds to at most one captured EvidenceAccess bridge. */
    boolean attach(){return current()&&attached.compareAndSet(false,true)&&current();}
    boolean current(){
        if(state.get()==State.CLOSED)return false;
        boolean allowed;
        try{allowed=trustedCurrent.getAsBoolean();}
        catch(RuntimeException denied){allowed=false;}
        if(!allowed){close();return false;}
        return state.get()!=State.CLOSED;
    }
    /** Create only the exact confirmed owner/model/generation binding. The
     * captured original revision must still be revalidated by its authority. */
    PhotoIndexRecordCipher.Binding bindingFor(String itemId,String revision){
        if(kind!=Kind.INDEX||!current())throw new SecurityException("Indexing consent unavailable");
        var binding=new PhotoIndexRecordCipher.Binding(owner,itemId,revision,semantic,sensitive,tokenizer,from);
        if(!bindingAllowed(binding))throw new SecurityException("Indexing consent retired");
        return binding;
    }
    long indexGeneration(){
        if(kind!=Kind.INDEX||!current())throw new SecurityException("Indexing consent unavailable");
        return from;
    }
    boolean bindingAllowed(PhotoIndexRecordCipher.Binding b) {
        return kind==Kind.INDEX&&current()&&b!=null&&b.space()==owner&&b.generation()==from&&
            semantic.equals(b.semanticPin())&&sensitive.equals(b.sensitivePin())&&tokenizer.equals(b.tokenizerPin())&&current();
    }
    private boolean matchesMaintenance(String requestedItem,long requestedFrom,long requestedTo) {
        return kind!=Kind.INDEX&&from==requestedFrom&&to==requestedTo&&Objects.equals(item,requestedItem);
    }
    /** One command may claim this exact grant. A mismatched command never consumes it. */
    boolean claimMaintenance(String requestedItem,long requestedFrom,long requestedTo) {
        return matchesMaintenance(requestedItem,requestedFrom,requestedTo)&&current()&&
            state.compareAndSet(State.READY,State.CLAIMED)&&current();
    }
    boolean maintenanceAllowed(String requestedItem,long requestedFrom,long requestedTo) {
        return matchesMaintenance(requestedItem,requestedFrom,requestedTo)&&
            state.get()==State.CLAIMED&&current()&&state.get()==State.CLAIMED;
    }
    /** Only short lease-gated ciphertext promotion may run in this fence. */
    void commitIfCurrent(Commit action)throws Exception {
        synchronized(commitGate) {
            if(!current())throw new SecurityException("Index consent retired");
            action.run();
            if(!current())throw new SecurityException("Index consent retired");
        }
    }
    @Override public void close(){
        boolean changed;
        synchronized(commitGate){changed=state.getAndSet(State.CLOSED)!=State.CLOSED;}
        if(changed)for(Runnable listener:retirementListeners)notifyRetired(listener);
    }
    @Override public String toString(){return "Photo index consent (redacted)";}
}

