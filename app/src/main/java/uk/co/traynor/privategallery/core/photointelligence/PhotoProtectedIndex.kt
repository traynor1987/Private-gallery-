package uk.co.traynor.privategallery.core.photointelligence

import android.os.Looper
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog
import uk.co.traynor.privategallery.core.vault.VaultItemState

/** Uncalled bridge to actual captured Space authority.
 * The future host must explicitly enable indexing, pin models and a trusted generation.
 * No repository reads until explicitly requested through lookup or put. */
internal class PhotoProtectedIndex(
    private val access: EvidenceAccess,
    private val optedIn: () -> Boolean,
    private val liveModelGeneration: (PhotoIndexRecordCipher.Binding) -> Boolean,
) {
    private val space=when(access.owner) {
        EvidenceCatalog.Owner.PRIMARY -> PhotoIndexRecordCipher.Space.PRIMARY
        EvidenceCatalog.Owner.HIDDEN -> PhotoIndexRecordCipher.Space.HIDDEN
    }
    private fun current()=Looper.myLooper()!=Looper.getMainLooper()&&access.current()&&optedIn()
    private val store=PhotoIndexStore(access.root,space,object:PhotoIndexStore.Authority {
        override fun current()=this@PhotoProtectedIndex.current()
        override fun revisionCurrent(binding:PhotoIndexRecordCipher.Binding):Boolean {
            if (!current()||binding.space()!=space||!liveModelGeneration(binding)) return false
            return runCatching {
                val item=access.sources.inspect(binding.itemId()).item
                item.id==binding.itemId()&&item.state==VaultItemState.COMPLETE&&
                    item.mimeType.startsWith("image/")&&
                    PhotoVaultRevision.identity(item.plaintextSha256,item.plaintextSize)==binding.revision()&&liveModelGeneration(binding)&&current()
            }.getOrDefault(false)
        }
        override fun acquire():PhotoIndexStore.Lease {
            check(current())
            val lease=access.leases.acquire()
            return object:PhotoIndexStore.Lease {
                override fun key()=lease.key()
                override fun current()=lease.current()&&this@PhotoProtectedIndex.current()
                override fun commit(action:PhotoIndexStore.Commit) {
                    lease.commit {check(current());action.run();check(current())}
                }
                override fun close()=lease.close()
            }
        }
    })
    fun lookup(binding:PhotoIndexRecordCipher.Binding):PhotoIndexRecordCipher.Record? = store.lookup(binding)
    fun put(binding:PhotoIndexRecordCipher.Binding,image:FloatArray,sensitive:Double)=store.put(binding,image,sensitive)
}
