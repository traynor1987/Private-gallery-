package uk.co.traynor.privategallery.core.photointelligence;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ReviewedPhotoInputStreamTest {
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError("review stream assertion "+(checks+1));checks++;}
    private interface Attempt {void run()throws IOException;}
    private static void refuses(Attempt attempt)throws IOException {try{attempt.run();}catch(IOException expected){checks++;return;}throw new AssertionError("Unsafe reviewed stream accepted");}
    @org.junit.Test public void exactLengthAndLiveRevision()throws IOException{verify();}
    static void verify()throws IOException {
        var current=new AtomicBoolean(true);var revision=new AtomicBoolean(true);var bytes=new byte[]{1,2,3};
        try(var stream=new ReviewedPhotoInputStream(new ByteArrayInputStream(bytes),3,current::get,revision::get)){
            check(stream.read()==1);var read=new byte[8];check(stream.read(read,1,7)==2);check(read[1]==2&&read[2]==3);check(stream.read()==-1);
            check(!stream.markSupported());refuses(()->stream.skip(1));
        }
        try(var stream=new ReviewedPhotoInputStream(new ByteArrayInputStream(bytes),2,current::get,revision::get)){
            check(stream.readNBytes(2).length==2);refuses(stream::read);
        }
        try(var stream=new ReviewedPhotoInputStream(new ByteArrayInputStream(bytes),4,current::get,revision::get)){
            refuses(stream::readAllBytes);
        }
        try(var stream=new ReviewedPhotoInputStream(new ByteArrayInputStream(bytes),3,current::get,revision::get)){
            check(stream.read()==1);current.set(false);refuses(stream::read);current.set(true);
        }
        try(var stream=new ReviewedPhotoInputStream(new ByteArrayInputStream(bytes),3,current::get,revision::get)){
            check(Arrays.equals(stream.readNBytes(3),bytes));revision.set(false);refuses(stream::read);revision.set(true);
        }
        var revoking=new ByteArrayInputStream(bytes){public synchronized int read(byte[] b,int o,int n){int read=super.read(b,o,n);current.set(false);return read;}};
        try(var stream=new ReviewedPhotoInputStream(revoking,3,current::get,revision::get)){refuses(()->stream.read(new byte[3]));}current.set(true);
        revision.set(false);refuses(()->new ReviewedPhotoInputStream(new ByteArrayInputStream(bytes),3,current::get,revision::get));revision.set(true);
        check(!ReviewedPhotoInputStream.validSize(0));check(!ReviewedPhotoInputStream.validSize(ReviewedPhotoInputStream.MAX_BYTES+1));
        refuses(()->new ReviewedPhotoInputStream(new ByteArrayInputStream(bytes),0,current::get,revision::get));
        refuses(()->new ReviewedPhotoInputStream(new ByteArrayInputStream(bytes),ReviewedPhotoInputStream.MAX_BYTES+1,current::get,revision::get));
    }
    public static void main(String[] args)throws IOException{verify();System.out.println(checks+" reviewed photo stream checks passed");}
}
