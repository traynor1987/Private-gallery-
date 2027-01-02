package uk.co.traynor.privategallery.core.update;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpdateReadyCandidateTest {
    private static final byte[] GOOD = {1,2,3,4,5};
    private static String digest(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    @Test public void reopenedCandidateRequiresCurrentDigestAndSize() throws Exception {
        File directory = Files.createTempDirectory("ready-hint").toFile();
        try {
            File file = UpdateReadyCandidate.create(directory);
            Files.write(file.toPath(), GOOD);
            assertTrue(UpdateReadyCandidate.isCandidateName(file.getName()));
            assertEquals(file, UpdateReadyCandidate.rehash(directory,file.getName(),5,digest(GOOD),()->false));
            try { UpdateReadyCandidate.rehash(directory,file.getName(),5,"a".repeat(64),()->false); fail("Stale identity accepted"); }
            catch (IOException expected) {}
            try { UpdateReadyCandidate.rehash(directory,file.getName(),4,digest(GOOD),()->false); fail("Wrong size accepted"); }
            catch (IOException expected) {}
            Files.write(file.toPath(), new byte[]{1,2,7,4,5});
            try { UpdateReadyCandidate.rehash(directory,file.getName(),5,digest(GOOD),()->false); fail("Corrupt candidate accepted"); }
            catch (IOException expected) {}
        } finally { delete(directory); }
    }

    @Test public void hintBeforePromotionAndMissingCacheCannotGrantReadiness() throws Exception {
        File directory = Files.createTempDirectory("ready-empty").toFile();
        try {
            File file = UpdateReadyCandidate.create(directory);
            try { UpdateReadyCandidate.rehash(directory,file.getName(),5,digest(GOOD),()->false); fail("Empty promoted candidate accepted"); }
            catch (IOException expected) {}
            Files.delete(file.toPath());
            try { UpdateReadyCandidate.rehash(directory,file.getName(),5,digest(GOOD),()->false); fail("Evicted candidate accepted"); }
            catch (IOException expected) {}
            UpdateReadyCandidate.discard(directory,file.getName());
        } finally { delete(directory); }
    }

    @Test public void pathsAndSymlinksCannotBeUsedForReopeningOrDeletingAnArchive() throws Exception {
        File directory = Files.createTempDirectory("ready-path").toFile();
        File external = Files.createTempFile("ready-unrelated", ".apk").toFile();
        try {
            Files.write(external.toPath(), GOOD);
            String name = "nova-store-ready-link.apk";
            Files.createSymbolicLink(new File(directory,name).toPath(), external.toPath());
            try { UpdateReadyCandidate.rehash(directory,name,5,digest(GOOD),()->false); fail("Symlink accepted"); }
            catch (IOException expected) {}
            try { UpdateReadyCandidate.discard(directory,name); fail("Symlink discarded"); }
            catch (IOException expected) {}
            try { UpdateReadyCandidate.discard(directory,"../"+external.getName()); fail("Traversal accepted"); }
            catch (IOException expected) {}
            assertArrayEquals(GOOD,Files.readAllBytes(external.toPath()));
            File old = new File(directory,"nova-store-existing.apk");
            Files.write(old.toPath(), GOOD);
            try { UpdateReadyCandidate.discard(directory,old.getName()); fail("Older archive discarded"); }
            catch (IOException expected) {}
            assertTrue(old.isFile());
        } finally { delete(directory); external.delete(); }
    }

    @Test public void interruptedRehashAndExplicitCancellationNeverReturnAFile() throws Exception {
        File directory = Files.createTempDirectory("ready-stop").toFile();
        try {
            File file = UpdateReadyCandidate.create(directory);
            Files.write(file.toPath(), GOOD);
            AtomicInteger calls = new AtomicInteger();
            try { UpdateReadyCandidate.rehash(directory,file.getName(),5,digest(GOOD),()->calls.incrementAndGet() >= 2); fail("Stopped verification accepted"); }
            catch (InterruptedIOException expected) {}
            UpdateReadyCandidate.discard(directory,file.getName());
            assertFalse(file.exists());
        } finally { delete(directory); }
    }

    private static void delete(File file) {
        if (Files.isSymbolicLink(file.toPath())) { file.delete(); return; }
        File[] children = file.listFiles();
        if(children != null) for(File child : children) delete(child);
        file.delete();
    }
}
