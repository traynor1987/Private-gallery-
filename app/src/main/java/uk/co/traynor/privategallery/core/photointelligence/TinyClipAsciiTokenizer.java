package uk.co.traynor.privategallery.core.photointelligence;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Bounded ASCII first-pass CLIP byte-pair tokenization. The native host must
 * validate parity against the exact pinned tokenizer.json before enabling it.
 * Reject unsupported text instead of pretending to understand it.
 */
public final class TinyClipAsciiTokenizer {
    private static final int BOS=49406, EOS=49407, LENGTH=77;
    private static final Pattern PIECES=Pattern.compile("'s|'t|'re|'ve|'m|'ll|'d|[a-z]+|[0-9]|[^\\s\\p{L}\\p{N}]+");
    private record Pair(String left,String right){}
    public record Tokens(long[] ids,long[] mask) implements AutoCloseable {
        @Override public void close(){Arrays.fill(ids,0);Arrays.fill(mask,0);}
    }
    private final Map<String,Integer> vocab;
    private final Map<Pair,Integer> ranks;
    public TinyClipAsciiTokenizer(Map<String,Integer> vocab,List<String> merges){
        this.vocab=Map.copyOf(vocab);
        if(!Integer.valueOf(BOS).equals(vocab.get("<|startoftext|>")) ||
           !Integer.valueOf(EOS).equals(vocab.get("<|endoftext|>")) || vocab.size()>49408)
            throw new IllegalArgumentException("Unexpected CLIP vocabulary");
        HashMap<Pair,Integer> r=new HashMap<>();
        for(int i=0;i<merges.size();i++){
            String[] p=merges.get(i).split(" ",-1);
            if(p.length!=2||p[0].isEmpty()||p[1].isEmpty()||r.put(new Pair(p[0],p[1]),i)!=null)
                throw new IllegalArgumentException("Unexpected CLIP merges");
        }
        ranks=Map.copyOf(r);
    }
    public Tokens encode(String query){
        if(query==null||query.isBlank()||query.length()>512||
           !query.matches("[\\x20-\\x7e\\t\\r\\n]+")||
           query.toLowerCase(Locale.ROOT).contains("<|startoftext|>")||
           query.toLowerCase(Locale.ROOT).contains("<|endoftext|>"))
            throw new IllegalArgumentException("Use a brief English search phrase");
        String normalized=query.toLowerCase(Locale.ROOT);
        var matcher=PIECES.matcher(normalized);
        long[] ids=new long[LENGTH],mask=new long[LENGTH];
        Arrays.fill(ids,EOS);ids[0]=BOS;mask[0]=1;
        int index=1;
        while(index<LENGTH-1 && matcher.find()){
            String piece=matcher.group();
            List<String> parts=new ArrayList<>(piece.length());
            for(int i=0;i<piece.length();i++)
                parts.add(piece.substring(i,i+1)+(i==piece.length()-1?"</w>":""));
            // ASCII non-whitespace symbols map to the same visible byte alphabet.
            while(parts.size()>1){
                int best=Integer.MAX_VALUE;Pair pair=null;
                for(int i=0;i<parts.size()-1;i++){
                    Pair p=new Pair(parts.get(i),parts.get(i+1));
                    Integer rank=ranks.get(p);
                    if(rank!=null&&rank<best){best=rank;pair=p;}
                }
                if(pair==null)break;
                List<String> next=new ArrayList<>();
                for(int i=0;i<parts.size();i++){
                    if(i+1<parts.size()&&parts.get(i).equals(pair.left())&&parts.get(i+1).equals(pair.right())){
                        next.add(parts.get(i)+parts.get(++i));
                    }else next.add(parts.get(i));
                }
                parts=next;
            }
            for(String word:parts){
                if(index==LENGTH-1)break;
                Integer id=vocab.get(word);
                if(id==null||id<0||id>=BOS)
                    throw new IllegalArgumentException("Unsupported search token");
                ids[index]=id;mask[index++]=1;
            }
        }
        if(index==1)throw new IllegalArgumentException("No supported search tokens");
        ids[index]=EOS;mask[index]=1;
        return new Tokens(ids,mask);
    }
}
