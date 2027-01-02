package uk.co.traynor.privategallery.core.photointelligence;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import uk.co.traynor.privategallery.core.hidden.HiddenRecordStore;

/** Inactive bounded catalogue; only encrypted envelopes are retained.
 * Adapter must supply a captured, opted-in owner authority, never a generic Context. */
final class PhotoIndexStore {
    interface Commit { void run() throws Exception; }
    interface Lease extends AutoCloseable {
        byte[] key(); // borrowed; lease owns/wipes this array
        boolean current();
        void commit(Commit action) throws Exception;
        void close();
    }
    interface Authority {
        boolean current();
        /** Cheap captured policy check: no IO or repository lock, safe in lease commit. */
        boolean bindingCurrent(PhotoIndexRecordCipher.Binding binding);
        boolean revisionCurrent(PhotoIndexRecordCipher.Binding binding);
        /** Exact explicitly authorized owner/generation transition, no IO under commit. */
        boolean maintenanceAllowed(String removeId,long fromGeneration,long toGeneration);
        Lease acquire() throws Exception;
    }

    static final int MAX_ROWS=256;
    private static final int ENVELOPE=1+12+8+512*4+16;
    private static final int FORMAT=0x4e504931,DURABLE_FORMAT=0x4e504932,BINDING_TAG=32;
    private static final class Slot {
        final AtomicReference<Object> epoch=new AtomicReference<>(new Object());
        final AtomicReference<Object> enrollment=new AtomicReference<>();
        // In-process observation only: null = never observed, empty = known absent,
        // 32 bytes = last authenticated catalogue (keyed digest, never row data).
        byte[] witness;
        void retire() { epoch.set(new Object()); }
        void observe(byte[] candidate) {
            if(witness==null) {witness=candidate.clone();return;}
            if(!MessageDigest.isEqual(witness,candidate))
                throw new SecurityException("Index catalogue changed outside authorized commit");
        }
        void promoted(byte[] candidate) {
            wipe(witness);
            witness=candidate; // prepared before the commit gate; caller relinquishes ownership
        }
    }
    private static final ConcurrentHashMap<String,Slot> LOCKS=new ConcurrentHashMap<>();
    private final PhotoIndexRecordCipher.Space space;
    private final Authority authority;
    private final HiddenRecordStore records;
    private final String recordId;
    private final Slot lock;
    private final PhotoIndexDurableWitness durable;

    PhotoIndexStore(File protectedRoot, PhotoIndexRecordCipher.Space space, Authority authority) {
        this(protectedRoot,space,authority,null);
    }

    PhotoIndexStore(File protectedRoot, PhotoIndexRecordCipher.Space space, Authority authority,PhotoIndexDurableWitness durable) {
        this.durable=durable;
        this.space=Objects.requireNonNull(space);
        this.authority=Objects.requireNonNull(authority);
        require(authority.current());
        try {
            File parent=protectedRoot.getCanonicalFile();
            File isolated=new File(parent,(durable==null?"photo-index-v1-":"photo-index-durable-v1-")+space.name().toLowerCase(Locale.ROOT));
            if(!isolated.equals(isolated.getCanonicalFile())) throw new SecurityException("Index path unavailable");
            lock=LOCKS.computeIfAbsent(isolated.getPath(),unused->new Slot());
            records=new HiddenRecordStore(isolated);
        } catch(IOException e) { throw new SecurityException("Index storage unavailable"); }
        recordId=space==PhotoIndexRecordCipher.Space.PRIMARY?
            "00000000-0000-4000-8000-000000107031":"00000000-0000-4000-8000-000000107032";
    }

