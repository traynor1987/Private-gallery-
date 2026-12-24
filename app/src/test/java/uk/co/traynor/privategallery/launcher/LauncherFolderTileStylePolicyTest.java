package uk.co.traynor.privategallery.launcher;

import org.junit.Test;

public class LauncherFolderTileStylePolicyTest {
    private static int checks;
    private static void expect(Integer expected, String input) {
        checks++;
        if (!java.util.Objects.equals(expected, LauncherFolderTileStylePolicy.parseRgb(input))) {
            throw new AssertionError("RGB case " + input + " expected " + expected);
        }
    }
    @Test public void strictRgbAcceptsOnlySixAsciiHexDigits() {
        expect(0, "000000"); expect(0xffffff, "#FFFFFF"); expect(0x7044cc, "7044Cc");
        for (String invalid : new String[]{null, "", "#", "123", "12345", "1234567", "##123456",
            "123456 ", " 123456", "+00000", "-00000", "0x1234", "#1234GG", "１２３４５６",
            "12345\n", "12345\u0000", "12345\u200b", "12345_"}) expect(null, invalid);
        for (int i = 0; i <= 0xffffff; i += 65537) {
            expect(i, String.format(java.util.Locale.ROOT, "%06x", i));
            expect(i, String.format(java.util.Locale.ROOT, "#%06X", i));
        }
    }
    public static void main(String[] args) {
        new LauncherFolderTileStylePolicyTest().strictRgbAcceptsOnlySixAsciiHexDigits();
        System.out.println("PASS RGB checks=" + checks);
    }
}
