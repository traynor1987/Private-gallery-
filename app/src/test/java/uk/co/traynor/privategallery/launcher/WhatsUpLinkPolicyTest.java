package uk.co.traynor.privategallery.launcher;
import java.net.InetAddress;
import org.junit.Test;
import static org.junit.Assert.*;

public class WhatsUpLinkPolicyTest {
    @Test public void onlyBoundedExplicitHttpsLinks() {
        assertEquals("example.com", WhatsUpLinkPolicy.parse("https://example.com/a").getHost());
        for (String url : new String[] {"http://example.com/a", "https://localhost/a", "https://127.0.0.1/",
             "https://[::1]/", "https://host.local/a", "https://a.com@b.com/", "https://a.com:8443/",
             "intent://example.com", "content://example.com", "javascript:alert(1)", "https://a.com/\u202e"}) {
            assertNull(url, WhatsUpLinkPolicy.parse(url));
        }
        assertEquals(java.util.List.of("https://example.com/a"), WhatsUpLinkPolicy.visibleLinks("Read https://example.com/a."));
        assertTrue(WhatsUpLinkPolicy.visibleLinks("x".repeat(768) + " https://example.com/a").isEmpty());
    }

    @Test public void noChangedOrUnapprovedSource() {
        String body="Read https://example.com/a";
        assertTrue(WhatsUpLinkPolicy.sameAuthorizedSource(body, body, "https://example.com/a"));
        assertFalse(WhatsUpLinkPolicy.sameAuthorizedSource(body, "", "https://example.com/a"));
        assertFalse(WhatsUpLinkPolicy.sameAuthorizedSource(body, body + ".", "https://example.com/a"));
        assertFalse(WhatsUpLinkPolicy.sameAuthorizedSource(body, body, "https://example.com/b"));
        String longBody=body + "x".repeat(1000);
        assertFalse(WhatsUpLinkPolicy.sameAuthorizedSource(longBody, longBody.substring(0, 768), "https://example.com/a"));
    }

    @Test public void dnsMustNotReachPrivateOrSpecialAddresses() throws Exception {
        for (String ip : new String[] {"0.0.0.0","127.0.0.1","10.1.2.3","172.16.0.1","192.168.1.1","169.254.169.254",
             "100.64.0.1","198.18.0.1","192.0.2.1","203.0.113.1","224.0.0.1","::1","fc00::1","fe80::1","2001:db8::1","2002::1"}) {
            assertFalse(ip, WhatsUpLinkPolicy.publicAddress(InetAddress.getByName(ip)));
        }
        assertTrue(WhatsUpLinkPolicy.publicAddress(InetAddress.getByName("93.184.216.34")));
        assertTrue(WhatsUpLinkPolicy.publicAddress(InetAddress.getByName("2606:4700::1")));
    }
}