    /** Exclusive foreground enrollment token. Generation is read only from
     * a witnessed authenticated catalogue or explicit new-empty enrollment.
     * Cheap live check is suitable for the existing lease commit fence. */
    static final class GenerationTicket implements AutoCloseable {
        private final Slot slot;private final Object token;private final long generation;
        private GenerationTicket(Slot slot,Object token,long generation){this.slot=slot;this.token=token;this.generation=generation;}
        long generation(){if(!current())throw new SecurityException("Index enrollment ended");return generation;}
        boolean current(){return slot.enrollment.get()==token;}
        @Override public void close(){slot.enrollment.compareAndSet(token,null);}
    }
    GenerationTicket claimGeneration(boolean createOnly){
        require(durable!=null&&authority.current());
        synchronized(lock){
            require(lock.enrollment.get()==null);
            byte[] catalogueKey=null,wrapped=null,plain=null;
            Map<String,byte[]> rows=null;Object token=null;
            try(Lease lease=authority.acquire()){
                requireLease(lease);
                catalogueKey=derive(lease,"catalogue");
                boolean exists=records.file("metadata",recordId).exists();
                require(createOnly!=exists);
                long generation;
                if(!exists){
                    // Both independent marker and catalogue must be absent.
                    // Caller has explicitly chosen creation, not implicit reuse.
                    durable.observeAbsent();lock.observe(new byte[0]);generation=1;
                }else{
                    wrapped=records.read("metadata",recordId,catalogueKey);plain=durable.open(wrapped);
                    java.nio.ByteBuffer header=java.nio.ByteBuffer.wrap(plain);
                    require(header.remaining()>=16&&header.getInt()==format());
                    generation=header.getLong();require(generation>0);
                    // Full canonical row validation and process witness, not a
                    // generation value from unverified metadata.
                    rows=load(lease,catalogueKey,generation);
                }
                requireLease(lease);
                token=new Object();require(lock.enrollment.compareAndSet(null,token));
                return new GenerationTicket(lock,token,generation);
            }catch(Exception unavailable){
                if(token!=null)lock.enrollment.compareAndSet(token,null);
                throw new SecurityException("Index enrollment unavailable");
            }
            finally{wipeRows(rows);wipe(catalogueKey);wipe(wrapped);wipe(plain);}
        }
    }

