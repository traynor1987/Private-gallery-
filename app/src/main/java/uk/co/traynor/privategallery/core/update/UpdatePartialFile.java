package uk.co.traynor.privategallery.core.update;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;

/** One private, identity-bound partial APK, never a verified archive. */
public final class UpdatePartialFile implements Closeable {
    private final Path part, metadata;
    private final FileChannel channel;
    private final FileLock lock;
    private final String identity;
    private final long total;
    private String validator;

    public static UpdatePartialFile open(File directory, String identity, long total) throws IOException {
        if (!identity.matches("[0-9a-f]{64}") || total <= 0 || total > 256L * 1024 * 1024)
            throw new IOException("Invalid partial identity or size");
        Path root = directory.toPath();
        Files.createDirectories(root);
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Invalid partial directory");
        FileChannel channel = FileChannel.open(root.resolve("transfer.lock"), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        FileLock lock = null;
        try {
            lock = channel.tryLock();
            if (lock == null) throw new IOException("Another update transfer is active");
            return new UpdatePartialFile(root, identity, total, channel, lock);
        } catch (IOException | RuntimeException failure) {
            if (lock != null) lock.release();
            channel.close();
            throw failure;
        }
    }

    /** Explicit cancellation also retires an already paused prefix. The same
     * transfer lock prevents deletion while a writer still owns the slot. */
    public static void discardSlot(File directory) throws IOException {
        Path root = directory.toPath();
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Invalid partial directory");
        try (FileChannel channel = FileChannel.open(root.resolve("transfer.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
            try (FileLock lock = channel.tryLock()) {
                if (lock == null) throw new IOException("Another update transfer is active");
                Files.deleteIfExists(root.resolve("partial.identity"));
                Files.deleteIfExists(root.resolve("partial.apk"));
            }
        } catch (java.nio.channels.OverlappingFileLockException active) {
            throw new IOException("Another update transfer is active", active);
        }
    }

    private UpdatePartialFile(Path root, String identity, long total, FileChannel channel, FileLock lock)
            throws IOException {
        this.part = root.resolve("partial.apk");
        this.metadata = root.resolve("partial.identity");
        this.identity = identity;
        this.total = total;
        this.channel = channel;
        this.lock = lock;
        if (Files.isRegularFile(part, LinkOption.NOFOLLOW_LINKS) &&
                Files.isRegularFile(metadata, LinkOption.NOFOLLOW_LINKS) && Files.size(metadata) <= 1024) {
            List<String> lines;
            try { lines = Files.readAllLines(metadata, StandardCharsets.US_ASCII); }
            catch (IOException corrupt) { lines = List.of(); }
            long length = Files.size(part);
            if (lines.size() == 2 && identity.equals(lines.get(0)) && strongValidator(lines.get(1))
                    && length > 0 && length < total) {
                validator = lines.get(1);
                return;
            }
        }
        discard();
    }

    public static boolean strongValidator(String value) {
        return value != null && value.length() >= 2 && value.length() <= 240 &&
                value.matches("\"[!#-~]*\"");
    }

    public static boolean acceptsRange(long offset, long total, String requestedValidator,
                                       String actualValidator, String contentRange, long contentLength) {
        return offset > 0 && offset < total && strongValidator(requestedValidator) &&
                requestedValidator.equals(actualValidator) &&
                ("bytes " + offset + "-" + (total - 1) + "/" + total).equals(contentRange) &&
                contentLength == total - offset;
    }

    public File file() { return part.toFile(); }
    public String validator() { return validator; }
    public long offset() throws IOException {
        return validator != null && Files.isRegularFile(part, LinkOption.NOFOLLOW_LINKS)
                ? Files.size(part) : 0;
    }

    /** HTTP 200 always starts at zero; never append to old data. */
    public void beginFull(String etag) throws IOException {
        discard();
        Files.createFile(part);
        if (!strongValidator(etag)) return;
        Path tmp = Files.createTempFile(metadata.getParent(), "identity-", ".tmp");
        try {
            Files.writeString(tmp, identity + "\n" + etag + "\n", StandardCharsets.US_ASCII,
                    StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            try (FileChannel data = FileChannel.open(tmp, StandardOpenOption.WRITE)) { data.force(true); }
            Files.move(tmp, metadata, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            validator = etag;
        } finally { Files.deleteIfExists(tmp); }
    }

    public boolean retainIncomplete() throws IOException {
        long length = offset();
        if (length > 0 && length < total) return true;
        discard();
        return false;
    }

    public void discard() throws IOException {
        validator = null;
        Files.deleteIfExists(metadata);
        Files.deleteIfExists(part);
    }

    @Override public void close() throws IOException {
        try { lock.release(); } finally { channel.close(); }
    }
}
