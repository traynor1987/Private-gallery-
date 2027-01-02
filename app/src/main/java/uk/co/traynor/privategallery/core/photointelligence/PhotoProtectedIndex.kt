package uk.co.traynor.privategallery.core.photointelligence

import android.os.Looper
import java.util.concurrent.atomic.AtomicReference
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog
import uk.co.traynor.privategallery.core.vault.VaultItemState

/** Candidate-only indexed review scope tied to the actual captured Space.
 * Production callsites remain disabled until real Android independent-witness
 * qualification, trusted enrollment/generation and owner opt-in are admitted. */
internal class PhotoProtectedIndex(
    private val access: EvidenceAccess,
    // Construct only after explicit owner confirmation. Durable trusted state
    // is still required before a product callsite can activate this bridge.
    private val consent: PhotoIndexConsent,
    durable:PhotoIndexDurableWitness,
) : AutoCloseable {
    private val space=when(access.owner) {
        EvidenceCatalog.Owner.PRIMARY -> PhotoIndexRecordCipher.Space.PRIMARY
        EvidenceCatalog.Owner.HIDDEN -> PhotoIndexRecordCipher.Space.HIDDEN
    }
    private val retirement=AtomicReference<AutoCloseable?>()
    init {require(consent.owner()==space&&consent.attach())}
    /** Cheap owner/consent check also used by the protected UI publication fence.
     * All actual store/source IO still requires the existing worker boundary. */
    fun authorityCurrent()=access.current()&&consent.current()
    private fun current()=Looper.myLooper()!=Looper.getMainLooper()&&authorityCurrent()
    private val store=PhotoIndexStore(access.root,space,object:PhotoIndexStore.Authority {
        override fun current()=this@PhotoProtectedIndex.current()
        override fun bindingCurrent(binding:PhotoIndexRecordCipher.Binding)=
            current()&&consent.bindingAllowed(binding)
        override fun maintenanceAllowed(removeId:String?,fromGeneration:Long,toGeneration:Long)=
            current()&&consent.maintenanceAllowed(removeId,fromGeneration,toGeneration)
        override fun revisionCurrent(binding:PhotoIndexRecordCipher.Binding):Boolean {
            if (!bindingCurrent(binding)) return false
            return runCatching {
                val item=access.sources.inspect(binding.itemId()).item
                item.id==binding.itemId()&&item.state==VaultItemState.COMPLETE&&
                    item.mimeType.startsWith("image/")&&
                    PhotoVaultRevision.identity(item.plaintextSha256,item.plaintextSize)==binding.revision()&&bindingCurrent(binding)
            }.getOrDefault(false)
        }
        override fun acquire():PhotoIndexStore.Lease {
            check(current())
            val lease=access.leases.acquire()
            return object:PhotoIndexStore.Lease {
                override fun key()=lease.key()
                override fun current()=lease.current()&&this@PhotoProtectedIndex.current()
                override fun commit(action:PhotoIndexStore.Commit) {
                    lease.commit {
                        consent.commitIfCurrent{check(current());action.run();check(current())}
                    }
                }
                override fun close()=lease.close()
            }
        }
    },durable)
    /** No alternate source can be supplied to an indexed review: same access
     * root, owner, lease and consent drive source verification and catalogue. */
    val source=PhotoVaultScanSource.indexed(access){authorityCurrent()}
    fun binding(row:PhotoVaultScanSource.Row):PhotoIndexRecordCipher.Binding {
        check(current()&&row.item.source()==source.kind)
        return consent.bindingFor(row.item.id(),row.item.revision())
    }
    init {
        val registration=access.onRetire {close()}
        retirement.set(registration)
        if(!consent.current())close()
    }
    /** Callback is only a retirement signal, never an authority or resource
     * disposal callback under the originating commit monitor. */
    fun onRetire(action:()->Unit):AutoCloseable=consent.onRetire{action()}
    /** Owner/model/generation bound checkpoint, not a scan or receipt. */
    data class Checkpoint(val matchingRows:Int,val eligibleRows:Int,val storedRows:Int)
    fun checkpoint(rows:List<PhotoVaultScanSource.Row>):Checkpoint {
        check(current())
        val result=store.checkpoint(consent.indexGeneration(),rows.map{binding(it)})
        check(current())
        return Checkpoint(result.matchingRows(),result.eligibleRows(),result.storedRows())
    }
    fun lookup(binding:PhotoIndexRecordCipher.Binding):PhotoIndexRecordCipher.Record? = store.lookup(binding)
    fun put(binding:PhotoIndexRecordCipher.Binding,image:FloatArray,sensitive:Double)=store.put(binding,image,sensitive)
    fun tryPut(binding:PhotoIndexRecordCipher.Binding,image:FloatArray,sensitive:Double)=store.tryPut(binding,image,sensitive)
    fun remove(itemId:String,generation:Long):Boolean {
        check(current()&&consent.claimMaintenance(itemId,generation,generation))
        return try{store.remove(itemId,generation)}finally{close()}
    }
    fun reset(fromGeneration:Long,toGeneration:Long) {
        check(current()&&consent.claimMaintenance(null,fromGeneration,toGeneration))
        try{store.reset(fromGeneration,toGeneration)}finally{close()}
    }
    override fun close() {
        consent.close()
        retirement.getAndSet(null)?.close()
    }
}

