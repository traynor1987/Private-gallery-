package uk.co.traynor.privategallery.launcher;

import java.net.InetAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Allows explicit, bounded HTTPS text-page retrieval; never invokes Android deep-link handlers. */
public final class WhatsUpLinkPolicy {
    private WhatsUpLinkPolicy() {}
    private static final Pattern LINK = Pattern.compile("(?i)\\bhttps://[^\\s<>\\\"']+");
    private static final Pattern HOST = Pattern.compile("(?i)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}");
    public static final int MAX_BODY_CHARS = 768;
    public static final int MAX_URL_CHARS = 2048;

    public static URI parse(String raw) {
        if (raw == null || raw.length() > MAX_URL_CHARS ||
            raw.chars().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)) return null;
        try {
            URI uri = new URI(raw);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null ||
                    !HOST.matcher(host).matches() || uri.getRawUserInfo() != null ||
                    (uri.getPort() != -1 && uri.getPort() != 443)) return null;
            String lower = host.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".local") || lower.endsWith(".localhost") ||
                lower.endsWith(".internal") || lower.endsWith(".onion") ||
                lower.endsWith(".invalid") || lower.endsWith(".test")) return null;
            return uri;
        } catch (Exception ignored) { return null; }
    }

    public static List<String> visibleLinks(String body) {
        List<String> result = new ArrayList<>();
        if (body == null) return result;
        var m = LINK.matcher(body);
        while (m.find() && result.size() < 4) {
            // Only links wholly covered by the existing fresh-source recheck can be opened.
            if (m.end() >= MAX_BODY_CHARS) break;
            String value = m.group();
            while (!value.isEmpty() && ".,;!?)]}".indexOf(value.charAt(value.length()-1)) >= 0)
                value = value.substring(0, value.length()-1);
            if (parse(value) != null && !result.contains(value)) result.add(value);
        }
        return result;
    }

    public static boolean sameAuthorizedSource(String displayedBody, String recheckedBody, String url) {
        if (displayedBody == null || recheckedBody == null || parse(url) == null) return false;
        String expected = displayedBody.substring(0, Math.min(displayedBody.length(), MAX_BODY_CHARS));
        if (!expected.isEmpty() && Character.isHighSurrogate(expected.charAt(expected.length()-1)))
            expected = expected.substring(0, expected.length()-1);
        return expected.equals(recheckedBody) && visibleLinks(expected).contains(url);
    }

    /** Explicit DNS admission; fail closed for loopback, private, multicast and special-use ranges. */
    public static boolean publicAddress(InetAddress address) {
        if (address == null || address.isAnyLocalAddress() || address.isLoopbackAddress() ||
            address.isLinkLocalAddress() || address.isSiteLocalAddress() || address.isMulticastAddress()) return false;
        byte[] b = address.getAddress();
        int a = b[0] & 255, second = b[1] & 255, third = b[2] & 255;
        if (b.length == 4) {
            return a != 0 && a != 10 && a != 127 && a < 224 &&
                    !(a == 100 && second >= 64 && second <= 127) &&
                    !(a == 169 && second == 254) && !(a == 172 && second >= 16 && second <= 31) &&
                    !(a == 192 && (second == 168 || second == 0)) &&
                    !(a == 198 && (second == 18 || second == 19 || (second == 51 && third == 100))) &&
                    !(a == 203 && second == 0 && third == 113);
        }
        // Only global-unicast IPv6. Reject documentation prefix and transition mechanisms.
        return b.length == 16 && (a & 0xe0) == 0x20 &&
                !(a == 0x20 && second == 0x01 && (third == 0 || third == 0x0d)) &&
                !(a == 0x20 && second == 0x02);
    }
}
