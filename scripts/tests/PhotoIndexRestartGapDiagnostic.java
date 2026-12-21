package uk.co.traynor.privategallery.core.photointelligence;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Standalone adversarial diagnostic, NOT a certification test.
 * Real separate JVMs with local synthetic keys/content; no actual vault inputs.
 * Reports whether a prior authenticated app-file snapshot is accepted after
 * restart. A reproduced gap is evidence to keep persistence disabled. */
public final class PhotoIndexRestartGapDiagnostic {
    private static final String SELF=PhotoIndexRestartGapDiagnostic.class.getName();
    private static final PhotoIndexRecordCipher.Binding B=new PhotoIndexRecordCipher.Binding(
        PhotoIndexRecordCipher.Space.PRIMARY,"synthetic_item","d".repeat(64)+":10",
        "a".repeat(64),"b".repeat(64),"c".repeat(64),1);
    private static class SyntheticAuthority implements PhotoIndexStore.Authority {
        public boolean current(){return true;}
        public boolean bindingCurrent(PhotoIndexRecordCipher.Binding binding){return B.equals(binding);}
        public boolean revisionCurrent(PhotoIndexRecordCipher.Binding binding){return B.equals(binding);}
        public boolean maintenanceAllowed(String item,long from,long to){return false;}
        public PhotoIndexStore.Lease acquire(){
            byte[] key=new byte[32];Arrays.fill(key,(byte)42);
            return new PhotoIndexStore.Lease(){
                boolean open=true;
                public byte[] key(){if(!open)throw new SecurityException();return key;}
                public boolean current(){return open;}
                public void commit(PhotoIndexStore.Commit action)throws Exception{
                    if(!open)throw new SecurityException();action.run();
                }
                public void close(){open=false;Arrays.fill(key,(byte)0);}
            };
        }
    }
    private static void require(boolean test,String label){if(!test)throw new AssertionError(label);}
    private static String status(PhotoIndexStore store){
        try(var record=store.lookup(B)){
            return record==null?"EMPTY":"SCORE:"+record.sensitiveScore();
        }catch(SecurityException denied){return "REJECTED";}
    }
    private static void child(Path root,String operation) {
        var store=new PhotoIndexStore(root.toFile(),B.space(),new SyntheticAuthority());
        final float[] vector=new float[512];vector[0]=1;
        try{
            switch(operation){
                case "seed" -> {require(status(store).equals("EMPTY"),"fresh catalogue");store.put(B,vector,.25);}
                case "update" -> {require(status(store).equals("SCORE:0.25"),"read original");store.put(B,vector,.75);}
                case "probe" -> {}
                default -> throw new AssertionError("unexpected diagnostic operation");
            }
            System.out.println(status(store));
        }finally{Arrays.fill(vector,0f);}
    }
    private static String run(Path root,String operation)throws Exception{
        String javaExecutable=Path.of(System.getProperty("java.home"),"bin","java").toString();
        var p=new ProcessBuilder(javaExecutable,"-cp",System.getProperty("java.class.path"),SELF,
            root.toString(),operation).redirectErrorStream(true).start();
        if(!p.waitFor(10,TimeUnit.SECONDS)){p.destroyForcibly();throw new AssertionError("child timeout");}
        String result=new String(p.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).trim();
        require(p.exitValue()==0,"child failed: "+result);
        return result;
    }
    public static void main(String[] args)throws Exception{
        if(args.length==2){child(Path.of(args[0]),args[1]);return;}
        require(args.length==0,"invalid arguments");
        Path root=Files.createTempDirectory("nova-index-restart-diagnostic");
        byte[] earlier=null,latest=null;
        try{
            require(run(root,"seed").equals("SCORE:0.25"),"seed");
            Path file;
            try(var files=Files.walk(root)){
                var all=files.filter(Files::isRegularFile).toList();
                require(all.size()==1,"single synthetic catalogue");file=all.get(0);
            }
            earlier=Files.readAllBytes(file);
            require(run(root,"update").equals("SCORE:0.75"),"updated");
            latest=Files.readAllBytes(file);
            require(!Arrays.equals(earlier,latest),"distinct authenticated snapshots");
            require(run(root,"probe").equals("SCORE:0.75"),"cold healthy latest control");
            // Restore old authentic ciphertext at same generation, not simply tampered bytes.
            Files.write(file,earlier);
            String replay=run(root,"probe");
            require(replay.equals("SCORE:0.25")||replay.equals("REJECTED"),"unexpected replay result: "+replay);
            Files.write(file,latest);
            require(run(root,"probe").equals("SCORE:0.75"),"restore healthy latest control");
            Files.delete(file);
            String missing=run(root,"probe");
            require(missing.equals("EMPTY")||missing.equals("REJECTED"),"unexpected deletion result: "+missing);
            // The diagnostic itself succeeds either when it reproduces the gap or
            // when a later trusted-anchor implementation rejects the challenges.
            System.out.println("Cold-process same-generation replay: "+replay);
            System.out.println("Cold-process catalogue deletion: "+missing);
            boolean gap=!replay.equals("REJECTED")||!missing.equals("REJECTED");
            System.out.println(gap?"DURABLE GAP OBSERVED — persistent activation blocked":"CHALLENGES REJECTED — not a hardware certification");
        }finally{
            if(earlier!=null)Arrays.fill(earlier,(byte)0);
            if(latest!=null)Arrays.fill(latest,(byte)0);
            try(var paths=Files.walk(root)){for(var f:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(f);}
        }
    }
}
