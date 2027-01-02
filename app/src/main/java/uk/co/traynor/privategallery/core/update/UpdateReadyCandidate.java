package uk.co.traynor.privategallery.core.update;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** A restart hint identifies only a dedicated app-private candidate, not install
 * authority. Every restoration requires a new trusted digest. */
public final class UpdateReadyCandidate {
    private static final long MAX = 256L * 1024 * 1024;
    private static final String NAME = "nova-store-ready-[a-zA-Z0-9-]{1,80}\\.apk";
    private UpdateReadyCandidate() {}

    private static Path root(File directory) throws IOException {
        Path root = directory.toPath();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Update cache unavailable");
        return root;
    }

    public static boolean isCandidateName(String name) {
        return name != null && name.matches(NAME);
    }

    private static Path named(File directory, String name) throws IOException {
        if (!isCandidateName(name)) throw new IOException("Invalid update candidate name");
        return root(directory).resolve(name);
    }

    public static File create(File directory) throws IOException {
        return Files.createTempFile(root(directory), "nova-store-ready-", ".apk").toFile();
    }

    /** A checked basename and no symlink following are required even for deletion. */
    public static void discard(File directory, String name) throws IOException {
        if (!isCandidateName(name)) throw new IOException("Invalid update candidate name");
        if (Files.notExists(directory.toPath(), LinkOption.NOFOLLOW_LINKS)) return;
        Path candidate = named(directory, name);
        if (Files.notExists(candidate, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Invalid update candidate");
        Files.delete(candidate);
    }

    /** Rehash every byte, including a post-read size and identity check. A missing,
     * stale or corrupted hint cannot provide a file for Android's package verifier. */
    public static File rehash(File directory, String name, long expectedSize, String sha256,
                              BooleanSupplier stopped) throws IOException {
        if ((expectedSize != -1 && (expectedSize <= 0 || expectedSize > MAX))
                || sha256 == null || !sha256.matches("[0-9a-f]{64}"))
            throw new IOException("Invalid current update identity");
        Path file = named(directory, name);
        BasicFileAttributes before = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!before.isRegularFile() || before.size() <= 0 || before.size() > MAX
                || (expectedSize > 0 && before.size() != expectedSize))
            throw new IOException("Invalid update candidate size");
        byte[] buffer = new byte[64 * 1024];
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            MessageDigest digest;
            try { digest = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException missing) { throw new IOException("SHA-256 unavailable", missing); }
            long count = 0;
            while (true) {
                if (stopped.getAsBoolean()) throw new InterruptedIOException("Verification interrupted");
                int n = input.read(buffer);
                if (stopped.getAsBoolean()) throw new InterruptedIOException("Verification interrupted");
                if (n < 0) break;
                if (n == 0) continue;
                count += n;
                if (count > before.size() || count > MAX) throw new IOException("Update candidate changed");
                digest.update(buffer, 0, n);
            }
            BasicFileAttributes after = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (count != before.size() || !after.isRegularFile() || count != after.size()
                    || !before.lastModifiedTime().equals(after.lastModifiedTime())
                    || !Objects.equals(before.fileKey(), after.fileKey())
                    || !MessageDigest.isEqual(digest.digest(), HexFormat.of().parseHex(sha256)))
                throw new IOException("Update candidate does not match current release");
            return file.toFile();
        } finally { Arrays.fill(buffer, (byte)0); }
    }
}
