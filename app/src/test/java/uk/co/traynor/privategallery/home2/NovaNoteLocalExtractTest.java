package uk.co.traynor.privategallery.home2;

import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class NovaNoteLocalExtractTest {
    @Test public void excerptsAreVerbatimAndNoMoreThanThree() {
        String body = "  First task-like sentence. Second passage!\nThird exact line\nNever invent this";
        List<String> excerpts = NovaNoteLocalExtract.passages(body);
        assertEquals(Arrays.asList("First task-like sentence.", "Second passage!", "Third exact line"), excerpts);
        for (String excerpt : excerpts) assertTrue(body.contains(excerpt));
        assertThrows(UnsupportedOperationException.class, () -> excerpts.add("generated"));
    }

    @Test public void boundsPreserveUnicodeAndRejectOversizedBodies() {
        String longPassage = "a".repeat(159) + "😀" + "tail";
        assertEquals("a".repeat(159), NovaNoteLocalExtract.passages(longPassage).get(0));
        assertEquals(160, NovaNoteLocalExtract.passages("a".repeat(32000)).get(0).length());
        assertThrows(IllegalArgumentException.class,
            () -> NovaNoteLocalExtract.passages("a".repeat(32001)));
    }

    @Test public void whitespaceAndEmptyNoteDoNotCreateContent() {
        assertTrue(NovaNoteLocalExtract.passages(" \t\n\u00a0 ").isEmpty());
        assertTrue(NovaNoteLocalExtract.passages("").isEmpty());
        assertEquals(Arrays.asList("Exact text"), NovaNoteLocalExtract.passages("\nExact text\r\n"));
    }
}
