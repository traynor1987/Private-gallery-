package uk.co.traynor.privategallery.core.photointelligence

import android.os.Looper
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog

/**
 * Immutable source-review gate. No setting, caller boolean, or build property
 * can authorize product indexing. This candidate enables protected-vault
 * qualification only; release admission still requires exact product evidence.
 * Device persistence has a separate, independently closed gate.
 */
internal object PhotoIndexQualification {
    fun ready():Boolean=true
}

/** Explicit foreground owner choice; never persisted as a blanket grant. */
internal enum class PhotoIndexMode { SESSION_ONLY,REUSE_EXISTING,CREATE_NEW }

internal class PhotoIndexEnrollment private constructor(
    val index:PhotoProtectedIndex,private val captured:Captured,
):AutoCloseable {
    fun current()=captured.current()&&index.authorityCurrent()
    override fun close(){try{index.close()}finally{captured.close()}}

    private class Captured(
        val access:EvidenceAccess,val space:PhotoIndexRecordCipher.Space,
        val witness:PhotoIndexDurableWitness,val ticket:PhotoIndexStore.GenerationTicket,
        private val foreground:()->Boolean,
    ):AutoCloseable {
        fun current()=ticket.current()&&foreground()&&access.current()
        override fun close(){try{ticket.close()}finally{access.close()}}
    }
    companion object {
        /** Caller binds the intended review route before owner lease acquisition.
         * A mismatched factory result is retired before index keys or disk IO. */
        internal fun ownerFor(source:PhotoReviewPolicy.Source):EvidenceCatalog.Owner=when(source){
            PhotoReviewPolicy.Source.PRIMARY->EvidenceCatalog.Owner.PRIMARY
            PhotoReviewPolicy.Source.HIDDEN->EvidenceCatalog.Owner.HIDDEN
            PhotoReviewPolicy.Source.DEVICE->throw SecurityException("Device index enrollment unavailable")
        }
        internal fun scopedFactory(source:PhotoReviewPolicy.Source,factory:()->EvidenceAccess?):()->EvidenceAccess? {
            val expected=ownerFor(source)
            return {
                val access=factory()
                if(access!=null&&access.owner!=expected){
                    access.close()
                    throw SecurityException("Index owner mismatch")
                }
                access
            }
        }
        private fun capture(factory:()->EvidenceAccess?,create:Boolean,foreground:()->Boolean):Captured {
            // Qualification denial precedes factory access, key lookup or disk.
            check(PhotoIndexQualification.ready()){"Encrypted index still awaiting qualification"}
            check(Looper.myLooper()!=Looper.getMainLooper()&&foreground())
            val access=checkNotNull(factory()){"Index owner authority unavailable"}
            try {
                val live={foreground()&&access.current()}
                check(live())
                val space=when(access.owner){
                    EvidenceCatalog.Owner.PRIMARY->PhotoIndexRecordCipher.Space.PRIMARY
                    EvidenceCatalog.Owner.HIDDEN->PhotoIndexRecordCipher.Space.HIDDEN
                }
                val keys=AndroidPhotoIndexDurableKeys(space,access.root.canonicalFile.path){live()}
                val witness=PhotoIndexDurableWitness(keys,create)
                val readOnly=object:PhotoIndexStore.Authority {
                    override fun current()=live()
                    override fun bindingCurrent(binding:PhotoIndexRecordCipher.Binding)=false
                    override fun revisionCurrent(binding:PhotoIndexRecordCipher.Binding)=false
                    override fun maintenanceAllowed(removeId:String?,fromGeneration:Long,toGeneration:Long)=false
                    override fun acquire():PhotoIndexStore.Lease {
                        check(live())
                        val lease=access.leases.acquire()
                        return object:PhotoIndexStore.Lease {
                            override fun key()=lease.key()
                            override fun current()=lease.current()&&live()
                            override fun commit(action:PhotoIndexStore.Commit)=error("Enrollment probe is read-only")
                            override fun close()=lease.close()
                        }
                    }
                }
                val ticket=PhotoIndexStore(access.root,space,readOnly,witness).claimGeneration(create)
                return Captured(access,space,witness,ticket,foreground)
            }catch(failure:Throwable){access.close();throw failure}
        }
        fun open(factory:()->EvidenceAccess?,mode:PhotoIndexMode,foreground:()->Boolean):PhotoIndexEnrollment {
            check(mode!=PhotoIndexMode.SESSION_ONLY)
            val captured=capture(factory,mode==PhotoIndexMode.CREATE_NEW,foreground)
            try {
                val consent=PhotoIndexConsent.confirmedIndexing(captured.space,captured.ticket.generation(),
                    PhotoModelAssets.SEMANTIC_SHA,PhotoModelAssets.SENSITIVE_SHA,PhotoModelAssets.TOKENIZER_SHA){captured.current()}
                return PhotoIndexEnrollment(PhotoProtectedIndex(captured.access,consent,captured.witness),captured)
            }catch(failure:Throwable){captured.close();throw failure}
        }
        /** Separate explicit confirmation, no original reads or removal.
         * Only a witnessed current catalogue can be cleared. Ambiguous or
         * corrupt state is quarantined, never silently reset or re-enrolled. */
        fun clear(factory:()->EvidenceAccess?,foreground:()->Boolean) {
            capture(factory,false,foreground).use{captured->
                val generation=captured.ticket.generation()
                check(generation<Long.MAX_VALUE)
                val consent=PhotoIndexConsent.confirmedReset(captured.space,generation,generation+1){captured.current()}
                PhotoProtectedIndex(captured.access,consent,captured.witness).use{index->
                    index.reset(generation,generation+1)
                }
            }
        }
    }
}
