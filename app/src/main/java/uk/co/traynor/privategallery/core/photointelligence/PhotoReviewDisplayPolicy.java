package uk.co.traynor.privategallery.core.photointelligence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** Model rankings are suggestions only. This display helper never selects
 * items, grants access, mutates a vault or verifies that a move succeeded. */
public final class PhotoReviewDisplayPolicy {
    public enum Category { SENSITIVE, SEMANTIC, ALL }
    public enum SensitiveReviewLevel {
        SUGGESTED(0.65), HIGHER(0.80), HIGHEST(0.90);
        private final double threshold;
        SensitiveReviewLevel(double threshold){this.threshold=threshold;}
        public double threshold(){return threshold;}
    }
    /** Bounded semantic suggestions, never an automatic selection or identity decision. */
    public enum SemanticReviewLimit {
        TOP_25(25), TOP_100(100), ALL(10_000);
        private final int max;
        SemanticReviewLimit(int max){this.max=max;}
        public int max(){return max;}
    }
    public static List<PhotoReviewPolicy.Match> limitSemantic(List<PhotoReviewPolicy.Match> ranked,SemanticReviewLimit limit){
        Objects.requireNonNull(ranked);Objects.requireNonNull(limit);
        return List.copyOf(ranked.subList(0,Math.min(ranked.size(),limit.max())));
    }
    public enum ScanStatus { SCANNING, COMPLETE, PARTIAL }
    private record Key(PhotoReviewPolicy.Source source,String id){}
    private PhotoReviewDisplayPolicy(){}
    // A visual similarity prompt, not a claim about a person or age.
    public static final String PORTRAIT_QUERY="a portrait photograph of an adult woman";
    public static Category initialCategory(String query){
        return Objects.requireNonNull(query).isBlank()?Category.SENSITIVE:Category.SEMANTIC;
    }
    public static List<PhotoReviewPolicy.Match> visible(List<PhotoReviewPolicy.Match> matches,
            Category category,double sensitiveThreshold,double semanticThreshold){
        Objects.requireNonNull(matches);Objects.requireNonNull(category);
        if(matches.size()>10_000 || !Double.isFinite(sensitiveThreshold)||sensitiveThreshold<0||sensitiveThreshold>1 ||
           !Double.isFinite(semanticThreshold)||semanticThreshold< -1||semanticThreshold>1)
            throw new IllegalArgumentException("Invalid review filter");
        List<PhotoReviewPolicy.Match> result=new ArrayList<>();
        var seen=new HashSet<Key>();
        for(var match:matches){
            Objects.requireNonNull(match);Objects.requireNonNull(match.item());
            if(!seen.add(new Key(match.item().source(),match.item().id())) ||
               !Double.isFinite(match.sensitiveScore()) || match.sensitiveScore()<0 || match.sensitiveScore()>1 ||
               !Double.isFinite(match.semanticScore()) || match.semanticScore()< -1 || match.semanticScore()>1)
                throw new IllegalArgumentException("Invalid or duplicate review item");
            if(category==Category.ALL ||
               category==Category.SENSITIVE&&match.sensitiveScore()>=sensitiveThreshold ||
               category==Category.SEMANTIC&&match.semanticScore()>=semanticThreshold)
                result.add(match);
        }
        if(category==Category.SENSITIVE)result.sort(Comparator.comparingDouble(PhotoReviewPolicy.Match::sensitiveScore).reversed());
        if(category==Category.SEMANTIC)result.sort(Comparator.comparingDouble(PhotoReviewPolicy.Match::semanticScore).reversed());
        return List.copyOf(result);
    }
    /** A transfer review must not hide any selected item behind the current filter. */
    public static int selectedOutside(List<PhotoReviewPolicy.Match> visible, java.util.Set<PhotoReviewPolicy.Item> selected){
        var shown=new HashSet<PhotoReviewPolicy.Item>();
        for(var match:visible)shown.add(match.item());
        int outside=0;
        for(var item:selected)if(!shown.contains(item))outside++;
        return outside;
    }
    public static ScanStatus scanStatus(int scanned,int skipped,boolean exhausted,boolean fullPermission,boolean stopped){
        if(scanned<0||skipped<0)throw new IllegalArgumentException("Invalid scan counts");
        if(stopped || exhausted&&(!fullPermission||skipped>0))return ScanStatus.PARTIAL;
        return exhausted?ScanStatus.COMPLETE:ScanStatus.SCANNING;
    }
    public static boolean canReviewTransfer(boolean authorityCurrent,boolean scanStopped,int selected){
        if(selected<0||selected>10_000)throw new IllegalArgumentException("Invalid selection count");
        return authorityCurrent&&scanStopped&&selected>0;
    }
}
