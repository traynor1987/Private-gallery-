package uk.co.traynor.privategallery.core.photointelligence

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenRepository
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess
import uk.co.traynor.privategallery.core.security.PinVaultKeyStore
import uk.co.traynor.privategallery.core.vault.AndroidVaultRepository
import uk.co.traynor.privategallery.core.vault.ImportResult
import uk.co.traynor.privategallery.core.vault.VaultImportSource

/** Normal model-equipped qualification of the actual protected gate.
 * All media, roots and authority are disposable synthetic fixtures. */
@RunWith(AndroidJUnit4::class)
class PhotoIndexQualifiedEnrollmentJourneyTest {
    @Test fun realHiddenControllerCreateReuseClearAndLock()=runBlocking {
        assertTrue("Exact protected product gate must be enabled",PhotoIndexQualification.ready())
        assertFalse("Device persistence remains disabled",PhotoDeviceIndexQualification.ready())
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val id=UUID.randomUUID().toString()
        val root=File(base.noBackupFilesDir,"qualified-index-journey-$id")
        val preferences=mutableSetOf<String>()
        val context=object:ContextWrapper(base){
            override fun getFilesDir()=File(root,"primary").apply{mkdirs()}
            override fun getNoBackupFilesDir()=File(root,"hidden").apply{mkdirs()}
            override fun getPackageName()="${base.packageName}.qualified.index.$id"
            override fun getSharedPreferences(name:String,mode:Int):android.content.SharedPreferences{
                val scoped="qualified-index-$id-$name";preferences+=scoped
                return base.getSharedPreferences(scoped,mode)
            }
        }
        val hidden=HiddenSession(android.os.SystemClock::elapsedRealtime)
        assertTrue(hidden.complete(hidden.beginAuthentication(),ByteArray(32){7}))
        val epoch=hidden.authority()
        val authority={hidden.isAuthorityCurrent(epoch)}
        val repository=HiddenRepository(context,hidden)
        val bitmap=Bitmap.createBitmap(96,64,Bitmap.Config.ARGB_8888)
        val bytes=try{
            bitmap.eraseColor(Color.BLUE)
            ByteArrayOutputStream().use{out->assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray()}
        }finally{bitmap.eraseColor(Color.BLACK);bitmap.recycle()}
        val witnessRoot=File(context.noBackupFilesDir,"evidence-state")
        val keys=AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space.HIDDEN,witnessRoot.canonicalPath,java.util.function.BooleanSupplier{authority()})
        val catalogue=File(witnessRoot,"photo-index-durable-v1-hidden/metadata-00000000-0000-4000-8000-000000107032.enc")
        fun digest(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
        fun originals()=File(context.noBackupFilesDir,"hidden-media-v1").walkTopDown().filter{it.isFile}
            .associate{it.name to digest(it)}
        val factory={EvidenceAccess.hidden(context,hidden,authority)}
        val scoped=PhotoIndexEnrollment.scopedFactory(PhotoReviewPolicy.Source.HIDDEN,factory)
        try{
            val item=bytes.inputStream().use{repository.importMedia("synthetic.png","image/png",it)}
            val originalHashes=originals()
            val source=PhotoVaultScanSource.hidden(repository,authority)
            assertTrue(runCatching{PhotoIndexEnrollment.open(scoped,PhotoIndexMode.REUSE_EXISTING,authority).use{}}.isFailure)
            assertTrue(keys.markers().isEmpty());assertFalse(catalogue.exists())
            suspend fun runReview(mode:PhotoIndexMode,lock:Boolean=false):PhotoReviewPolicy.Match=coroutineScope{
                PhotoVaultReviewController(context,this,source,authority,{false},{true},"a photo of a blue square",mode,factory).use{controller->
                    val terminal=withTimeout(90_000){controller.state.first{
                        it is PhotoVaultReviewController.State.Failed||it==PhotoVaultReviewController.State.Closed||
                            it is PhotoVaultReviewController.State.Review&&it.presentation.scanEnded
                    }}
                    assertTrue("Qualified indexed scan must finish as REVIEW",terminal is PhotoVaultReviewController.State.Review)
                    val presentation=(terminal as PhotoVaultReviewController.State.Review).presentation
                    assertEquals(1,presentation.scanned);assertEquals(0,presentation.skipped)
                    assertTrue(presentation.scanEnded&&presentation.allSourcesExhausted)
                    val match=presentation.matches.single()
                    assertEquals(PhotoReviewPolicy.Source.HIDDEN,match.item().source())
                    assertEquals(item.id,match.item().id())
                    val preview=controller.protectedPreview(match.item())
                    try{assertEquals(Color.BLUE,preview.getPixel(30,30))}
                    finally{preview.eraseColor(Color.BLACK);preview.recycle()}
                    assertTrue(runCatching{controller.stagePrimaryMove(setOf(match.item()))}.isFailure)
                    if(lock){
                        hidden.lock()
                        assertTrue(hidden.complete(hidden.beginAuthentication(),ByteArray(32){7}))
                        assertFalse(authority())
                        withTimeout(10_000){controller.state.first{it==PhotoVaultReviewController.State.Closed}}
                        assertFalse(controller.authorityCurrent())
                        assertTrue(runCatching{controller.protectedPreview(match.item())}.isFailure)
                    }
                    match
                }
            }
            runReview(PhotoIndexMode.SESSION_ONLY)
            assertTrue(keys.markers().isEmpty());assertFalse(catalogue.exists())
            assertEquals(originalHashes,originals())
            val first=runReview(PhotoIndexMode.CREATE_NEW)
            assertTrue(catalogue.isFile)
            val initialHash=digest(catalogue)
            val initialMarkers=keys.markers()
            assertEquals(1,initialMarkers.size)
            assertTrue(runCatching{PhotoIndexEnrollment.open(scoped,PhotoIndexMode.CREATE_NEW,authority).use{}}.isFailure)
            assertEquals(initialHash,digest(catalogue));assertEquals(initialMarkers,keys.markers())
            PhotoIndexEnrollment.open(scoped,PhotoIndexMode.REUSE_EXISTING,authority).use{enrolled->
                assertTrue(enrolled.current())
                val row=enrolled.index.source.snapshot().rows.single()
                val binding=enrolled.index.binding(row)
                assertEquals(1L,binding.generation())
                enrolled.index.lookup(binding).use{record->
                    assertNotNull(record);assertEquals(first.sensitiveScore(),checkNotNull(record).sensitiveScore(),0.0)
                }
                // A live generation ticket excludes concurrent enrollment or clear.
                assertTrue(runCatching{PhotoIndexEnrollment.clear(scoped,authority)}.isFailure)
            }
            val reused=runReview(PhotoIndexMode.REUSE_EXISTING)
            assertEquals(first.sensitiveScore(),reused.sensitiveScore(),0.0)
            assertEquals(first.semanticScore(),reused.semanticScore(),0.0)
            assertEquals(initialHash,digest(catalogue));assertEquals(initialMarkers,keys.markers())
            PhotoIndexEnrollment.clear(scoped,authority)
            assertNotEquals(initialHash,digest(catalogue));assertNotEquals(initialMarkers,keys.markers())
            assertEquals(1,keys.markers().size)
            PhotoIndexEnrollment.open(scoped,PhotoIndexMode.REUSE_EXISTING,authority).use{enrolled->
                val row=enrolled.index.source.snapshot().rows.single()
                val binding=enrolled.index.binding(row)
                assertEquals(2L,binding.generation())
                assertNull(enrolled.index.lookup(binding))
            }
            assertEquals(originalHashes,originals())
            runReview(PhotoIndexMode.REUSE_EXISTING,lock=true)
            assertEquals(originalHashes,originals())
            val reopened=HiddenRepository(context,hidden)
            reopened.verify(item.id);assertEquals(item.id,reopened.items().single().id)
        }finally{
            // Scoped synthetic root only, under a fresh fixture authority.
            if(!hidden.isUnlocked())hidden.complete(hidden.beginAuthentication(),ByteArray(32){7})
            val cleanupEpoch=hidden.authority()
            runCatching{
                val cleanup=AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space.HIDDEN,witnessRoot.canonicalPath,
                    java.util.function.BooleanSupplier{hidden.isAuthorityCurrent(cleanupEpoch)})
                cleanup.markers().forEach{cleanup.delete(it)}
            }
            bytes.fill(0);hidden.lock()
            preferences.forEach{base.getSharedPreferences(it,Context.MODE_PRIVATE).edit().clear().commit()}
            root.deleteRecursively()
        }
    }

    @Test fun realPrimaryControllerCreateReuseClearAndRevoke()=runBlocking {
        assertTrue(PhotoIndexQualification.ready())
        assertFalse(PhotoDeviceIndexQualification.ready())
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val id=UUID.randomUUID().toString()
        val root=File(base.noBackupFilesDir,"primary-index-journey-$id")
        val preferences=mutableSetOf<String>()
        val context=object:ContextWrapper(base){
            override fun getFilesDir()=File(root,"primary").apply{mkdirs()}
            override fun getNoBackupFilesDir()=File(root,"hidden").apply{mkdirs()}
            override fun getPackageName()="${base.packageName}.qualified.primary.index.$id"
            override fun getSharedPreferences(name:String,mode:Int):android.content.SharedPreferences{
                val scoped="qualified-primary-index-$id-$name";preferences+=scoped
                return base.getSharedPreferences(scoped,mode)
            }
        }
        val hidden=HiddenSession(android.os.SystemClock::elapsedRealtime)
        assertTrue(hidden.complete(hidden.beginAuthentication(),ByteArray(32){7}))
        val epoch=hidden.authority()
        val hiddenCurrent={hidden.isAuthorityCurrent(epoch)}
        val primaryCurrent=AtomicBoolean(true)
        val key=PinVaultKeyStore(context).create("123456".toCharArray())
        val bitmap=Bitmap.createBitmap(96,64,Bitmap.Config.ARGB_8888)
        val bytes=try{
            bitmap.eraseColor(Color.BLUE)
            ByteArrayOutputStream().use{out->assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray()}
        }finally{bitmap.eraseColor(Color.BLACK);bitmap.recycle()}
        val witnessRoot=File(context.filesDir,"evidence-state")
        val keys=AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space.PRIMARY,witnessRoot.canonicalPath,
            java.util.function.BooleanSupplier{hiddenCurrent()&&primaryCurrent.get()})
        val catalogue=File(witnessRoot,"photo-index-durable-v1-primary/metadata-00000000-0000-4000-8000-000000107031.enc")
        fun digest(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
        try{
            val primary=AndroidVaultRepository(context,key)
            val item=(primary.importVerified(VaultImportSource("primary.png","image/png",{bytes.inputStream()})) as ImportResult.Imported).item
            val payload=File(context.filesDir,"vault/payloads/${item.id}.vault")
            val originalHash=digest(payload)
            PrimaryCopyAccess(context,hidden).use{access->
                access.authenticate("123456".toCharArray())
                val identity=Any()
                val gate=Any()
                val live={hiddenCurrent()&&primaryCurrent.get()&&access.isPhotoReviewAuthorized()}
                val factory={EvidenceAccess.primary(context,identity,{identity},live,{key.copyOf()},gate)}
                val scoped=PhotoIndexEnrollment.scopedFactory(PhotoReviewPolicy.Source.PRIMARY,factory)
                val source=PhotoVaultScanSource.primary(access,hiddenCurrent,primaryCurrent::get)
                assertTrue(runCatching{PhotoIndexEnrollment.open(scoped,PhotoIndexMode.REUSE_EXISTING,live).use{}}.isFailure)
                assertTrue(keys.markers().isEmpty());assertFalse(catalogue.exists())
                suspend fun runReview(mode:PhotoIndexMode,revoke:Boolean=false):PhotoReviewPolicy.Match=coroutineScope{
                    PhotoVaultReviewController(context,this,source,hiddenCurrent,primaryCurrent::get,{true},"a photo of a blue square",mode,factory).use{controller->
                        val terminal=withTimeout(90_000){controller.state.first{
                            it is PhotoVaultReviewController.State.Failed||it==PhotoVaultReviewController.State.Closed||
                                it is PhotoVaultReviewController.State.Review&&it.presentation.scanEnded
                        }}
                        assertTrue("Primary indexed scan must finish as REVIEW",terminal is PhotoVaultReviewController.State.Review)
                        val presentation=(terminal as PhotoVaultReviewController.State.Review).presentation
                        assertEquals(1,presentation.scanned);assertEquals(0,presentation.skipped)
                        assertTrue(presentation.scanEnded&&presentation.allSourcesExhausted)
                        val match=presentation.matches.single()
                        assertEquals(PhotoReviewPolicy.Source.PRIMARY,match.item().source())
                        assertEquals(item.id,match.item().id())
                        val preview=controller.protectedPreview(match.item())
                        try{assertEquals(Color.BLUE,preview.getPixel(30,30))}
                        finally{preview.eraseColor(Color.BLACK);preview.recycle()}
                        if(revoke){
                            primaryCurrent.set(false)
                            withTimeout(10_000){controller.state.first{it==PhotoVaultReviewController.State.Closed}}
                            assertFalse(controller.authorityCurrent())
                            assertTrue(runCatching{controller.protectedPreview(match.item())}.isFailure)
                            assertTrue(runCatching{controller.stagePrimaryMove(setOf(match.item()))}.isFailure)
                        }
                        match
                    }
                }
                val first=runReview(PhotoIndexMode.CREATE_NEW)
                assertTrue(catalogue.isFile)
                val initialHash=digest(catalogue)
                val markers=keys.markers()
                assertEquals(1,markers.size)
                assertTrue(runCatching{PhotoIndexEnrollment.open(scoped,PhotoIndexMode.CREATE_NEW,live).use{}}.isFailure)
                val reused=runReview(PhotoIndexMode.REUSE_EXISTING)
                assertEquals(first.sensitiveScore(),reused.sensitiveScore(),0.0)
                assertEquals(first.semanticScore(),reused.semanticScore(),0.0)
                assertEquals(initialHash,digest(catalogue));assertEquals(markers,keys.markers())
                assertFalse(File(context.noBackupFilesDir,"evidence-state/photo-index-durable-v1-hidden").exists())
                PhotoIndexEnrollment.clear(scoped,live)
                assertNotEquals(initialHash,digest(catalogue));assertNotEquals(markers,keys.markers())
                PhotoIndexEnrollment.open(scoped,PhotoIndexMode.REUSE_EXISTING,live).use{enrolled->
                    val row=enrolled.index.source.snapshot().rows.single()
                    val binding=enrolled.index.binding(row)
                    assertEquals(2L,binding.generation())
                    assertNull(enrolled.index.lookup(binding))
                }
                // A corrupted catalogue cannot be overwritten or reused by either enrollment mode.
                val intact=catalogue.readBytes()
                val changed=intact.clone()
                try {
                    changed[changed.lastIndex]=(changed.last().toInt() xor 1).toByte()
                    catalogue.writeBytes(changed)
                    val corruptHash=digest(catalogue)
                    for(mode in listOf(PhotoIndexMode.CREATE_NEW,PhotoIndexMode.REUSE_EXISTING))
                        assertTrue(runCatching{PhotoIndexEnrollment.open(scoped,mode,live).use{}}.isFailure)
                    assertEquals(corruptHash,digest(catalogue))
                }finally{catalogue.writeBytes(intact);intact.fill(0);changed.fill(0)}
                runReview(PhotoIndexMode.REUSE_EXISTING,revoke=true)
                assertEquals(originalHash,digest(payload))
                assertEquals(item.id,primary.items().single().id)
                assertTrue(HiddenRepository(context,hidden).items().isEmpty())
            }
        }finally{
            // Fresh synthetic cleanup authority only; do not revive the revoked review.
            runCatching{
                val cleanup=AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space.PRIMARY,witnessRoot.canonicalPath,
                    java.util.function.BooleanSupplier{hiddenCurrent()})
                cleanup.markers().forEach{cleanup.delete(it)}
            }
            key.fill(0);bytes.fill(0);hidden.lock()
            preferences.forEach{base.getSharedPreferences(it,Context.MODE_PRIVATE).edit().clear().commit()}
            root.deleteRecursively()
        }
    }
}
