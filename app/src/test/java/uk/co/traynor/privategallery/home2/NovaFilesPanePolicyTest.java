package uk.co.traynor.privategallery.home2;

import org.junit.Test;
import java.util.List;

public final class NovaFilesPanePolicyTest {
    private static int checks;
    private static void verify(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }
    private record Row(String id, String name, Long bytes, Long modified, int flags) {}

    @Test public void paneRequiresWideBrowseWithoutTransfer() {
        for (float width : new float[]{-1, 0, 375, 679.99f, 680, 820, Float.NaN, Float.POSITIVE_INFINITY}) {
            for (int mask=0; mask<4; mask++) {
                boolean browsing = (mask & 1) != 0, transfer = (mask & 2) != 0;
                verify(NovaFilesPanePolicy.splitPane(width,browsing,transfer) ==
                    (Float.isFinite(width) && width >= 680 && browsing && !transfer), "exact width and mode");
            }
        }
    }

    @Test public void onlyUniqueExactProviderRowMayBeInspected() {
        Row chosen = new Row("id", "example.txt", 45L, 1L, 0);
        Row same = new Row("id", "example.txt", 45L, 1L, 0);
        Row unrelated = new Row("other", "other.txt", null, null, 0);
        verify(NovaFilesPanePolicy.currentSelection(chosen, List.of(unrelated, same), Row::id) == same, "fresh exact current row");
        for (Row different : List.of(
            new Row("id", "changed.txt",45L,1L,0), new Row("id","example.txt",46L,1L,0),
            new Row("id","example.txt",45L,2L,0), new Row("id","example.txt",45L,1L,1),
            new Row("id","example.txt",null,1L,0), new Row("id","example.txt",45L,null,0))) {
            verify(NovaFilesPanePolicy.currentSelection(chosen,List.of(different),Row::id)==null,"changed metadata");
            verify(NovaFilesPanePolicy.currentSelection(chosen,List.of(same,different),Row::id)==null,"duplicate id");
        }
        verify(NovaFilesPanePolicy.currentSelection(chosen,List.of(same,same),Row::id)==null,"duplicate exact rows");
        verify(NovaFilesPanePolicy.currentSelection(chosen,List.of(unrelated),Row::id)==null,"absent row");
        verify(NovaFilesPanePolicy.currentSelection(null,List.of(same),Row::id)==null,"unselected");
        Row empty = new Row("", "", null, null, 0);
        verify(NovaFilesPanePolicy.currentSelection(empty,List.of(empty),Row::id)==null,"invalid id");
        Row unknown = new Row("unknown","unknown",null,null,0);
        verify(NovaFilesPanePolicy.currentSelection(unknown,List.of(unknown),Row::id)==unknown,"unknown metadata is not invented");
    }

    @Test public void breadcrumbOnlyAdmitsVisitedAncestors() {
        for (int depth=-1; depth<=12; depth++)
            for (int position=-1; position<=13; position++)
                verify(NovaFilesPanePolicy.ancestor(position,depth) == (depth>0&&position>=0&&position<depth),"bounded ancestor");
    }

    public static void main(String[] args) {
        NovaFilesPanePolicyTest t = new NovaFilesPanePolicyTest();
        t.paneRequiresWideBrowseWithoutTransfer();
        t.onlyUniqueExactProviderRowMayBeInspected();
        t.breadcrumbOnlyAdmitsVisitedAncestors();
        System.out.println("Nova Files pane policy: " + checks + " assertions passed (3 test methods)");
    }
}
