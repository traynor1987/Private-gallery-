package uk.co.traynor.privategallery.core.photointelligence;
import java.util.List;
import java.util.Map;
public final class TinyClipAsciiTokenizerTest {
  static int checks;
  static void check(boolean v){if(!v)throw new AssertionError();checks++;}
  static void rejects(Runnable r){try{r.run();}catch(IllegalArgumentException e){checks++;return;}throw new AssertionError("invalid query accepted");}
  public static void main(String[] args){
    var t=new TinyClipAsciiTokenizer(Map.of("<|startoftext|>",49406,"<|endoftext|>",49407,
      "a</w>",1,"b",2,"c</w>",3,"bc</w>",4,"1</w>",5),List.of("b c</w>"));
    var tok=t.encode("  A BC 1 ");
    check(tok.ids()[0]==49406&&tok.ids()[1]==1&&tok.ids()[2]==4&&tok.ids()[3]==5&&tok.ids()[4]==49407);
    check(tok.ids().length==77&&tok.mask().length==77&&tok.mask()[4]==1&&tok.mask()[5]==0&&tok.ids()[76]==49407);
    check(t.encode("a ".repeat(75)).mask()[76]==1);
    rejects(()->t.encode(" "));
    rejects(()->t.encode("a".repeat(513)));
    rejects(()->t.encode("café"));
    rejects(()->t.encode("<|endoftext|>"));
    rejects(()->t.encode("z"));
    System.out.println(checks+" assertions passed");
  }
}
