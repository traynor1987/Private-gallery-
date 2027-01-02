package uk.co.traynor.privategallery.core.update;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.File;
import java.nio.file.Files;

public class UpdatePartialFileTest {
    private static final String A = "a".repeat(64), B = "b".repeat(64);
    private static final String ETAG = "\"fixture-v1\"";

    @Test public void partialSurvivesReopenOnlyForExactIdentityAndStrongValidator() throws Exception {
        File dir = Files.createTempDirectory("nova-resume-test").toFile();
        try {
            try (UpdatePartialFile p = UpdatePartialFile.open(dir, A, 10)) {
                p.beginFull(ETAG);
                Files.write(p.file().toPath(), new byte[]{1,2,3,4});
                assertTrue(p.retainIncomplete());
            }
            try (UpdatePartialFile p = UpdatePartialFile.open(dir, A, 10)) {
                assertEquals(4L, p.offset());
                assertEquals(ETAG, p.validator());
                assertArrayEquals(new byte[]{1,2,3,4}, Files.readAllBytes(p.file().toPath()));
            }
            try (UpdatePartialFile p = UpdatePartialFile.open(dir, B, 10)) {
                assertEquals(0L, p.offset());
                assertFalse(p.file().exists());
            }
        } finally { delete(dir); }
    }

    @Test public void rangeMustBeExactAndValidatorMustMatch() {
        assertTrue(UpdatePartialFile.acceptsRange(4, 10, ETAG, ETAG, "bytes 4-9/10", 6));
        assertFalse(UpdatePartialFile.acceptsRange(4, 10, ETAG, "\"different\"", "bytes 4-9/10", 6));
        for (String range : new String[]{"bytes 0-9/10", "bytes 5-9/10", "bytes 4-8/10", "bytes 4-9/*", "bytes 4-9/11"})
            assertFalse(UpdatePartialFile.acceptsRange(4, 10, ETAG, ETAG, range, 6));
        assertFalse(UpdatePartialFile.acceptsRange(4, 10, ETAG, ETAG, "bytes 4-9/10", -1));
        assertFalse(UpdatePartialFile.strongValidator("W/\"weak\""));
        assertFalse(UpdatePartialFile.strongValidator("\"a\nb\""));
    }

    @Test public void fullResponseAndExplicitDiscardCannotAppendOldBytes() throws Exception {
        File dir = Files.createTempDirectory("nova-resume-reset").toFile();
        try (UpdatePartialFile p = UpdatePartialFile.open(dir, A, 10)) {
            p.beginFull(ETAG);
            Files.write(p.file().toPath(), new byte[]{1,2,3});
            p.beginFull("\"new\"");
            assertEquals(0L, p.offset());
            assertEquals(0L, p.file().length());
            Files.write(p.file().toPath(), new byte[]{4});
            p.discard();
            assertFalse(p.file().exists());
            p.beginFull("W/\"weak\"");
            Files.write(p.file().toPath(), new byte[]{4});
            assertFalse(p.retainIncomplete());
        } finally { delete(dir); }
    }

    @Test public void corruptionAndConcurrentTransferFailClosed() throws Exception {
        File dir = Files.createTempDirectory("nova-resume-corruption").toFile();
        try {
            try (UpdatePartialFile p = UpdatePartialFile.open(dir, A, 10)) {
                p.beginFull(ETAG);
                Files.write(p.file().toPath(), new byte[3]);
                try (UpdatePartialFile other = UpdatePartialFile.open(dir, A, 10)) { fail("second transfer admitted"); }
                catch (java.nio.channels.OverlappingFileLockException | java.io.IOException expected) {}
                assertEquals(3L, p.offset());
            }
            Files.write(new File(dir, "partial.identity").toPath(), new byte[]{-1, -2});
            try (UpdatePartialFile p = UpdatePartialFile.open(dir, A, 10)) {
                assertEquals(0L, p.offset());
                assertFalse(p.file().exists());
            }
        } finally { delete(dir); }
    }

    @Test public void pausedSlotCanBeDiscardedOnlyAfterWriterStops() throws Exception {
        File dir = Files.createTempDirectory("nova-paused-cancel").toFile();
        try {
            try (UpdatePartialFile p = UpdatePartialFile.open(dir, A, 10)) {
                p.beginFull(ETAG);
                Files.write(p.file().toPath(), new byte[]{1,2,3,4});
                try { UpdatePartialFile.discardSlot(dir); fail("Concurrent cancel deleted live bytes"); }
                catch (java.io.IOException expected) {}
                assertEquals(4L, p.offset());
                assertTrue(p.retainIncomplete());
            }
            UpdatePartialFile.discardSlot(dir);
            UpdatePartialFile.discardSlot(dir);
            try (UpdatePartialFile reopened = UpdatePartialFile.open(dir, A, 10)) {
                assertEquals(0L, reopened.offset());
                assertFalse(reopened.file().exists());
            }
        } finally { delete(dir); }
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) delete(child);
        file.delete();
    }
}
