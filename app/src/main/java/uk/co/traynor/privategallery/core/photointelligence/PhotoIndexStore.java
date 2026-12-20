package uk.co.traynor.privategallery.core.photointelligence;

import java.io.*;
import java.nio.charset.StandardCharsets;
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

    private static final int MAX_ROWS=256, ENVELOPE=1+12+8+512*4+16;
    private static final int FORMAT=0x4e504931;
    private static final class Slot {
        final AtomicReference<Object> epoch=new AtomicReference<>(new Object());
    }
    private static final ConcurrentHashMap<String,Slot> LOCKS=new ConcurrentHashMap<>();
    private final PhotoIndexRecordCipher.Space space;
    private final Authority authority;
    private final HiddenRecordStore records;
    private final String recordId;
    private final Slot lock;

    PhotoIndexStore(File protectedRoot, PhotoIndexRecordCipher.Space space, Authority authority) {
        this.space=Objects.requireNonNull(space);
        this.authority=Objects.requireNonNull(authority);
        require(authority.current());
        try {
            File parent=protectedRoot.getCanonicalFile();
            File isolated=new File(parent,"photo-index-v1-"+space.name().toLowerCase(Locale.ROOT));
            if(!isolated.equals(isolated.getCanonicalFile())) throw new SecurityException("Index path unavailable");
            lock=LOCKS.computeIfAbsent(isolated.getPath(),unused->new Slot());
            records=new HiddenRecordStore(isolated);
        } catch(IOException e) { throw new SecurityException("Index storage unavailable"); }
        recordId=space==PhotoIndexRecordCipher.Space.PRIMARY?
            "00000000-0000-4000-8000-000000107031":"00000000-0000-4000-8000-000000107032";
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

    private Map<String,byte[]> load(Lease lease,byte[] catalogueKey,long generation)throws Exception {
        requireLease(lease);
        if(!records.file("metadata",recordId).exists()) return new TreeMap<>();
        byte[] plain=records.read("metadata",recordId,catalogueKey);
        Map<String,byte[]> rows=new TreeMap<>();
        boolean success=false;
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(plain))) {
            if(in.readInt()!=FORMAT || in.readLong()!=generation)throw new SecurityException("Index generation unavailable");
            int count=in.readInt();
            if(count<0||count>MAX_ROWS)throw new SecurityException("Invalid index catalogue");
            for(int i=0;i<count;i++) {
                String id=in.readUTF();
                if(!id.matches("[A-Za-z0-9_-]{1,200}")||rows.containsKey(id))throw new SecurityException("Invalid index entry");
                byte[] envelope=new byte[ENVELOPE]; rows.put(id,envelope);
                in.readFully(envelope);
                if(envelope[0]!=1)throw new SecurityException("Invalid index envelope");
            }
            if(in.read()!=-1)throw new SecurityException("Invalid index catalogue");
            requireLease(lease); success=true; return rows;
        } finally {
            wipe(plain); if(!success) wipeRows(rows);
        }
    }
    private static void wipeRows(Map<String,byte[]> rows) { if(rows!=null) {rows.values().forEach(PhotoIndexStore::wipe); rows.clear();} }
    private static byte[] encode(Map<String,byte[]> rows,long generation)throws Exception {
        if(rows.size()>MAX_ROWS) throw new SecurityException("Index capacity reached");
        // Fixed maximum, no growing intermediary buffer containing catalogue identities.
        byte[] encoded=new byte[16+rows.entrySet().stream().mapToInt(e->2+e.getKey().length()+ENVELOPE).sum()];
        java.nio.ByteBuffer out=java.nio.ByteBuffer.wrap(encoded);
        out.putInt(FORMAT).putLong(generation).putInt(rows.size());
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
            byte[] catalogueKey=null,entryKey=null;
            Map<String,byte[]> rows=null;
            PhotoIndexRecordCipher.Record result=null;
            try(Lease lease=authority.acquire()) {
                requireLease(lease); catalogueKey=derive(lease,"catalogue");
                rows=load(lease,catalogueKey,b.generation());
                byte[] entry=rows.get(b.itemId());
                require(current(b)); requireLease(lease);
                if(entry==null)return null;
                entryKey=derive(lease,"entry");
                Object epoch=lock.epoch.get();
                BooleanSupplier live=()->lock.epoch.get()==epoch && current(b) && lock.epoch.get()==epoch;
                result=PhotoIndexRecordCipher.open(b,new SecretKeySpec(entryKey,"AES"),live,entry);
                requireLease(lease); require(current(b));
                var delivery=result;result=null;return delivery;
            } catch(Exception e){throw new SecurityException("Index lookup unavailable");}
            finally {if(result!=null)result.close();wipe(catalogueKey);wipe(entryKey);wipeRows(rows);}
        }
    }
    void put(PhotoIndexRecordCipher.Binding b,float[] image,double sensitive) {
        Objects.requireNonNull(b);require(current(b));
        synchronized(lock) {
            byte[] catalogueKey=null,entryKey=null,encoded=null;
            Map<String,byte[]> rows=null;File stage=null;
            try(Lease lease=authority.acquire()) {
                requireLease(lease);catalogueKey=derive(lease,"catalogue");entryKey=derive(lease,"entry");
                records.clearStaging();rows=load(lease,catalogueKey,b.generation());
                if(!rows.containsKey(b.itemId())&&rows.size()==MAX_ROWS)throw new SecurityException("Index capacity reached");
                byte[] entry=PhotoIndexRecordCipher.seal(b,new SecretKeySpec(entryKey,"AES"),
                    ()->lease.current()&&current(b),image,sensitive);
                wipe(rows.put(b.itemId(),entry));encoded=encode(rows,b.generation());
                stage=records.stage("metadata",recordId,encoded,catalogueKey);
                require(current(b)); requireLease(lease);
                File pending=stage;
                lease.commit(()->{
                    requireLease(lease);require(authority.bindingCurrent(b));
                    lock.epoch.set(new Object());
                    records.promote(pending,"metadata",recordId);
                });
                records.syncPromotions();
                requireLease(lease);require(current(b));
            } catch(Exception e){throw new SecurityException("Index write unavailable; reread before retry");}
            finally {wipeRows(rows);wipe(catalogueKey);wipe(entryKey);wipe(encoded);if(stage!=null)stage.delete();}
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
            Map<String,byte[]> rows=null;File stage=null;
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
                stage=records.stage("metadata",recordId,encoded,catalogueKey);
                requireLease(lease);require(maintenanceCurrent(removeId,from,to));
                File pending=stage;
                lease.commit(()->{
                    requireLease(lease);require(maintenanceCurrent(removeId,from,to));
                    lock.epoch.set(new Object());
                    records.promote(pending,"metadata",recordId);
                });
                records.syncPromotions();
                requireLease(lease);require(maintenanceCurrent(removeId,from,to));
                return true;
            }catch(Exception e){throw new SecurityException("Index maintenance unavailable; reread before retry");}
            finally {wipeRows(rows);wipe(catalogueKey);wipe(encoded);if(stage!=null)stage.delete();}
        }
    }
}
