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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenRepository
import uk.co.traynor.privategallery.core.hidden.HiddenSession

/** Deliberately excluded from normal instrumented tests. Run only on an
 * isolated model-equipped debug derivative of exact reviewed source. */
@RunWith(AndroidJUnit4::class)
class PhotoIndexQualifiedEnrollmentJourneyTest {
    @Test fun realHiddenControllerCreateReuseClearAndLock()=runBlocking {
        assertTrue("Only the disposable debug diagnostic may run this fixture",BuildConfig.DEBUG)
        assertTrue("Exact diagnostic gate edit required",PhotoIndexQualification.ready())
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
}
