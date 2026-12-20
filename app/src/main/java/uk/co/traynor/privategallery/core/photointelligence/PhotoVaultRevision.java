package uk.co.traynor.privategallery.core.photointelligence;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Exact encrypted-original digest/length identity, not an authentication grant. */
public final class PhotoVaultRevision {
    private PhotoVaultRevision() {}
    public static String identity(byte[] digest, long size) {
        if (digest == null || digest.length != 32 || size < 1 || size > 16L*1024*1024)
            throw new IllegalArgumentException("Unsupported reviewed original");
        StringBuilder out = new StringBuilder(80);
        for (byte b : digest) {
            int n=b&255;
            out.append("0123456789abcdef".charAt(n>>>4)).append("0123456789abcdef".charAt(n&15));
        }
        return out.append(':').append(size).toString();
    }
    public static Map<String,String> primaryMove(List<PhotoReviewPolicy.Item> items) {
        if (items == null || items.isEmpty() || items.size() > 10_000)
            throw new IllegalArgumentException("Invalid reviewed batch");
        Map<String,String> map = new LinkedHashMap<>();
        for (var item : items) {
            if (item.source() != PhotoReviewPolicy.Source.PRIMARY || item.id().length()>200 ||
                    !item.revision().matches("[0-9a-f]{64}:[1-9][0-9]{0,7}") ||
                    Long.parseLong(item.revision().substring(65))>16L*1024*1024 ||
                    map.putIfAbsent(item.id(),item.revision())!=null)
                throw new IllegalArgumentException("Invalid reviewed source");
        }
        return java.util.Collections.unmodifiableMap(map);
    }
}
