package uk.co.traynor.privategallery.core.gallery;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;

public class DeviceThumbnailEpochTest {
    @Test public void oldDecodeCannotRepopulateRetiredCache() throws Exception {
        DeviceThumbnailEpoch epoch = new DeviceThumbnailEpoch();
        Map<String,String> cache = new HashMap<>();
        long old = epoch.snapshot();
        cache.put("before","synthetic");
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        AtomicReference<Boolean> admitted = new AtomicReference<>();
        AtomicBoolean completed = new AtomicBoolean();
        Thread worker = new Thread(() -> {
            started.countDown();
            try {
                if (!resume.await(5, TimeUnit.SECONDS)) throw new AssertionError("Worker timeout");
                admitted.set(epoch.ifCurrent(old, () -> {cache.put("stale","synthetic"); return true;}));
                completed.set(true);
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        worker.start();
        try {
            assertTrue(started.await(5,TimeUnit.SECONDS));
            epoch.retire(cache::clear);
        } finally {
            resume.countDown();
            worker.join(5000);
        }
        assertFalse(worker.isAlive());
        assertTrue(completed.get());
        assertEquals(null, admitted.get());
        assertTrue(cache.isEmpty());
        assertFalse(epoch.current(old));
        long fresh = epoch.snapshot();
        assertEquals(Boolean.TRUE, epoch.ifCurrent(fresh, () -> {cache.put("fresh","synthetic");return true;}));
        assertEquals("synthetic", epoch.ifCurrent(fresh, () -> cache.get("fresh")));
    }
    @Test public void retirementAlsoInvalidatesOutstandingCacheHits() {
        DeviceThumbnailEpoch epoch = new DeviceThumbnailEpoch();
        long first = epoch.snapshot();
        assertEquals("first", epoch.ifCurrent(first, () -> "first"));
        epoch.retire(() -> {});
        assertFalse(epoch.current(first));
        assertEquals(null, epoch.ifCurrent(first, () -> {throw new AssertionError("Retired action ran");}));
        long second = epoch.snapshot();
        assertTrue(epoch.current(second));
        epoch.retire(() -> {});
        assertFalse(epoch.current(second));
        assertTrue(epoch.current(epoch.snapshot()));
    }
}
