package uk.co.traynor.privategallery.core.vault

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.io.OutputStream
import java.util.UUID
import uk.co.traynor.privategallery.core.crypto.EncryptionHeader
import uk.co.traynor.privategallery.core.crypto.VaultCipher
import uk.co.traynor.privategallery.core.crypto.RecoveryEnvelope
import uk.co.traynor.privategallery.core.crypto.RecoveryWrappedKey
import uk.co.traynor.privategallery.core.security.PinVaultKeyStore
import uk.co.traynor.privategallery.core.security.RecoveryVaultKeyStore

sealed interface ImportResult {
    data class Imported(val item: VaultItem) : ImportResult
    data class Duplicate(val existing: VaultItem) : ImportResult
}

/** Android adapter for local-first vault operations. */
class AndroidVaultRepository @JvmOverloads constructor(
    private val context: Context,
    private val vaultKey: ByteArray,
    private val publish: ((() -> Unit) -> Unit) = { it() },
    private val authorized: () -> Boolean = {true},
) : VaultImportSink {
    private val root = File(context.filesDir, "vault")
    private val payloads = EncryptedPayloadStore(root)
    private val index = EncryptedIndexStore(root)
    private val resolver: ContentResolver = context.contentResolver

    private val presentation get() = VaultPresentationStore(root,"primary",vaultKey,publish)
    fun presentationSort():String? = synchronized(METADATA_LOCK){presentation.sort()}
    fun presentationSort(value:String) = synchronized(METADATA_LOCK){ensurePresentationIndex(); presentation.sort(value)}

    fun storageSummary() = synchronized(METADATA_LOCK) {
        uk.co.traynor.privategallery.core.media.VaultStorageStats.calculate(root,presentation.decorate(snapshot().items),File(context.noBackupFilesDir,"camera-primary-v1")) {File(root,"payloads/${it.id}.vault")}
    }
    fun adjustMediaDate(id:String,timestamp:Long?,zone:String?,publish:((()->Unit)->Unit)={it()}) = synchronized(METADATA_LOCK) {
        check(snapshot().items.any {it.id==id && it.state==VaultItemState.COMPLETE}) {"Media unavailable"}
        VaultPresentationStore(root,"primary",vaultKey,publish).adjustDate(id,timestamp,zone)
    }

    fun items(): List<VaultItem> = presentation.decorate(snapshot().items.filter { it.state != VaultItemState.TRASHED })
        .sortedByDescending { it.addedAtEpochMillis ?: it.importedAtEpochMillis }

    fun retentionDays(): Int = synchronized(METADATA_LOCK) { presentation.retentionDays() }
    fun retentionDays(days: Int) = synchronized(METADATA_LOCK) {
        RecentlyDeletedPolicy.validate(days)
        ensurePresentationIndex()
        presentation.retentionDays(days)
    }

    fun recentlyDeleted(): List<VaultItem> = presentation.decorate(snapshot().items.filter { it.state == VaultItemState.TRASHED })
        .sortedByDescending { it.deletedAtEpochMillis }

    /** Keeps ciphertext and encrypted collection membership for 30 days. */
    fun moveToRecentlyDeleted(itemId: String, now: Long = System.currentTimeMillis()) = synchronized(METADATA_LOCK) {
        require(now > 0)
        val current = snapshot()
        check(current.items.any { it.id == itemId && it.state == VaultItemState.COMPLETE }) { "Vault item is unavailable" }
        saveSnapshot(current.copy(items = current.items.map {
            if (it.id == itemId) it.copy(state = VaultItemState.TRASHED, deletedAtEpochMillis = now) else it
        }))
    }

    /** Recheck the exact authenticated source version; retain ciphertext for normal recovery. */
    internal fun trashVerifiedSource(expected: VaultItem, publishIfAllowed:((()->Unit)->Unit)={it()}) = synchronized(METADATA_LOCK) {
        val actual=snapshot().items.single {it.id==expected.id && it.state==VaultItemState.COMPLETE}
        check(actual.plaintextSize==expected.plaintextSize &&
            MessageDigest.isEqual(actual.plaintextSha256,expected.plaintextSha256) &&
            MessageDigest.isEqual(actual.payloadNonce,expected.payloadNonce)) {"Primary source changed"}
        publishIfAllowed {moveToRecentlyDeleted(actual.id)}
    }

    fun restoreRecentlyDeleted(itemId: String) = synchronized(METADATA_LOCK) {
        val current = snapshot()
        val item = current.items.singleOrNull { it.id == itemId && it.state == VaultItemState.TRASHED }
            ?: error("Deleted item is unavailable")
        check(payloads.verify(StoredPayload(item.id,payloadFile(item),item.plaintextSize,item.plaintextSha256,item.payloadNonce),vaultKey){!authorized()}) {
            "Encrypted media integrity check failed; item retained in Recently Deleted"
        }
        saveSnapshot(current.copy(items = current.items.map {
            if (it.id == itemId) it.copy(state = VaultItemState.COMPLETE, deletedAtEpochMillis = null) else it
        }))
    }

    fun deleteExpiredRecentlyDeleted(now: Long = System.currentTimeMillis()) = expireRecentlyDeleted(now) {}

    /** Select and revoke the exact purge set under the same metadata/retention snapshot. */
    internal fun expireRecentlyDeleted(now:Long,beforeDelete:(List<String>)->Unit) = synchronized(METADATA_LOCK) {
        val days=retentionDays()
        val expired=snapshot().items.filter {it.state==VaultItemState.TRASHED && RecentlyDeletedPolicy.expired(it.deletedAtEpochMillis,now,days)}
        beforeDelete(expired.map {it.id})
        expired.forEach {deleteFromVault(it)}
    }

    /** Holds metadata stable while ciphertext is authenticated and copied to a user-selected document. */
    fun exportBackup(recoveryKey: CharArray, envelope: RecoveryWrappedKey, output: OutputStream,
                     progress: (Int, Int) -> Unit = { _, _ -> }, cancelled: () -> Boolean = { false }) = synchronized(METADATA_LOCK) {
        val recovered = RecoveryEnvelope.unwrap(recoveryKey, envelope)
        try {
            check(MessageDigest.isEqual(recovered, vaultKey)) { "Recovery key does not match this Vault" }
            val current = snapshot()
            if (!File(root, "vault-index.enc").exists()) saveSnapshot(current)
            VaultBackupArchive.write(root, vaultKey, envelope, output, progress, cancelled)
        } finally { recovered.fill(0) }
    }

    internal fun backupSnapshot():VaultIndexSnapshot = synchronized(METADATA_LOCK) {
        snapshot().let { it.copy(items=presentation.decorate(it.items),collections=presentation.decorateCollections(it.collections)) }
    }

    /** Additive import: encrypted payloads are invisible until one atomic merged index commit. */
    internal fun restorePortable(producer:uk.co.traynor.privategallery.core.backup.BackupMediaProducer,restoreFavourite:Boolean=false):Int =
        restoreMedia(producer, restoreFavourite, recoveringEvidence = false)

    internal fun recoverEvidenceOriginals(producer: uk.co.traynor.privategallery.core.backup.BackupMediaProducer,
        current: () -> Boolean): Int = restoreMedia(producer, restoreFavourite = false, recoveringEvidence = true, current = current)

    private fun restoreMedia(producer: uk.co.traynor.privategallery.core.backup.BackupMediaProducer,
        restoreFavourite: Boolean, recoveringEvidence: Boolean, current: () -> Boolean = { true }): Int = synchronized(METADATA_LOCK) {
        check(current())
        val before=snapshot()
        if (recoveringEvidence && !File(root, "vault-index.enc").exists()) {
            // Commit a known empty index first, so interrupted media promotion remains recoverable.
            publish { check(authorized() && current()); index.saveSnapshot(before, vaultKey) }
        }
        val added=mutableListOf<VaultItem>();val files=mutableListOf<File>();val ids=linkedMapOf<String,String>()
        var published=false
        try {
            val collections=producer.produce { source,input ->
                check(authorized())
                check(current())
                require(!ids.containsKey(source.id))
                val id = if (recoveringEvidence) source.id else UUID.randomUUID().toString()
                val existing = if (recoveringEvidence) before.items.firstOrNull { it.id == id } else null
                if (existing != null) {
                    uk.co.traynor.privategallery.core.backup.BackupMedia.verifyRecoveryIdentity(source, existing)
                    withHiddenCopySource(id, { !authorized() || !current() }) { _, input ->
                        uk.co.traynor.privategallery.core.backup.BackupMedia.drainRecoveryOriginal(input)
                    }
                    ids[source.id] = id
                    return@produce
                }
                require(before.items.size + added.size < 100000)
                val cancelled = { !authorized() || !current() }
                val payload = if (recoveringEvidence) {
                    payloads.recoverUnindexedEvidence(id, input, vaultKey, cancelled)
                } else {
                    payloads.writeAndVerify(id, input, vaultKey, source.mimeType.startsWith("video/"), cancelled)
                }
                files += payload.file
                uk.co.traynor.privategallery.core.backup.BackupMedia.verify(source,payload.plaintextSize,payload.plaintextSha256)
                ids[source.id]=id;added+=source.copy(id=id,payloadNonce=payload.nonce)
            }
            if (recoveringEvidence) {
                require(collections == null)
                if (added.isEmpty()) return@synchronized 0
            }
            val merged=try{uk.co.traynor.privategallery.core.backup.BackupMedia.merge(before,added,ids,collections,restoreFavourite)}finally{collections?.fill(0)}
            check(authorized())
            // Once promotion is attempted, preserve ciphertext even if durability becomes uncertain.
            publish {check(authorized() && current());published=true;index.saveSnapshot(merged,vaultKey)}
            check(authorized());added.size
        }finally {if(!published)files.forEach{it.delete()}}
    }

    fun collections(): List<VaultCollection> = presentation.decorateCollections(snapshot().collections)

    fun itemsInCollection(collectionId: String): List<VaultItem> = presentation.decorate(VaultCollectionsState(snapshot()).itemsIn(collectionId))

    /** The edit ledger is encrypted metadata; it never changes the payload file. */
    fun imageEdit(itemId: String): ImageEditState? = snapshot().imageEdits[itemId]

    fun applyImageCrop(itemId: String, crop: NormalizedCrop): ImageEditState = synchronized(METADATA_LOCK) {
        val current = snapshot()
        val item = current.items.firstOrNull { it.id == itemId } ?: error("Unknown Vault item")
        require(item.mimeType.startsWith("image/")) { "Only images can be cropped" }
        val prior = current.imageEdits[itemId]?.crop
        val updated = ImageEditState(crop = crop, previousCrop = prior)
        saveSnapshot(current.copy(imageEdits = current.imageEdits + (itemId to updated)))
        updated
    }

    /** Restores the immediately preceding crop, or the original image. */
    fun undoImageCrop(itemId: String): ImageEditState? = synchronized(METADATA_LOCK) {
        val current = snapshot()
        val existing = current.imageEdits[itemId] ?: return@synchronized null
        val previous = existing.previousCrop
        val edits = if (previous == null || previous.isOriginal) {
            current.imageEdits - itemId
        } else {
            current.imageEdits + (itemId to ImageEditState(previous))
        }
        saveSnapshot(current.copy(imageEdits = edits))
        edits[itemId]
    }

    /** Removes presentation metadata only; the authenticated original remains intact. */
    fun resetImageCrop(itemId: String) = synchronized(METADATA_LOCK) {
        val current = snapshot()
        if (itemId !in current.imageEdits) return@synchronized
        saveSnapshot(current.copy(imageEdits = current.imageEdits - itemId))
    }

    /** Applies legacy migration without manufacturing a collection on fresh installations. */
    fun migrateLegacyFavourite(): VaultCollection? = mutateCollections { state ->
        val updated = state.migrateLegacyFavourite()
        updated to updated.favouriteCollectionId?.let { id -> updated.collections.singleOrNull { it.id == id } }
    }

    /** Compatibility entry point for the pre-favourite UI; it no longer creates Jenna. */
    @Deprecated("Use migrateLegacyFavourite or favouriteCollection")
    fun ensureJennaCollection(): VaultCollection? = migrateLegacyFavourite()

    fun favouriteCollection(): VaultCollection? = VaultCollectionsState(snapshot()).let { state ->
        state.favouriteCollectionId?.let { id -> state.collections.singleOrNull { it.id == id } }
    }

    internal fun replaceVerifiedEditedSource(original:VaultItem,copy:VaultItem,publish:((()->Unit)->Unit))=synchronized(METADATA_LOCK) {
        val current=snapshot()
        for(expected in listOf(original,copy)) {
            val actual=current.items.single {it.id==expected.id&&it.state==VaultItemState.COMPLETE}
            check(actual.plaintextSize==expected.plaintextSize&&MessageDigest.isEqual(actual.plaintextSha256,expected.plaintextSha256)&&MessageDigest.isEqual(actual.payloadNonce,expected.payloadNonce))
        }
        val next=VaultCollectionsState(current).replaceMedia(original.id,copy.id,System.currentTimeMillis()).asSnapshot()
        index.requireMembershipCapacity(next.memberships.size)
        publish {saveSnapshot(next)}
    }

    fun setCollectionCover(id:String,item:String?,publish:((()->Unit)->Unit)=this.publish) = synchronized(METADATA_LOCK) {
        val next=VaultCollectionsState(snapshot()).setCover(id,item).asSnapshot();publish {saveSnapshot(next)}
    }
    fun pinCollection(id:String,pinned:Boolean,publish:((()->Unit)->Unit)=this.publish) = synchronized(METADATA_LOCK) {
        VaultPresentationStore(root,"primary",vaultKey,publish).pinCollection(id,pinned,snapshot().collections.mapTo(mutableSetOf()){it.id})
    }

    fun setFavouriteCollection(collectionId: String) {
        mutateCollections { state -> state.setFavourite(collectionId) to Unit }
    }

    fun createCollection(name: String): VaultCollection = mutateCollections { state ->
        val updated = state.create(name)
        updated to updated.collections.last()
    }

    fun renameCollection(collectionId: String, name: String) {
        mutateCollections { state -> state.rename(collectionId, name) to Unit }
    }

    /** Deletes organisation only. Underlying encrypted payloads and VaultItems are retained. */
    fun deleteCollection(collectionId: String) {
        mutateCollections { state -> state.deleteCollection(collectionId) to Unit }
    }

    fun addItemsToCollection(collectionId: String, itemIds: Collection<String>) {
        mutateCollections { state -> state.addItems(collectionId, itemIds) to Unit }
    }

    /** Removes organisation membership only. Underlying encrypted payloads and VaultItems are retained. */
    fun removeItemFromCollection(collectionId: String, itemId: String) {
        mutateCollections { state -> state.removeItem(collectionId, itemId) to Unit }
    }

    /**
     * Returns authenticated plaintext only in process memory for protected viewing.
     * Callers must discard the returned bytes when their viewer closes.
     */
    fun readForViewing(item: VaultItem, cancelled: () -> Boolean = { false }): ByteArray = currentComplete(item).let { payloads.decryptToBytes(
        StoredPayload(
            id = item.id,
            file = payloadFile(item),
            plaintextSize = item.plaintextSize,
            plaintextSha256 = item.plaintextSha256,
            nonce = item.payloadNonce,
        ),
        vaultKey,
        cancelled,
    ) }

    /** Read-only bounded transfer. Does not migrate video formats or modify Primary metadata. */
    internal fun readForHiddenCopy(id: String, maxBytes: Int, cancelled: () -> Boolean): Pair<VaultItem, ByteArray> {
        check(!cancelled()) { "Copy cancelled" }
        val item = items().single { it.id == id && it.state == VaultItemState.COMPLETE }
        val bytes = payloads.decryptToBoundedBytes(
            StoredPayload(item.id, payloadFile(item), item.plaintextSize, item.plaintextSha256, item.payloadNonce),
            vaultKey, maxBytes, cancelled,
        )
        try {
            check(!cancelled()) { "Copy cancelled" }
            check(MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(bytes), item.plaintextSha256)) { "Primary content verification failed" }
            return item to bytes
        }
        catch (failure: Throwable) { bytes.fill(0); throw failure }
    }

    /** Read-only Hidden transfer. Authentication and digest must finish at EOF before consumer publication. */
    internal fun <T> withHiddenCopySource(id:String,cancelled:()->Boolean,consume:(VaultItem,java.io.InputStream)->T):T =
        withOriginalSource(items().single {it.id==id && it.state==VaultItemState.COMPLETE},cancelled,consume)

    /** Bounded authenticated original for read-only foreground photo review. */
    internal fun <T> withPhotoReviewOriginal(id:String,maxBytes:Int,cancelled:()->Boolean,
        consume:(VaultItem,java.io.InputStream)->T):T {
        require(maxBytes in 1..16*1024*1024)
        check(!cancelled())
        val item=items().single {it.id==id && it.state==VaultItemState.COMPLETE}
        require(item.mimeType.startsWith("image/")&&item.plaintextSize in 1..maxBytes.toLong())
        return withOriginalSource(item,cancelled,consume)
    }

    internal fun <T> withBackupSource(id:String,cancelled:()->Boolean,consume:(VaultItem,java.io.InputStream)->T):T =
        withOriginalSource(backupSnapshot().items.single {it.id==id && it.state in setOf(VaultItemState.COMPLETE,VaultItemState.TRASHED)},cancelled,consume)

    private fun <T> withOriginalSource(item:VaultItem,cancelled:()->Boolean,consume:(VaultItem,java.io.InputStream)->T):T {
        val stored=StoredPayload(item.id,payloadFile(item),item.plaintextSize,item.plaintextSha256,item.payloadNonce)
        if(!ChunkedVaultVideoStore.isChunked(stored.file)) {
            // Explicit lightweight GCM avoids providers that buffer an entire legacy message.
            // Preliminary plaintext goes only to encrypted Hidden staging, never to a viewer/provider.
            val cipher=org.bouncycastle.crypto.modes.GCMBlockCipher(org.bouncycastle.crypto.engines.AESEngine())
            cipher.init(false,org.bouncycastle.crypto.params.AEADParameters(
                org.bouncycastle.crypto.params.KeyParameter(vaultKey),128,item.payloadNonce,item.id.encodeToByteArray()))
            return java.io.FileInputStream(stored.file).use {encrypted ->
                org.bouncycastle.crypto.io.CipherInputStream(encrypted,cipher,64*1024).use {plain ->
                    val digest=MessageDigest.getInstance("SHA-256");var size=0L;var verified=false
                    val guarded=object:java.io.InputStream(){
                        override fun read():Int {val one=ByteArray(1);return try{if(read(one,0,1)<0)-1 else one[0].toInt() and 255}finally{one.fill(0)}}
                        override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
                            check(!cancelled()) {"Copy cancelled"}
                            val count=plain.read(buffer,offset,length) // EOF performs and propagates GCM tag verification.
                            if(count>0){size+=count;check(size<=item.plaintextSize);digest.update(buffer,offset,count)}
                            if(count<0 && !verified){check(size==item.plaintextSize && MessageDigest.isEqual(digest.digest(),item.plaintextSha256)) {"Primary content verification failed"};verified=true}
                            check(!cancelled()) {"Copy cancelled"};return count
                        }
                    }
                    consume(item,guarded).also {check(verified) {"Primary source not fully authenticated"}}
                }
            }
        }
        return ChunkedVaultVideoStore.open(stored,vaultKey).use {reader ->
            val digest=MessageDigest.getInstance("SHA-256")
            var position=0L
            var verified=false
            val source=object:java.io.InputStream(){
                override fun read():Int {val one=ByteArray(1);return try {if(read(one,0,1)<0)-1 else one[0].toInt() and 255}finally{one.fill(0)}}
                override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
                    check(!cancelled()) {"Copy cancelled"}
                    val count=reader.readAt(position,buffer,offset,length)
                    if(count>0){digest.update(buffer,offset,count);position+=count}
                    if(count<0 && !verified){check(MessageDigest.isEqual(digest.digest(),item.plaintextSha256)) {"Primary content verification failed"};verified=true}
                    check(!cancelled()) {"Copy cancelled"};return count
                }
            }
            consume(item,source).also {check(verified) {"Primary source not fully authenticated"}}
        }
    }

    /** Restore receipt: authenticate the recorded destination and persist rename directories
     * before another vault may remove its source. No on-disk format change. */
    internal fun verifyTransferDestination(expected:VaultItem,cancelled:()->Boolean) = synchronized(METADATA_LOCK) {
        val current=items().single {it.id==expected.id && it.state==VaultItemState.COMPLETE}
        check(current.plaintextSize==expected.plaintextSize && MessageDigest.isEqual(current.plaintextSha256,expected.plaintextSha256)
            && MessageDigest.isEqual(current.payloadNonce,expected.payloadNonce) && current.vaultOnly==expected.vaultOnly)
        withHiddenCopySource(current.id,cancelled) {_,input ->
            val buffer=ByteArray(64*1024)
            try {while(input.read(buffer)>=0)check(!cancelled())}finally{buffer.fill(0)}
        }
        for(directory in listOf(File(root,"payloads"),root,context.filesDir)) {
            check(!cancelled())
            val fd=android.system.Os.open(directory.path,android.system.OsConstants.O_RDONLY,0)
            try {android.system.Os.fsync(fd)}finally{android.system.Os.close(fd)}
        }
        check(!cancelled())
    }

    fun prepareBrowserUpload(item: VaultItem, destination: File, cancelled: () -> Boolean) {
        val current = items().firstOrNull { it.id == item.id && it.state == VaultItemState.COMPLETE }
            ?: throw java.io.IOException("Vault item unavailable")
        payloads.decryptToVerifiedFile(
            StoredPayload(current.id, payloadFile(current), current.plaintextSize, current.plaintextSha256, current.payloadNonce),
            vaultKey, destination, 256L * 1024 * 1024, cancelled,
        )
    }

    fun readVideoForViewing(item: VaultItem, cancelled: () -> Boolean, progress: (Int) -> Unit): ByteArray = currentComplete(item).let {recorded ->
        if(VaultDocumentPolicy.isDocument(recorded.mimeType))return@let payloads.decryptToBoundedBytes(
            StoredPayload(recorded.id,payloadFile(recorded),recorded.plaintextSize,recorded.plaintextSha256,recorded.payloadNonce),
            vaultKey,VaultDocumentPolicy.maxBytes(recorded.mimeType).toInt(),cancelled).also {progress(100)}
        payloads.decryptWithProgress(
            StoredPayload(item.id, payloadFile(item), item.plaintextSize, item.plaintextSha256, item.payloadNonce),
            vaultKey, cancelled, progress,
        ) }

    /** Migrates legacy ciphertext in bounded memory, then serves authenticated chunks to Media3. */
    fun openVideoSession(item: VaultItem, allowed: () -> Boolean, cancelled: () -> Boolean): VaultVideoSession = synchronized(METADATA_LOCK) {
        val recorded = snapshot().items.singleOrNull { it.id == item.id && it.state == VaultItemState.COMPLETE }
            ?: error("Vault video unavailable")
        require(recorded.mimeType.startsWith("video/"))
        val stored = StoredPayload(recorded.id, payloadFile(recorded), recorded.plaintextSize,
            recorded.plaintextSha256, recorded.payloadNonce)
        payloads.migrateLegacyVideo(stored, vaultKey, cancelled)
        check(allowed()) { "Vault locked" }
        VaultVideoSession(stored, vaultKey, allowed)
    }

    fun readForEditingPreview(item: VaultItem, allowTrashed:Boolean=false, cancelled: () -> Boolean): ByteArray {
        val current=snapshot().items.singleOrNull {it.id==item.id && it.state==(if(allowTrashed)VaultItemState.TRASHED else VaultItemState.COMPLETE)} ?: error("Media unavailable")
        return payloads.decryptToBoundedBytes(StoredPayload(current.id,payloadFile(current),current.plaintextSize,current.plaintextSha256,current.payloadNonce),vaultKey,64*1024*1024,cancelled)
    }

    fun readForEditing(item: VaultItem, cancelled: () -> Boolean): ByteArray = currentComplete(item).let { payloads.decryptToBoundedBytes(
        StoredPayload(item.id, payloadFile(item), item.plaintextSize, item.plaintextSha256, item.payloadNonce),
        vaultKey, uk.co.traynor.privategallery.core.editor.PhotoRenderer.MAX_SOURCE_BYTES, cancelled,
    ) }

    fun markDeletePending(item: VaultItem) {
        replaceState(item.id, VaultItemState.DELETE_PENDING)
    }

    fun finishSourceDeletionRequest(item: VaultItem, approved: Boolean) {
        synchronized(METADATA_LOCK) {
            val current = snapshot()
            saveSnapshot(
                current.copy(items = current.items.map { recorded ->
                if (recorded.id == item.id && recorded.state == VaultItemState.DELETE_PENDING) {
                    recorded.copy(state = MoveDeletionState.finishRecordedState(recorded.state, approved))
                } else {
                    recorded
                }
                }),
            )
        }
    }

    /** Import does not delete the selected normal-gallery URI. */
    fun import(uri: Uri): ImportResult = importVerified(
        VaultImportSource(
            displayName = displayName(uri),
            mimeType = resolver.getType(uri) ?: "application/octet-stream",
            openStream = { checkNotNull(resolver.openInputStream(uri)) { "Selected media is unavailable" } },
            sourceReference = uri.toString(),
        ),
    )

    /** Derivative provenance is assigned against the encrypted parent record, below the UI. */
    fun importEditedCopy(parentId: String, bytes: ByteArray, remoteAi: Boolean, keepAiInVault: Boolean, cancelled: () -> Boolean): VaultItem {
        return importAiEditedCopy(parentId, bytes, if (remoteAi) uk.co.traynor.privategallery.core.editor.AiEditProvenance(uk.co.traynor.privategallery.core.editor.AiProcessing.CLOUD, "legacy-cloud", null) else null, keepAiInVault, cancelled=cancelled)
    }

    fun importAiEditedCopy(parentId: String, bytes: ByteArray, ai: uk.co.traynor.privategallery.core.editor.AiEditProvenance?, keepAiInVault: Boolean, publishIfAllowed: ((() -> Unit) -> Unit) = {it()}, recoveryReference:String?=null, cancelled: () -> Boolean): VaultItem {
        val parent = snapshot().items.single { it.id == parentId && it.state == VaultItemState.COMPLETE }
        require(parent.mimeType.startsWith("image/"))
        val source = VaultImportSource(
            displayName = "edited-photo.png", mimeType = "image/png", openStream = { java.io.ByteArrayInputStream(bytes) },
            capturedAtEpochMillis = presentation.decorate(listOf(parent)).single().capturedAtEpochMillis,
            sourceReference = recoveryReference ?: ("editedFrom:$parentId" + (ai?.let { "|ai:${it.providerId}|model:${it.modelId.orEmpty()}" } ?: "")), createDistinctCopy = true, isCancelled = cancelled, publishIfAllowed={commit ->
                synchronized(METADATA_LOCK){currentComplete(parent);publishIfAllowed {currentComplete(parent);commit()}}
            },
            origin = when {
                ai?.processing == uk.co.traynor.privategallery.core.editor.AiProcessing.ON_DEVICE -> MediaOrigin.LOCAL_AI_EDIT
                ai != null -> MediaOrigin.REMOTE_AI_EDIT
                parent.origin in setOf(MediaOrigin.REMOTE_AI_EDIT, MediaOrigin.LOCAL_AI_EDIT) -> parent.origin
                else -> MediaOrigin.LOCAL_EDIT
            },
            vaultOnly = VaultEgressPolicy.derivativeRestricted(parent, ai != null, keepAiInVault),
        )
        return (VaultImportCoordinator(this).acquire(source) as ImportResult.Imported).item
    }

    /** A new synthetic image has no parent; egress policy is committed with encrypted metadata. */
    fun importAiGeneratedImage(bytes: ByteArray, modelId: String, keepAiInVault: Boolean, publishIfAllowed: ((() -> Unit) -> Unit) = {it()}, cancelled: () -> Boolean): VaultItem {
        require(bytes.size in 1024..(32 * 1024 * 1024) && modelId.matches(Regex("[a-z0-9/.:\\-]{1,160}")))
        val source = VaultImportSource("generated-image.png", "image/png", { java.io.ByteArrayInputStream(bytes) },
            sourceReference = "ai:replicate|model:$modelId", origin = MediaOrigin.REMOTE_AI_GENERATED,
            vaultOnly = keepAiInVault, createDistinctCopy = true, isCancelled = cancelled, publishIfAllowed=publishIfAllowed)
        return (VaultImportCoordinator(this).acquire(source) as ImportResult.Imported).item
    }

    override fun importVerified(source: VaultImportSource): ImportResult {
        synchronized(METADATA_LOCK) {
            val current = snapshot()
            if (!File(root, "vault-index.enc").exists()) {
                publish { source.publishIfAllowed { check(!source.isCancelled()); saveSnapshot(current) } }
            }
        }
        val id = UUID.randomUUID().toString()
        val captured=source.capturedAtEpochMillis ?: source.sourceReference?.let {reference->
            runCatching {uk.co.traynor.privategallery.core.gallery.MediaCaptureDate.read(context,Uri.parse(reference),source.mimeType)}.getOrNull()
        }
        val prefix = ByteArrayOutputStream(64)
        val stored = source.openStream().use { input ->
            val bounded=if(VaultDocumentPolicy.isDocument(source.mimeType)) VaultDocumentPolicy.validatingStream(source.mimeType,input) {source.isCancelled() || !authorized()} else input
            bounded.use {validated -> payloads.writeAndVerify(id, PrefixCapturingInputStream(validated, prefix), vaultKey,
                chunkedVideo = source.mimeType.startsWith("video/"))}
        }
        val item = VaultItem(
            id = id,
            mimeType = VaultMimePolicy.effectiveType(source.mimeType, source.displayName, prefix.toByteArray()),
            displayName = source.displayName,
            importedAtEpochMillis = source.capturedAtEpochMillis ?: System.currentTimeMillis(),
            plaintextSize = stored.plaintextSize,
            plaintextSha256 = stored.plaintextSha256,
            payloadNonce = stored.nonce,
            state = VaultItemState.COMPLETE,
            sourceUri = source.sourceReference,
            origin = source.origin, vaultOnly = source.vaultOnly,
        )
        synchronized(METADATA_LOCK) {
            val current = snapshot()
            current.items.firstOrNull { !source.createDistinctCopy && it.state != VaultItemState.TRASHED && it.plaintextSha256.contentEquals(stored.plaintextSha256) }?.let { duplicate ->
                stored.file.delete()
                return ImportResult.Duplicate(duplicate)
            }
            try {
                if (source.isCancelled()) throw java.io.IOException("Vault acquisition cancelled")
                source.publishIfAllowed {
                    if (source.isCancelled()) throw java.io.IOException("Vault acquisition cancelled")
                    presentation.record(item.id,System.currentTimeMillis(),captured,current.items.mapTo(hashSetOf()){it.id})
                    saveSnapshot(current.copy(items = current.items + item))
                }
            } catch (failure: Throwable) {
                stored.file.delete()
                throw failure
            }
        }
        return ImportResult.Imported(presentation.decorate(listOf(item)).single())
    }

    /** Captures only bytes already streaming into encrypted staging; no plaintext file exists. */
    private class PrefixCapturingInputStream(delegate: InputStream, private val prefix: ByteArrayOutputStream) : FilterInputStream(delegate) {
        override fun read(): Int = super.read().also { value -> if (value >= 0 && prefix.size() < 64) prefix.write(value) }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = super.read(buffer, offset, length).also { count ->
            if (count > 0 && prefix.size() < 64) prefix.write(buffer, offset, minOf(count, 64 - prefix.size()))
        }
    }

    /**
     * Decrypts directly into a pending MediaStore entry, verifies that entry,
     * and only then publishes it. The encrypted vault item is retained.
     */
    /** Authoritative encrypted metadata is resolved here; callers cannot pass an unrestricted copy. */
    fun requireEgress(itemId: String, action: VaultEgress): VaultItem {
        val recorded = snapshot().items.singleOrNull { it.id == itemId } ?: error("Unknown Vault item")
        check(recorded.state != VaultItemState.TRASHED) { "Item is in Recently Deleted" }
        VaultEgressPolicy.requireAllowed(recorded, action)
        return recorded
    }

    fun restore(item: VaultItem, cancelled: () -> Boolean = { false }, publishIfAllowed: ((() -> Unit) -> Unit) = { it() }): Uri =
        restoreAllowed(requireEgress(item.id, VaultEgress.RESTORE), cancelled, publishIfAllowed)

    private fun restoreAllowed(item: VaultItem, cancelled: () -> Boolean, publishIfAllowed: ((() -> Unit) -> Unit)): Uri {
        fun checkActive() { if (cancelled()) throw java.io.IOException("Restore cancelled") }
        checkActive()
        val collection = if(VaultDocumentPolicy.isDocument(item.mimeType)) {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
        } else if (item.mimeType.startsWith("video/")) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                put(MediaStore.MediaColumns.RELATIVE_PATH, if(VaultDocumentPolicy.isDocument(item.mimeType)) "Download/Private Gallery" else if (item.mimeType.startsWith("video/")) "Movies" else "Pictures")
            }
        }
        val destination = checkNotNull(resolver.insert(collection, values)) { "Unable to create restored media" }
        try {
            checkActive()
            resolver.openOutputStream(destination, "w")?.use { output ->
                val guarded = object : java.io.FilterOutputStream(output) {
                    override fun write(b: Int) { checkActive(); out.write(b) }
                    override fun write(b: ByteArray, off: Int, len: Int) { checkActive(); out.write(b, off, len) }
                }
                val stored = StoredPayload(item.id, payloadFile(item), item.plaintextSize, item.plaintextSha256, item.payloadNonce)
                if (ChunkedVaultVideoStore.isChunked(stored.file)) {
                    val digest = MessageDigest.getInstance("SHA-256")
                    ChunkedVaultVideoStore.open(stored, vaultKey).use { reader ->
                        val buffer = ByteArray(64 * 1024)
                        var position = 0L
                        try {
                            while (position < reader.size) {
                                checkActive()
                                val count = reader.readAt(position, buffer, 0, buffer.size)
                                check(count > 0)
                                digest.update(buffer, 0, count)
                                guarded.write(buffer, 0, count)
                                position += count
                            }
                        } finally { buffer.fill(0) }
                    }
                    check(digest.digest().contentEquals(item.plaintextSha256)) { "Restored video verification failed" }
                } else FileInputStream(payloadFile(item)).use { encrypted ->
                    VaultCipher.decrypt(encrypted, guarded, vaultKey, item.id.encodeToByteArray(), EncryptionHeader(item.payloadNonce))
                }
            } ?: error("Unable to write restored media")
            checkActive()
            check(verifyMediaStore(destination, item)) { "Restored media verification failed" }
            publishIfAllowed {
                checkActive()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    resolver.update(destination, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                }
            }
            return destination
        } catch (failure: Throwable) {
            resolver.delete(destination, null, null)
            throw failure
        }
    }

    /** The vault is removed only after [restore] has returned a verified URI. */
    fun restoreAndRemove(item: VaultItem, cancelled: () -> Boolean = { false }, publishIfAllowed: ((() -> Unit) -> Unit) = { it() }): Uri =
        restore(item, cancelled, publishIfAllowed).also {
            if (!cancelled()) deleteFromVault(item)
        }

    fun deleteFromVault(item: VaultItem) {
        synchronized(METADATA_LOCK) {
            val current = snapshot()
            val actual=current.items.singleOrNull {it.id==item.id} ?: error("Media unavailable")
            check(MessageDigest.isEqual(actual.payloadNonce,item.payloadNonce) && MessageDigest.isEqual(actual.plaintextSha256,item.plaintextSha256))
            var retired:File?=null
            publish {retired=payloads.retireForDeletion(item.id)}
            try {
                saveSnapshot(VaultCollectionsState(current).removeVaultItem(item.id).asSnapshot())
            } catch (failure: Throwable) {
                payloads.restoreRetiredPayload(item.id)
                throw failure
            }
            publish {
                check(!checkNotNull(retired).exists() || checkNotNull(retired).delete()) { "Encrypted cleanup pending" }
            }
            presentation.retainMedia(current.items.filter {it.id != item.id}.mapTo(hashSetOf()) {it.id})
            uk.co.traynor.privategallery.core.media.EncryptedPreviewCache(File(root, "previews")).remove(item.id)
        }
    }

    /** Removes interrupted ciphertext only; source gallery media is untouched. */
    fun reconcile() = reconcileAt(System.currentTimeMillis())

    internal fun reconcileAt(expiryCutoff:Long,beforeExpiry:(List<String>)->Unit={}) {
        check(authorized()) {"Vault operation revoked"}
        payloads.reconcileInterruptedWrites()
        synchronized(METADATA_LOCK) {
            val current = snapshot()
            payloads.reconcileVideoMigrations(current.items, vaultKey)
            payloads.reconcileInterruptedDeletes(current.items.mapTo(mutableSetOf()) { it.id })
            if (current.items.any { it.state == VaultItemState.DELETE_PENDING }) {
                saveSnapshot(
                    current.copy(items = current.items.map {
                        if (it.state == VaultItemState.DELETE_PENDING) it.copy(state = VaultItemState.COMPLETE) else it
                    }),
                )
            }
            val retained=snapshot().items.mapTo(hashSetOf()) {it.id}
            presentation.retainMedia(retained)
            publish {uk.co.traynor.privategallery.core.media.EncryptedPreviewCache(File(root,"previews")).retain(retained)}
            expireRecentlyDeleted(expiryCutoff,beforeExpiry)
        }
    }

    private fun replaceState(id: String, state: VaultItemState) {
        synchronized(METADATA_LOCK) {
            val current = snapshot()
            saveSnapshot(current.copy(items = current.items.map { if (it.id == id) it.copy(state = state) else it }))
        }
    }

    private fun snapshot(): VaultIndexSnapshot {check(authorized()) {"Vault operation revoked"};return index.loadSnapshot(vaultKey)}

    // Presentation metadata must never become the first file in an unindexed vault.
    // snapshot() authenticates the current index or verifies an empty, accessible root.
    private fun ensurePresentationIndex() {
        val current = snapshot()
        if (!File(root, "vault-index.enc").exists()) saveSnapshot(current)
    }

    private fun saveSnapshot(snapshot: VaultIndexSnapshot) = publish { index.saveSnapshot(snapshot, vaultKey) }

    private fun <T> mutateCollections(block: (VaultCollectionsState) -> Pair<VaultCollectionsState, T>): T = synchronized(METADATA_LOCK) {
        val (updated, value) = block(VaultCollectionsState(snapshot()))
        saveSnapshot(updated.asSnapshot())
        value
    }

    private fun verifyMediaStore(uri: Uri, item: VaultItem): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        resolver.openInputStream(uri)?.use { input ->
            DigestInputStream(input, digest).use { digesting ->
                val buffer = ByteArray(DEFAULT_BUFFER)
                while (true) {
                    val read = digesting.read(buffer)
                    if (read < 0) break
                    count += read
                }
            }
        } ?: return false
        return count == item.plaintextSize && digest.digest().contentEquals(item.plaintextSha256)
    }

    private fun currentComplete(expected:VaultItem):VaultItem = synchronized(METADATA_LOCK) {
        val actual=snapshot().items.singleOrNull {it.id==expected.id && it.state==VaultItemState.COMPLETE} ?: error("Media unavailable")
        check(MessageDigest.isEqual(actual.payloadNonce,expected.payloadNonce) && MessageDigest.isEqual(actual.plaintextSha256,expected.plaintextSha256))
        actual
    }
    private fun payloadFile(item: VaultItem): File = File(File(root, "payloads"), item.id + ".vault")

    private fun displayName(uri: Uri): String =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: ("media-" + System.currentTimeMillis())

    companion object {
        private const val DEFAULT_BUFFER = 64 * 1024
        private val METADATA_LOCK = uk.co.traynor.privategallery.core.security.PrimaryVaultSetupGuard.storageLock
        /** Fresh installation only. No existing Vault or configured device key is overwritten. */
        fun restoreBackup(context: Context, input: InputStream, recoveryKey: CharArray, newPin: CharArray,
                          keys: PinVaultKeyStore, recoveryKeys: RecoveryVaultKeyStore): ByteArray = synchronized(METADATA_LOCK) {
            require(newPin.size >= 6 && newPin.all(Char::isDigit)) { "Choose a PIN of at least six digits" }
            val root = File(context.filesDir, "vault")
            val stage = File(context.filesDir, "vault-restore-staging")
            check(!keys.hasEnvelopeMaterial) { "Vault credentials already exist or require recovery" }
            if (stage.exists()) check(stage.deleteRecursively()) { "Unable to clear interrupted restore" }
            var installed = false
            var pinInstalled = false
            var recoveryInstalled = false
            try {
                val restored = VaultBackupArchive.read(input, stage, recoveryKey)
                try {
                    if (root.exists()) {
                        // A process may have stopped after the ciphertext directory was renamed,
                        // before its device key envelopes were saved. Only the same authenticated
                        // archive can finish that transaction; never overwrite existing ciphertext.
                        check(matchesExistingBackup(root, stage)) { "Existing Vault differs from selected backup" }
                        stage.deleteRecursively()
                    } else {
                        check(stage.renameTo(root)) { "Unable to install restored Vault" }
                        installed = true
                    }
                    if (recoveryKeys.isConfigured) {
                        val existing = recoveryKeys.exportEnvelope()
                        check(MessageDigest.isEqual(existing.salt, restored.recoveryEnvelope.salt) &&
                            MessageDigest.isEqual(existing.nonce, restored.recoveryEnvelope.nonce) &&
                            MessageDigest.isEqual(existing.ciphertext, restored.recoveryEnvelope.ciphertext)) {
                            "Existing recovery envelope differs from selected backup"
                        }
                    } else {
                        recoveryKeys.installForRestoredVault(restored.recoveryEnvelope)
                        recoveryInstalled = true
                    }
                    keys.installPinForRestoredVault(newPin, restored.key)
                    pinInstalled = true
                    return@synchronized restored.key.copyOf()
                } finally { restored.key.fill(0) }
            } catch (failure: Throwable) {
                var rolledBack = true
                if (pinInstalled) runCatching { keys.clearFailedRestore() }.onFailure {
                    rolledBack = false
                    failure.addSuppressed(it)
                }
                if (recoveryInstalled) runCatching { recoveryKeys.clearFailedRestore() }.onFailure {
                    rolledBack = false
                    failure.addSuppressed(it)
                }
                if (installed && rolledBack) root.deleteRecursively()
                stage.deleteRecursively()
                throw failure
            } finally { newPin.fill('\u0000'); recoveryKey.fill('\u0000') }
        }

        private fun matchesExistingBackup(existing: File, staged: File): Boolean {
            fun digest(file: File): ByteArray = MessageDigest.getInstance("SHA-256").let { hash ->
                FileInputStream(file).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        hash.update(buffer, 0, count)
                    }
                }
                hash.digest()
            }
            fun files(root: File): Map<String, File> = buildMap {
                File(root, "vault-index.enc").takeIf { it.isFile }?.let { put("vault-index.enc", it) }
                File(root, "payloads").listFiles()?.filter { it.isFile && it.name.endsWith(".vault") }
                    ?.forEach { put("payloads/${it.name}", it) }
            }
            val current = files(existing)
            val incoming = files(staged)
            if (current.keys != incoming.keys || "vault-index.enc" !in current) return false
            return current.all { (name, file) ->
                val candidate = checkNotNull(incoming[name])
                file.length() == candidate.length() &&
                    MessageDigest.isEqual(digest(file), digest(candidate))
            }
        }
    }
}
