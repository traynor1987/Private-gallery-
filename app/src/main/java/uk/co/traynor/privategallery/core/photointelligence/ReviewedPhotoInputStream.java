package uk.co.traynor.privategallery.core.photointelligence;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Bounded Device review stream. Per-read authority and exact EOF are mandatory;
 * original source revision is checked before acquiring/after EOF and again at
 * the existing encrypted commit fence. No plaintext temporary file. */
public final class ReviewedPhotoInputStream extends InputStream {
    public static final long MAX_BYTES = 128L * 1024 * 1024;
    private final InputStream input;
    private final BooleanSupplier current;
    private final BooleanSupplier revisionCurrent;
    private long remaining;
    private boolean closed;

    public static boolean validSize(long size) { return size > 0 && size <= MAX_BYTES; }
    public ReviewedPhotoInputStream(InputStream input, long size, BooleanSupplier current, BooleanSupplier revisionCurrent) throws IOException {
        this.input=Objects.requireNonNull(input);
        this.current=Objects.requireNonNull(current);
        this.revisionCurrent=Objects.requireNonNull(revisionCurrent);
        remaining=size;
        try {
            if(!validSize(size))throw new IOException("Reviewed photo size unavailable");
            guard();
            checkRevision();
        } catch(IOException failure) {
            try {input.close();}catch(IOException close){failure.addSuppressed(close);}
            throw failure;
        }
    }
    private void guard() throws IOException {
        try {if(closed || !current.getAsBoolean())throw new IOException("Photo review ended");}
        catch(RuntimeException failure){throw new IOException("Photo review ended",failure);}
    }
    private void checkRevision() throws IOException {
        try {if(!revisionCurrent.getAsBoolean())throw new IOException("Photo revision changed");}
        catch(RuntimeException failure){throw new IOException("Photo revision unavailable",failure);}
        guard();
    }
    private int finish() throws IOException {
        if(input.read()!=-1)throw new IOException("Reviewed photo exceeds exact source size");
        guard();checkRevision();return -1;
    }
    @Override public int read() throws IOException {
        guard();if(remaining==0)return finish();
        int result=input.read();guard();
        if(result<0)throw new IOException("Reviewed photo shorter than source size");
        --remaining;return result;
    }
    @Override public int read(byte[] buffer,int offset,int length) throws IOException {
        Objects.checkFromIndexSize(offset,length,buffer.length);
        guard();if(length==0)return 0;if(remaining==0)return finish();
        int expected=(int)Math.min(length,remaining);
        int count=input.read(buffer,offset,expected);guard();
        if(count<=0||count>expected)throw new IOException("Reviewed photo unavailable or short");
        remaining-=count;return count;
    }
    @Override public long skip(long count) throws IOException {
        guard();if(count<=0)return 0;throw new IOException("Reviewed photo cannot skip bytes");
    }
    @Override public boolean markSupported(){return false;}
    @Override public void close() throws IOException {if(!closed){closed=true;input.close();}}
}
