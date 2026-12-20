package uk.co.traynor.privategallery.core.photointelligence;
import java.util.List;
public final class PhotoReviewDisplayPolicyTest {
  static int count;
  static void check(boolean v){if(!v)throw new AssertionError("Review display invariant");count++;}
  static PhotoReviewPolicy.Match row(String id,double sensitive,double semantic){
    return new PhotoReviewPolicy.Match(new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,id,"revision"),sensitive,semantic);
  }
  static void refuses(Runnable r){try{r.run();}catch(IllegalArgumentException e){count++;return;}throw new AssertionError("Invalid review accepted");}
  @org.junit.Test public void quickSearchDefaultsToExplicitRanking(){verifyInitialCategory();}
  static void verifyInitialCategory(){
    check(PhotoReviewDisplayPolicy.initialCategory("")==PhotoReviewDisplayPolicy.Category.SENSITIVE);
    check(PhotoReviewDisplayPolicy.initialCategory("  ")==PhotoReviewDisplayPolicy.Category.SENSITIVE);
    check(PhotoReviewDisplayPolicy.initialCategory("a beach")==PhotoReviewDisplayPolicy.Category.SEMANTIC);
    check(PhotoReviewDisplayPolicy.initialCategory(PhotoReviewDisplayPolicy.PORTRAIT_QUERY)==PhotoReviewDisplayPolicy.Category.SEMANTIC);
  }
  public static void main(String[] args){
    verifyInitialCategory();
    var first=row("one",.8,.1);var second=row("two",.4,.6);var third=row("three",.7,.7);
    var values=List.of(first,second,third);
    check(PhotoReviewDisplayPolicy.visible(values,PhotoReviewDisplayPolicy.Category.SENSITIVE,.65,0).equals(List.of(first,third)));
    check(PhotoReviewDisplayPolicy.visible(values,PhotoReviewDisplayPolicy.Category.SEMANTIC,.65,0).equals(List.of(third,second,first)));
    check(PhotoReviewDisplayPolicy.visible(values,PhotoReviewDisplayPolicy.Category.ALL,.65,0).equals(values));
    check(PhotoReviewDisplayPolicy.visible(values,PhotoReviewDisplayPolicy.Category.SENSITIVE,.9,0).isEmpty());
    check(PhotoReviewDisplayPolicy.SensitiveReviewLevel.SUGGESTED.threshold()==.65);
    check(PhotoReviewDisplayPolicy.SensitiveReviewLevel.HIGHER.threshold()==.8);
    check(PhotoReviewDisplayPolicy.SensitiveReviewLevel.HIGHEST.threshold()==.9);
    var higher=PhotoReviewDisplayPolicy.visible(values,PhotoReviewDisplayPolicy.Category.SENSITIVE,PhotoReviewDisplayPolicy.SensitiveReviewLevel.HIGHER.threshold(),-1);
    check(higher.equals(List.of(first)));
    check(PhotoReviewDisplayPolicy.selectedOutside(higher,java.util.Set.of(first.item(),third.item()))==1);
    check(PhotoReviewDisplayPolicy.selectedOutside(values,java.util.Set.of(first.item(),third.item()))==0);
    check(PhotoReviewDisplayPolicy.visible(values,PhotoReviewDisplayPolicy.Category.SEMANTIC,.65,.65).equals(List.of(third)));
    refuses(()->PhotoReviewDisplayPolicy.visible(values,PhotoReviewDisplayPolicy.Category.ALL,Double.NaN,0));
    refuses(()->PhotoReviewDisplayPolicy.visible(List.of(first,first),PhotoReviewDisplayPolicy.Category.ALL,.65,0));
    check(PhotoReviewDisplayPolicy.scanStatus(10,0,true,true,false)==PhotoReviewDisplayPolicy.ScanStatus.COMPLETE);
    check(PhotoReviewDisplayPolicy.scanStatus(10,2,true,true,false)==PhotoReviewDisplayPolicy.ScanStatus.PARTIAL);
    check(PhotoReviewDisplayPolicy.scanStatus(10,0,true,false,false)==PhotoReviewDisplayPolicy.ScanStatus.PARTIAL);
    check(PhotoReviewDisplayPolicy.scanStatus(10,0,false,true,false)==PhotoReviewDisplayPolicy.ScanStatus.SCANNING);
    check(PhotoReviewDisplayPolicy.scanStatus(10,0,false,true,true)==PhotoReviewDisplayPolicy.ScanStatus.PARTIAL);
    refuses(()->PhotoReviewDisplayPolicy.scanStatus(-1,0,true,true,false));
    check(!PhotoReviewDisplayPolicy.canReviewTransfer(true,false,2));
    check(!PhotoReviewDisplayPolicy.canReviewTransfer(false,true,2));
    check(!PhotoReviewDisplayPolicy.canReviewTransfer(true,true,0));
    check(PhotoReviewDisplayPolicy.canReviewTransfer(true,true,2));
    System.out.println(count+" assertions passed");
  }
}
