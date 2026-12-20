package uk.co.traynor.privategallery.core.photointelligence;
import java.util.List;
public final class PhotoVaultRevisionTest {
    private static int count;
    private static void check(boolean yes){if(!yes)throw new AssertionError("Review revision invariant");count++;}
    private static void refuses(Runnable run){try{run.run();}catch(IllegalArgumentException e){count++;return;}throw new AssertionError("Unsafe review accepted");}
    public static void main(String[] args){
        byte[] digest=new byte[32];
        var rev=PhotoVaultRevision.identity(digest,1024);
        check(rev.equals("0".repeat(64)+":1024"));
        digest[0]=1;check(!rev.equals(PhotoVaultRevision.identity(digest,1024)));
        check(!rev.equals(PhotoVaultRevision.identity(new byte[32],1025)));
        var item=new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.PRIMARY,"a",rev);
        check(PhotoVaultRevision.primaryMove(List.of(item)).get("a").equals(rev));
        refuses(()->PhotoVaultRevision.primaryMove(List.of(item,item)));
        refuses(()->PhotoVaultRevision.primaryMove(List.of(new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.HIDDEN,"a",rev))));
        refuses(()->PhotoVaultRevision.primaryMove(List.of(new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"a",rev))));
        refuses(()->PhotoVaultRevision.primaryMove(List.of(new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.PRIMARY,"a","x"))));
        refuses(()->PhotoVaultRevision.primaryMove(List.of(new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.PRIMARY,"a","0".repeat(64)+":16777217"))));
        refuses(()->PhotoVaultRevision.primaryMove(List.of()));
        refuses(()->PhotoVaultRevision.identity(new byte[31],1024));
        refuses(()->PhotoVaultRevision.identity(new byte[32],0));
        System.out.println(count+" exact vault revision assertions passed");
    }
}
