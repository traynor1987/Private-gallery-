package uk.co.traynor.privategallery.core.camera;

/** Explicit output JPEG cropping, not a claim about camera sensor resolution or video support. */
public enum PhotoCrop {
    ORIGINAL(0,0),
    SQUARE(1,1),
    STANDARD(4,3),
    WIDE(16,9);

    private final int longSide, shortSide;
    PhotoCrop(int longSide,int shortSide){this.longSide=longSide;this.shortSide=shortSide;}
    public int width(boolean landscape){return landscape ? longSide : shortSide;}
    public int height(boolean landscape){return landscape ? shortSide : longSide;}
    public String label(boolean landscape){
        return this == ORIGINAL ? "Original" : width(landscape)+":"+height(landscape);
    }
    public PhotoCrop next(){return values()[(ordinal()+1)%values().length];}
}