    private static void require(boolean value) { if(!value)throw new SecurityException("Index authority or identity ended"); }
    private boolean current(PhotoIndexRecordCipher.Binding b) {
        return b.space()==space && authority.current() && authority.bindingCurrent(b) &&
            authority.revisionCurrent(b) && authority.bindingCurrent(b) && authority.current();
    }
    private static byte[] derive(byte[] key,String label) throws Exception {
        if(key==null||key.length!=32)throw new SecurityException("Invalid index key");
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key,"HmacSHA256"));
        return mac.doFinal(label.getBytes(StandardCharsets.US_ASCII));
    }
    private byte[] derive(Lease lease,String domain)throws Exception {
        return derive(lease.key(),"private-gallery:photo-index:v1:"+space.name()+":"+domain);
    }
    private static void wipe(byte[] a) { if(a!=null)Arrays.fill(a,(byte)0); }
    private void requireLease(Lease lease) { require(lease.current()&&authority.current()); }

    /** Witness authenticates the complete canonical plaintext of a successfully
     * authenticated catalogue, including its inner encrypted record envelopes.
     * Storage/file existence is remembered only in this process, never durable. */
    private static byte[] witness(byte[] catalogueKey,byte[] plaintext)throws Exception {
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(catalogueKey,"HmacSHA256"));
        mac.update("private-gallery:photo-index:process-witness:v1:".getBytes(StandardCharsets.US_ASCII));
        return mac.doFinal(plaintext);
    }

    private int entrySize(){return ENVELOPE+(durable==null?0:BINDING_TAG);}
    private int format(){return durable==null?FORMAT:DURABLE_FORMAT;}
    private Map<String,byte[]> load(Lease lease,byte[] catalogueKey,long generation)throws Exception {
        byte[] plain=null,observed=null,wrapped=null;
        Map<String,byte[]> rows=new TreeMap<>();
        boolean success=false;
        try {
            requireLease(lease);
            if(!records.file("metadata",recordId).exists()) {
                requireLease(lease);if(durable!=null)durable.observeAbsent(); lock.observe(new byte[0]);
                success=true; return rows;
            }
            wrapped=records.read("metadata",recordId,catalogueKey);
            plain=durable==null?wrapped:durable.open(wrapped);
            try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(plain))) {
                if(in.readInt()!=format() || in.readLong()!=generation)throw new SecurityException("Index generation unavailable");
                int count=in.readInt();
                if(count<0||count>MAX_ROWS)throw new SecurityException("Invalid index catalogue");
                for(int i=0;i<count;i++) {
                    String id=in.readUTF();
                    if(!id.matches("[A-Za-z0-9_-]{1,200}")||rows.containsKey(id))throw new SecurityException("Invalid index entry");
                    byte[] envelope=new byte[entrySize()]; rows.put(id,envelope);
                    in.readFully(envelope);
                    if(envelope[durable==null?0:BINDING_TAG]!=1)throw new SecurityException("Invalid index envelope");
                }
                if(in.read()!=-1)throw new SecurityException("Invalid index catalogue");
            }
            observed=witness(catalogueKey,wrapped);
            requireLease(lease);lock.observe(observed);
            success=true;return rows;
        } finally {
            wipe(plain);wipe(observed);wipe(wrapped);
            if(!success) {
                lock.retire();
                wipeRows(rows);
            }
        }
    }
    private static void wipeRows(Map<String,byte[]> rows) { if(rows!=null) {rows.values().forEach(PhotoIndexStore::wipe); rows.clear();} }
    private byte[] encode(Map<String,byte[]> rows,long generation)throws Exception {
        if(rows.size()>MAX_ROWS) throw new SecurityException("Index capacity reached");
        // Fixed maximum, no growing intermediary buffer containing catalogue identities.
        byte[] encoded=new byte[16+rows.entrySet().stream().mapToInt(e->2+e.getKey().length()+entrySize()).sum()];
        java.nio.ByteBuffer out=java.nio.ByteBuffer.wrap(encoded);
        out.putInt(format()).putLong(generation).putInt(rows.size());
        for(var entry:rows.entrySet()) {
            String key=entry.getKey();
            out.putShort((short)key.length());
            for(int i=0;i<key.length();i++) out.put((byte)key.charAt(i));
            out.put(entry.getValue());
        }
        return encoded;
    }
    PhotoIndexRecordCipher.Record lookup(PhotoIndexRecordCipher.Binding b) {
        Objects.requireNonNull(b); require(current(b));
        synchronized(lock) {
            byte[] catalogueKey=null,entryKey=null,inner=null,tag=null,savedTag=null;
            Map<String,byte[]> rows=null;
            PhotoIndexRecordCipher.Record result=null;
            try(Lease lease=authority.acquire()) {
                requireLease(lease); catalogueKey=derive(lease,"catalogue");
                rows=load(lease,catalogueKey,b.generation());
                byte[] entry=rows.get(b.itemId());
                require(current(b)); requireLease(lease);
                if(entry==null)return null;
                entryKey=derive(lease,"entry");
                if(durable!=null){
                    // The complete outer snapshot has already been authenticated
                    // against its independent marker. Only a genuine superseded
                    // binding is a miss; same-binding cipher failures still deny.
                    tag=PhotoIndexRecordCipher.bindingTag(b,entryKey);
                    savedTag=Arrays.copyOf(entry,BINDING_TAG);
                    requireLease(lease);require(current(b));
                    if(!MessageDigest.isEqual(tag,savedTag))return null;
                    inner=Arrays.copyOfRange(entry,BINDING_TAG,entry.length);
                }else inner=entry;
                Object epoch=lock.epoch.get();
                BooleanSupplier live=()->lock.epoch.get()==epoch && current(b) && lock.epoch.get()==epoch;
                result=PhotoIndexRecordCipher.open(b,new SecretKeySpec(entryKey,"AES"),live,inner);
                requireLease(lease); require(current(b));
                var delivery=result;result=null;return delivery;
            } catch(Exception e){throw new SecurityException("Index lookup unavailable");}
            finally {if(result!=null)result.close();wipe(catalogueKey);wipe(entryKey);wipe(inner);wipe(tag);wipe(savedTag);wipeRows(rows);}
        }
    }
    /** Read the independently witnessed durable catalogue, not a persisted
     * scan counter. Only exact, currently authorized snapshot bindings whose
     * inner records authenticate are counted. This does not verify originals,
     * claim scan completion, grant consent, write a cursor, or expose IDs. */
    record Checkpoint(int matchingRows,int eligibleRows,int storedRows) {}
    Checkpoint checkpoint(long generation,List<PhotoIndexRecordCipher.Binding> candidates) {
        require(durable!=null&&authority.current()&&generation>0&&candidates!=null&&
            candidates.size()<=PhotoScanLimits.MAX_ATTEMPTS);
        synchronized(lock) {
            byte[] catalogueKey=null,entryKey=null;
            Map<String,byte[]> rows=null;
            Set<String> seen=new HashSet<>();
            try(Lease lease=authority.acquire()) {
                requireLease(lease);
                // Validate scope and uniqueness even for uncached or empty
                // candidates. A foreign generation must not disclose counts.
                for(var b:candidates) {
                    requireLease(lease);
                    require(b!=null&&b.space()==space&&b.generation()==generation&&
                        authority.bindingCurrent(b)&&seen.add(b.itemId()));
                }
                catalogueKey=derive(lease,"catalogue");entryKey=derive(lease,"entry");
                rows=load(lease,catalogueKey,generation);
                int matching=0;
                for(var b:candidates) {
                    requireLease(lease);require(authority.bindingCurrent(b));
                    byte[] entry=rows.get(b.itemId());
                    if(entry==null)continue;
                    byte[] tag=null,savedTag=null,inner=null;
                    try {
                        tag=PhotoIndexRecordCipher.bindingTag(b,entryKey);
                        savedTag=Arrays.copyOf(entry,BINDING_TAG);
                        if(!MessageDigest.isEqual(tag,savedTag))continue;
                        // Revision may have changed since the source snapshot.
                        // Do not count it unless still current, and never turn
                        // authority loss or an invalid inner cipher into a miss.
                        if(!authority.revisionCurrent(b)){
                            requireLease(lease);require(authority.bindingCurrent(b));continue;
                        }
                        inner=Arrays.copyOfRange(entry,BINDING_TAG,entry.length);
                        try(var authenticated=PhotoIndexRecordCipher.open(b,new SecretKeySpec(entryKey,"AES"),
                                ()->lease.current()&&current(b),inner)){
                            authenticated.sensitiveScore();
                            requireLease(lease);require(current(b));matching++;
                        }
                    } finally {wipe(tag);wipe(savedTag);wipe(inner);}
                }
                requireLease(lease);
                return new Checkpoint(matching,candidates.size(),rows.size());
            } catch(Exception unavailable) {throw new SecurityException("Index checkpoint unavailable");}
            finally {seen.clear();wipeRows(rows);wipe(catalogueKey);wipe(entryKey);}
        }
    }

    void put(PhotoIndexRecordCipher.Binding b,float[] image,double sensitive) {
        if(!tryPut(b,image,sensitive))throw new SecurityException("Index capacity reached");
    }

    /** False means only that the authenticated current catalogue is full and
     * this is a new item. Authorization, revision, corruption and write failures
     * still throw; callers may continue an authorized session-only review. */
    boolean tryPut(PhotoIndexRecordCipher.Binding b,float[] image,double sensitive) {
        Objects.requireNonNull(b);require(current(b));
        synchronized(lock) {
            byte[] catalogueKey=null,entryKey=null,encoded=null;
            Map<String,byte[]> rows=null;File stage=null;byte[] preparedWitness=null;
            PhotoIndexDurableWitness.Prepared durableStage=null;
            try(Lease lease=authority.acquire()) {
                requireLease(lease);catalogueKey=derive(lease,"catalogue");entryKey=derive(lease,"entry");
                records.clearStaging();rows=load(lease,catalogueKey,b.generation());
                if(!rows.containsKey(b.itemId())&&rows.size()==MAX_ROWS){
                    requireLease(lease);require(current(b));requireLease(lease);
                    return false;
                }
                byte[] entry=PhotoIndexRecordCipher.seal(b,new SecretKeySpec(entryKey,"AES"),
                    ()->lease.current()&&current(b),image,sensitive);
                if(durable!=null){
                    byte[] tag=null;
                    try{
                        tag=PhotoIndexRecordCipher.bindingTag(b,entryKey);
                        byte[] bound=new byte[BINDING_TAG+entry.length];
                        System.arraycopy(tag,0,bound,0,BINDING_TAG);
                        System.arraycopy(entry,0,bound,BINDING_TAG,entry.length);
                        wipe(entry);entry=bound;
                    }catch(Exception failure){wipe(entry);throw failure;}finally{wipe(tag);}
                }
                wipe(rows.put(b.itemId(),entry));encoded=encode(rows,b.generation());
                require(current(b));requireLease(lease);
                if(durable!=null){lock.retire();durableStage=durable.prepare(encoded,()->lease.current()&&current(b));}
                byte[] wrapped=durableStage==null?encoded:durableStage.envelope();
                preparedWitness=witness(catalogueKey,wrapped);
                stage=records.stage("metadata",recordId,wrapped,catalogueKey);
                require(current(b)); requireLease(lease);
                File pending=stage;byte[] nextWitness=preparedWitness;
                lease.commit(()->{
                    requireLease(lease);require(authority.bindingCurrent(b));
                    lock.retire();
                    records.promote(pending,"metadata",recordId);
                    lock.promoted(nextWitness);
                });
                records.syncPromotions();
                requireLease(lease);require(current(b));
                if(durableStage!=null) {
                    byte[] readback=records.read("metadata",recordId,catalogueKey);
                    try{durable.finish(durableStage,readback,()->lease.current()&&current(b));}finally{wipe(readback);}
                }
                requireLease(lease);require(current(b));
                return true;
            } catch(Exception e){throw new SecurityException("Index write unavailable; reread before retry");}
            finally {wipeRows(rows);wipe(catalogueKey);wipe(entryKey);wipe(encoded);if(lock.witness!=preparedWitness)wipe(preparedWitness);if(stage!=null)stage.delete();if(durableStage!=null)durableStage.close();}
        }
    }
    /** Explicit removal can clean up a missing/changed original without opening it.
     * No revision or photo content is read; caller requires separate maintenance authority. */
    boolean remove(String itemId,long generation) {
        if(itemId==null||!itemId.matches("[A-Za-z0-9_-]{1,200}")||generation<=0)
            throw new SecurityException("Invalid index maintenance request");
        return maintain(itemId,generation,generation);
    }

    /** Explicit reset writes an authenticated empty catalogue at a strictly greater
     * generation. A trusted external generation anchor is still required. */
    void reset(long fromGeneration,long toGeneration) {
        if(fromGeneration<=0||toGeneration<=fromGeneration)
            throw new SecurityException("Invalid index generation transition");
        maintain(null,fromGeneration,toGeneration);
    }

    private boolean maintenanceCurrent(String removeId,long from,long to) {
        return authority.current()&&authority.maintenanceAllowed(removeId,from,to)&&authority.current();
    }
    private boolean maintain(String removeId,long from,long to) {
        require(maintenanceCurrent(removeId,from,to));
        synchronized(lock) {
            byte[] catalogueKey=null,encoded=null;
            Map<String,byte[]> rows=null;File stage=null;byte[] preparedWitness=null;
            PhotoIndexDurableWitness.Prepared durableStage=null;
            try(Lease lease=authority.acquire()) {
                requireLease(lease);require(maintenanceCurrent(removeId,from,to));
                catalogueKey=derive(lease,"catalogue");
                records.clearStaging();rows=load(lease,catalogueKey,from);
                if(removeId!=null) {
                    byte[] removed=rows.remove(removeId);
                    if(removed==null) {
                        requireLease(lease);require(maintenanceCurrent(removeId,from,to));
                        return false;
                    }
                    wipe(removed);
                } else wipeRows(rows);
                encoded=encode(rows,to);
                require(maintenanceCurrent(removeId,from,to));requireLease(lease);
                if(durable!=null){lock.retire();durableStage=durable.prepare(encoded,()->lease.current()&&maintenanceCurrent(removeId,from,to));}
                byte[] wrapped=durableStage==null?encoded:durableStage.envelope();
                preparedWitness=witness(catalogueKey,wrapped);
                stage=records.stage("metadata",recordId,wrapped,catalogueKey);
                requireLease(lease);require(maintenanceCurrent(removeId,from,to));
                File pending=stage;byte[] nextWitness=preparedWitness;
                lease.commit(()->{
                    requireLease(lease);require(maintenanceCurrent(removeId,from,to));
                    lock.retire();
                    records.promote(pending,"metadata",recordId);
                    lock.promoted(nextWitness);
                });
                records.syncPromotions();
                requireLease(lease);require(maintenanceCurrent(removeId,from,to));
                if(durableStage!=null){
                    byte[] readback=records.read("metadata",recordId,catalogueKey);
                    try{durable.finish(durableStage,readback,()->lease.current()&&maintenanceCurrent(removeId,from,to));}finally{wipe(readback);}
                }
                requireLease(lease);require(maintenanceCurrent(removeId,from,to));
                return true;
            }catch(Exception e){throw new SecurityException("Index maintenance unavailable; reread before retry");}
            finally {wipeRows(rows);wipe(catalogueKey);wipe(encoded);if(lock.witness!=preparedWitness)wipe(preparedWitness);if(stage!=null)stage.delete();if(durableStage!=null)durableStage.close();}
        }
    }
}

