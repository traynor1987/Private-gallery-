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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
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

/** Exact synthetic encrypted originals; no user data or real device media. */
@RunWith(AndroidJUnit4::class)
class PhotoVaultScanSourceTest {
    private fun fixture(block:(Context,File,HiddenSession,HiddenSession.Authority,ByteArray)->Unit){
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val id=UUID.randomUUID().toString()
        val root=File(base.noBackupFilesDir,"photo-vault-synthetic-$id").apply{mkdirs()}
        val preferences=mutableSetOf<String>()
        val context=object:ContextWrapper(base){
            override fun getFilesDir()=File(root,"primary").apply{mkdirs()}
            override fun getNoBackupFilesDir()=File(root,"hidden").apply{mkdirs()}
            override fun getPackageName()="${base.packageName}.photo.vault.$id"
            override fun getSharedPreferences(name:String,mode:Int):android.content.SharedPreferences{
                val scoped="photo-vault-$id-$name";preferences+=scoped
                return base.getSharedPreferences(scoped,mode)
            }
        }
        val session=HiddenSession(android.os.SystemClock::elapsedRealtime)
        assertTrue(session.complete(session.beginAuthentication(),ByteArray(32){7}))
        val auth=session.authority()
        val bitmap=Bitmap.createBitmap(96,64,Bitmap.Config.ARGB_8888)
        val bytes=try{
            bitmap.eraseColor(Color.BLUE)
            ByteArrayOutputStream().use{out->assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray()}
        }finally{bitmap.eraseColor(Color.BLACK);bitmap.recycle()}
        try{block(context,root,session,auth,bytes)}
        finally{
            bytes.fill(0);session.lock()
            preferences.forEach{base.getSharedPreferences(it,Context.MODE_PRIVATE).edit().clear().commit()}
            root.deleteRecursively()
        }
    }
    private fun hashes(root:File)=root.walkTopDown().filter{it.isFile}.associate{
        it.relativeTo(root).path to MessageDigest.getInstance("SHA-256").digest(it.readBytes()).toList()
    }

    @Test fun hiddenOriginalIsReadOnlyAndOldEpochCannotReviewAfterUnlock()=fixture{context,root,hidden,auth,bytes->
        val repository=HiddenRepository(context,hidden)
        val item=bytes.inputStream().use{repository.importMedia("synthetic.png","image/png",it)}
        val authority={hidden.isAuthorityCurrent(auth)}
        val source=PhotoVaultScanSource.hidden(repository,authority)
        val before=hashes(root)
        val row=source.snapshot().rows.single()
        assertEquals(PhotoReviewPolicy.Source.HIDDEN,row.item.source())
        assertEquals(item.id,row.item.id())
        assertEquals(bytes.size.toLong(),row.bytes)
        assertTrue(source.isCurrent(row))
        PhotoVaultReviewSession.open(context,authority,{false},{true},"a photo of a blue square").use{review->
            assertEquals(PhotoVaultReviewSession.ScanResult.RECORDED,review.scan(source,row))
            assertEquals(row.item,review.results().single().item())
            // Scored rows can be displayed progressively, but preview authority
            // is deliberately unavailable until terminal inference retirement.
            val premature=runCatching{review.protectedPreview(source,row)}.onSuccess{
                it.eraseColor(Color.BLACK);it.recycle()
            }.exceptionOrNull()
            assertTrue("Preview must remain unavailable during scanning",premature is IllegalStateException)
            assertEquals("Photo review unavailable",premature?.message)
            review.finishScan()
            assertTrue(runCatching{review.scan(source,row)}.isFailure)
            val preview=review.protectedPreview(source,row)
            try{assertEquals(96,preview.width);assertEquals(Color.BLUE,preview.getPixel(30,30))}
            finally{preview.eraseColor(Color.BLACK);preview.recycle()}
            assertEquals(before,hashes(root))
            hidden.lock()
            assertTrue(hidden.complete(hidden.beginAuthentication(),ByteArray(32){7}))
            assertFalse(source.isAuthorized())
            assertTrue(runCatching{review.results()}.isFailure)
            assertTrue(runCatching{source.protectedPreview(row)}.isFailure)
        }
        val reopened=HiddenRepository(context,hidden)
        reopened.verify(item.id)
        assertEquals(item.id,reopened.items().single().id)
    }

