package uk.co.traynor.privategallery.core.permissions;

import static uk.co.traynor.privategallery.core.permissions.CapabilityDenialStore.*;
import static uk.co.traynor.privategallery.core.permissions.LocalCapabilityPolicy.*;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CapabilityDenialStoreTest {
    private static final Scope SCOPE = new Scope("appA","accountA","providerA",Capability.LOCAL_CONTACT_READ);
    private static final Identity PRIMARY = new Identity(Space.PRIMARY,"profileA",SCOPE);
    private static final Identity HIDDEN = new Identity(Space.HIDDEN,"profileA",SCOPE);
    private static final byte[] KEY = new byte[32];
    private static void require(boolean b){if(!b)throw new AssertionError();}
    private static void refused(Runnable r){try{r.run();throw new AssertionError();}catch(IllegalStateException|SecurityException expected){}}
    private static class Fixture implements AutoCloseable {
        final File dir;
        final AtomicBoolean live=new AtomicBoolean(true);
        boolean revokeBeforeCommit;
        byte[] lastCopy;
        Fixture() throws Exception { dir=Files.createTempDirectory("synthetic-denials").toFile(); }
        LeaseFactory factory(byte[] key){
            return () -> {
                byte[] copy=key.clone();lastCopy=copy;
                return new Lease() {
                    boolean closed;
                    @Override public byte[] key(){return copy;}
                    @Override public boolean current(){return live.get()&&!closed;}
                    @Override public void commit(Commit action)throws Exception{
                        if(revokeBeforeCommit)live.set(false);
                        if(!current())throw new SecurityException();
                        action.run();
                        if(!current())throw new SecurityException();
                    }
                    @Override public void close(){closed=true;Arrays.fill(copy,(byte)0);}
                };
            };
        }
        CapabilityDenialStore store(Space space,byte[] key){return new CapabilityDenialStore(dir,space,factory(key));}
        CapabilityDenialStore store(){return store(Space.PRIMARY,KEY);}
        File primaryFile(){return new File(dir,"novaos107-capability-denials-primary/metadata-00000000-0000-4000-8000-000000010703.enc");}
        @Override public void close()throws Exception{
            try(var all=Files.walk(dir.toPath())){
                for(var f:all.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);
            }
        }
    }
    @org.junit.Test public void durableExplicitDenyPersistsAcrossFreshInstancesWithoutGrant()throws Exception{
        try(var f=new Fixture()){
            var a=f.store();
            require(a.status(PRIMARY,()->true)==Status.UNAVAILABLE_DENY);
            refused(()->a.recordDeny(PRIMARY,false,()->true));
            require(!f.primaryFile().exists());
            require(a.recordDeny(PRIMARY,true,()->true)==Status.RECORDED_DENY);
            require(f.primaryFile().isFile());
            require(f.store().status(PRIMARY,()->true)==Status.RECORDED_DENY);
            byte[] before=Files.readAllBytes(f.primaryFile().toPath());
            require(f.store().recordDeny(PRIMARY,true,()->true)==Status.RECORDED_DENY);
            require(Arrays.equals(before,Files.readAllBytes(f.primaryFile().toPath())));
            require(!new String(before,java.nio.charset.StandardCharsets.ISO_8859_1).contains("accountA"));
            require(Status.values().length==2);
            var session=new Session(Space.PRIMARY,"profileA","session");
            require(new LocalCapabilityPolicy(session,0).claim(SCOPE,1,new Proof(session,SCOPE,true,true,true,true,true))==null);
        }
    }
    @org.junit.Test public void spaceProfileApplicationAccountProviderCapabilityAndKeyAreBound()throws Exception{
        try(var f=new Fixture()){
            var primary=f.store();
            require(primary.recordDeny(PRIMARY,true,()->true)==Status.RECORDED_DENY);
            for(Identity other:java.util.List.of(
                HIDDEN, new Identity(Space.PRIMARY,"profileB",SCOPE),
                new Identity(Space.PRIMARY,"profileA",new Scope("otherApp","accountA","providerA",SCOPE.capability())),
                new Identity(Space.PRIMARY,"profileA",new Scope("appA","accountB","providerA",SCOPE.capability())),
                new Identity(Space.PRIMARY,"profileA",new Scope("appA","accountA","providerB",SCOPE.capability())),
                new Identity(Space.PRIMARY,"profileA",new Scope("appA","accountA","providerA",Capability.LOCAL_TASK_READ))))
                require(primary.status(other,()->true)==Status.UNAVAILABLE_DENY);
            byte[] another=new byte[32];another[0]=1;
            require(f.store(Space.PRIMARY,another).status(PRIMARY,()->true)==Status.UNAVAILABLE_DENY);
            var hidden=f.store(Space.HIDDEN,KEY);
            require(hidden.status(HIDDEN,()->true)==Status.UNAVAILABLE_DENY);
            refused(()->hidden.recordDeny(PRIMARY,true,()->true));
            require(hidden.recordDeny(HIDDEN,true,()->true)==Status.RECORDED_DENY);
            require(primary.status(PRIMARY,()->true)==Status.RECORDED_DENY);
            // Even if same synthetic root/key bytes are used, space domains and directories differ.
            require(new File(f.dir,"novaos107-capability-denials-hidden").isDirectory());
        }
    }
    @org.junit.Test public void revokedOwnerAndStaleReviewCannotPromote()throws Exception{
        try(var f=new Fixture()){
            var store=f.store();
            refused(()->store.recordDeny(PRIMARY,true,()->false));
            require(!f.primaryFile().exists());
            f.revokeBeforeCommit=true;
            refused(()->store.recordDeny(PRIMARY,true,()->true));
            require(!f.primaryFile().exists());
            require(store.status(PRIMARY,()->true)==Status.UNAVAILABLE_DENY);
            require(f.lastCopy!=null && Arrays.equals(f.lastCopy,new byte[32]));
            File stageDir=f.primaryFile().getParentFile();
            if(stageDir.isDirectory())require(stageDir.listFiles().length==0);
            f.live.set(true);f.revokeBeforeCommit=false;
            require(store.recordDeny(PRIMARY,true,()->true)==Status.RECORDED_DENY);
            require(store.status(PRIMARY,()->false)==Status.UNAVAILABLE_DENY);
        }
    }
    @org.junit.Test public void tamperedCatalogueFailsClosedAndCannotBeSilentlyReplaced()throws Exception{
        try(var f=new Fixture()){
            var a=f.store();
            require(a.recordDeny(PRIMARY,true,()->true)==Status.RECORDED_DENY);
            byte[] corrupted=Files.readAllBytes(f.primaryFile().toPath());corrupted[corrupted.length-1]^=1;
            Files.write(f.primaryFile().toPath(),corrupted);
            require(f.store().status(PRIMARY,()->true)==Status.UNAVAILABLE_DENY);
            refused(()->f.store().recordDeny(PRIMARY,true,()->true));
            require(Arrays.equals(corrupted,Files.readAllBytes(f.primaryFile().toPath())));
            Files.delete(f.primaryFile().toPath());
            require(f.store().status(PRIMARY,()->true)==Status.UNAVAILABLE_DENY);
        }
    }
    @org.junit.Test public void catalogueRollbackStillCannotCreateAccess()throws Exception{
        try(var f=new Fixture()){
            var other=new Identity(Space.PRIMARY,"profileA",new Scope("appA","accountB","providerA",SCOPE.capability()));
            require(f.store().recordDeny(PRIMARY,true,()->true)==Status.RECORDED_DENY);
            byte[] old=Files.readAllBytes(f.primaryFile().toPath());
            require(f.store().recordDeny(other,true,()->true)==Status.RECORDED_DENY);
            require(f.store().status(other,()->true)==Status.RECORDED_DENY);
            Files.write(f.primaryFile().toPath(),old);
            require(f.store().status(PRIMARY,()->true)==Status.RECORDED_DENY);
            require(f.store().status(other,()->true)==Status.UNAVAILABLE_DENY);
        }
    }
    @org.junit.Test public void unsupportedScopeAndFullCatalogueRefuseWithoutEviction()throws Exception{
        try(var f=new Fixture()){
            try{new Identity(Space.PRIMARY,"profileA",new Scope("appA","accountA","providerA",Capability.CLOUD_DISCLOSURE));throw new AssertionError();}
            catch(IllegalArgumentException expected){}
            var a=f.store();
            for(int i=0;i<128;i++){
                var identity=new Identity(Space.PRIMARY,"profileA",new Scope("appA","account"+i,"providerA",SCOPE.capability()));
                require(a.recordDeny(identity,true,()->true)==Status.RECORDED_DENY);
            }
            refused(()->a.recordDeny(PRIMARY,true,()->true));
            var first=new Identity(Space.PRIMARY,"profileA",new Scope("appA","account0","providerA",SCOPE.capability()));
            require(f.store().status(first,()->true)==Status.RECORDED_DENY);
            require(f.store().status(PRIMARY,()->true)==Status.UNAVAILABLE_DENY);
        }
    }
    @org.junit.Test public void builtInTaskReadIsVaultLocalDenyOnlyAndNeverConfusedWithExternalScopes()throws Exception{
        try(var f=new Fixture()){
            var primary=BuiltInTaskReadDenial.identity(Space.PRIMARY);
            var hidden=BuiltInTaskReadDenial.identity(Space.HIDDEN);
            require(primary.equals(BuiltInTaskReadDenial.identity(Space.PRIMARY)));
            require(!primary.equals(hidden));
            require(primary.scope().capability()==Capability.LOCAL_TASK_READ);
            var store=f.store();
            require(store.status(primary,()->true)==Status.UNAVAILABLE_DENY);
            require(!f.primaryFile().exists());
            refused(()->store.recordDeny(primary,false,()->true));
            require(!f.primaryFile().exists());
            require(store.recordDeny(primary,true,()->true)==Status.RECORDED_DENY);
            require(f.store().status(primary,()->true)==Status.RECORDED_DENY);
            require(f.store(Space.HIDDEN,KEY).status(hidden,()->true)==Status.UNAVAILABLE_DENY);
            var external=new Identity(Space.PRIMARY,primary.profileId(),
                new Scope(primary.scope().applicationId(),"external-account",primary.scope().providerId(),Capability.LOCAL_TASK_READ));
            require(store.status(external,()->true)==Status.UNAVAILABLE_DENY);
            require(store.status(primary,()->false)==Status.UNAVAILABLE_DENY);
            var session=new Session(Space.PRIMARY,primary.profileId(),"fresh");
            require(new LocalCapabilityPolicy(session,0).claim(primary.scope(),1,
                new Proof(session,primary.scope(),true,true,true,true,true))==null);
        }
    }
    public static void main(String[] args)throws Exception{
        var t=new CapabilityDenialStoreTest();
        t.durableExplicitDenyPersistsAcrossFreshInstancesWithoutGrant();
        t.spaceProfileApplicationAccountProviderCapabilityAndKeyAreBound();
        t.revokedOwnerAndStaleReviewCannotPromote();
        t.tamperedCatalogueFailsClosedAndCannotBeSilentlyReplaced();
        t.catalogueRollbackStillCannotCreateAccess();
        t.unsupportedScopeAndFullCatalogueRefuseWithoutEviction();
        t.builtInTaskReadIsVaultLocalDenyOnlyAndNeverConfusedWithExternalScopes();
        System.out.println("7 CapabilityDenialStore tests passed");
    }
}