    @Test fun realModelReviewedPrimarySelectionMovesOnlyVerifiedEncryptedCopy()=fixture{context,_,hidden,auth,bytes->
        val key=PinVaultKeyStore(context).create("123456".toCharArray())
        try{
            val primary=AndroidVaultRepository(context,key)
            val item=(primary.importVerified(VaultImportSource("primary.png","image/png",{bytes.inputStream()})) as ImportResult.Imported).item
            PrimaryCopyAccess(context,hidden).use{access->
                access.authenticate("123456".toCharArray())
                val hiddenCurrent={hidden.isAuthorityCurrent(auth)}
                val primaryCurrent=AtomicBoolean(true)
                val consent=AtomicBoolean(true)
                val source=PhotoVaultScanSource.primary(access,hiddenCurrent,primaryCurrent::get)
                runBlocking {
                    PhotoVaultReviewController(context,this,source,hiddenCurrent,primaryCurrent::get,consent::get,"a photo of a blue square").use{controller->
                        val state=withTimeout(90_000){controller.state.first{it is PhotoVaultReviewController.State.Failed ||
                            it==PhotoVaultReviewController.State.Closed || it is PhotoVaultReviewController.State.Review&&it.presentation.scanEnded}}
                        val review=(state as PhotoVaultReviewController.State.Review).presentation
                        assertEquals(1,review.scanned)
                        assertEquals(0,review.skipped)
                        val selected=review.matches.single().item()
                        assertEquals(item.id,selected.id())
                        assertTrue(HiddenRepository(context,hidden).items().isEmpty())
                        assertTrue(primary.items().any{it.id==item.id})
                        val staged=controller.stagePrimaryMove(setOf(selected))
                        assertEquals(listOf(selected),staged)
                        val result=access.transferReviewedPhotos(staged,{!hiddenCurrent()||!primaryCurrent.get()||!consent.get()}){_,_->}
                        assertEquals(1,result.verified)
                        assertEquals(1,result.moved)
                        assertEquals(0,result.failed)
                        val dest=HiddenRepository(context,hidden)
                        val copy=dest.items().single()
                        dest.verify(copy.id)
                        assertArrayEquals(item.plaintextSha256,copy.plaintextSha256)
                        assertTrue(primary.recentlyDeleted().any{it.id==item.id})
                        primaryCurrent.set(false)
                        assertTrue(runCatching{controller.stagePrimaryMove(setOf(selected))}.isFailure)
                    }
                }
            }
        }finally{key.fill(0)}
    }

    @Test fun primaryReviewRequiresSeparateCurrentAuthentication()=fixture{context,root,hidden,auth,bytes->
        val key=PinVaultKeyStore(context).create("123456".toCharArray())
        try{
            val primary=AndroidVaultRepository(context,key)
            val item=(primary.importVerified(VaultImportSource("primary.png","image/png",{bytes.inputStream()})) as ImportResult.Imported).item
            PrimaryCopyAccess(context,hidden).use{access->
                val hiddenCurrent={hidden.isAuthorityCurrent(auth)}
                val primaryCurrent=AtomicBoolean(false)
                val source=PhotoVaultScanSource.primary(access,hiddenCurrent,primaryCurrent::get)
                assertFalse(source.isAuthorized())
                assertTrue(runCatching{source.snapshot()}.isFailure)
                access.authenticate("123456".toCharArray())
                assertFalse(source.isAuthorized())
                primaryCurrent.set(true)
                assertTrue(source.isAuthorized())
                val before=hashes(root)
                val row=source.snapshot().rows.single()
                assertEquals(item.id,row.item.id())
                PhotoVaultReviewSession.open(context,hiddenCurrent,primaryCurrent::get,{true},"a photo").use{review->
                    assertEquals(PhotoVaultReviewSession.ScanResult.RECORDED,review.scan(source,row))
                    assertEquals(PhotoReviewPolicy.Source.PRIMARY,review.results().single().item().source())
                    assertEquals(before,hashes(root))
                    primaryCurrent.set(false)
                    assertFalse(source.isAuthorized())
                    assertTrue(runCatching{review.results()}.isFailure)
                    assertTrue(runCatching{source.protectedPreview(row)}.isFailure)
                }
            }
            assertEquals(item.id,primary.items().single().id)
        }finally{key.fill(0)}
    }
    @Test fun exactModelIndexedHiddenReviewRejectsTamperedOriginalOnReuse()=fixture{context,_,hidden,auth,bytes->
        val repository=HiddenRepository(context,hidden)
        val item=bytes.inputStream().use{repository.importMedia("synthetic.png","image/png",it)}
        val authority={hidden.isAuthorityCurrent(auth)}
        val keys=AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space.HIDDEN,"fixture-"+UUID.randomUUID(),java.util.function.BooleanSupplier{authority()})
        val payload=File(context.noBackupFilesDir,"hidden-media-v1/media-${item.id}.enc")
        val originalCiphertext=payload.readBytes()
        fun review(enroll:Boolean,query:String,expectRecord:Boolean):PhotoReviewPolicy.Match? {
            EvidenceAccess.hidden(context,hidden,authority).use{access->
                val consent=PhotoIndexConsent.confirmedIndexing(PhotoIndexRecordCipher.Space.HIDDEN,1,
                    PhotoModelAssets.SEMANTIC_SHA,PhotoModelAssets.SENSITIVE_SHA,PhotoModelAssets.TOKENIZER_SHA,java.util.function.BooleanSupplier{authority()})
                PhotoProtectedIndex(access,consent,PhotoIndexDurableWitness(keys,enroll)).use{index->
                    val row=index.source.snapshot().rows.single()
                    PhotoVaultReviewSession.open(context,authority,{false},{true},query).use{session->
                        val result=runCatching{session.scanIndexed(index,row)}
                        if(expectRecord){
                            assertEquals(PhotoVaultReviewSession.ScanResult.RECORDED,result.getOrThrow())
                            return session.results().single()
                        }
                        assertTrue(result.isFailure||result.getOrNull()!=PhotoVaultReviewSession.ScanResult.RECORDED)
                        assertTrue(session.results().isEmpty())
                    }
                }
            }
            return null
        }
        try{
            val first=checkNotNull(review(true,"a photo of a blue square",true))
            assertEquals(item.id,first.item().id())
            val reused=checkNotNull(review(false,"a photo of a blue square",true))
            assertEquals(first.sensitiveScore(),reused.sensitiveScore(),0.0)
            assertEquals(first.semanticScore(),reused.semanticScore(),0.0)
            assertArrayEquals(originalCiphertext,payload.readBytes())
            val changed=originalCiphertext.clone()
            try{changed[changed.lastIndex]=(changed.last().toInt() xor 1).toByte();payload.writeBytes(changed)}
            finally{changed.fill(0)}
            assertNull(review(false,"a photo of a blue square",false))
            payload.writeBytes(originalCiphertext)
            repository.verify(item.id)
        }finally{
            payload.writeBytes(originalCiphertext);originalCiphertext.fill(0)
            keys.markers().forEach{keys.delete(it)}
        }
    }
    @Test fun exactModelIndexedScopeRetirementInvalidatesRetainedReview()=fixture{context,_,hidden,auth,bytes->
        val repository=HiddenRepository(context,hidden)
        bytes.inputStream().use{repository.importMedia("synthetic.png","image/png",it)}
        val authority={hidden.isAuthorityCurrent(auth)}
        val keys=AndroidPhotoIndexDurableKeys(PhotoIndexRecordCipher.Space.HIDDEN,"retire-"+UUID.randomUUID(),java.util.function.BooleanSupplier{authority()})
        try{
            // Separate in-memory review consent stays true in both cases.
            for(finish in listOf(false,true)){
                EvidenceAccess.hidden(context,hidden,authority).use{access->
                    val consent=PhotoIndexConsent.confirmedIndexing(PhotoIndexRecordCipher.Space.HIDDEN,1,
                        PhotoModelAssets.SEMANTIC_SHA,PhotoModelAssets.SENSITIVE_SHA,PhotoModelAssets.TOKENIZER_SHA,java.util.function.BooleanSupplier{authority()})
                    PhotoProtectedIndex(access,consent,PhotoIndexDurableWitness(keys,!finish)).use{index->
                        val row=index.source.snapshot().rows.single()
                        PhotoVaultReviewSession.open(context,authority,{false},{true},"a photo of a blue square").use{session->
                            assertEquals(PhotoVaultReviewSession.ScanResult.RECORDED,session.scanIndexed(index,row))
                            assertEquals(row.item,session.results().single().item())
                            if(finish){
                                session.finishScan()
                                val other=PhotoVaultScanSource.hidden(repository,authority)
                                assertTrue(runCatching{session.protectedPreview(other,row)}.isFailure)
                                val valid=session.protectedPreview(index.source,row)
                                try{assertEquals(Color.BLUE,valid.getPixel(30,30))}
                                finally{valid.eraseColor(Color.BLACK);valid.recycle()}
                            }
                            consent.close()
                            assertTrue(authority());assertTrue(access.current())
                            assertTrue(runCatching{session.results()}.isFailure)
                            assertTrue(runCatching{session.finishScan()}.isFailure)
                            assertTrue(runCatching{session.protectedPreview(index.source,row)}.isFailure)
                        }
                    }
                }
            }
        }finally{keys.markers().forEach{keys.delete(it)}}
    }
}
