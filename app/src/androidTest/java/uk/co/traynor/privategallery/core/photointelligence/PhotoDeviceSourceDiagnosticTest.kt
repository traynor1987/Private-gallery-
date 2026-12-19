package uk.co.traynor.privategallery.core.photointelligence

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Diagnostic fixture owned by target app. No personal data, no vault mutation,
 * no native source deletion request. */
@RunWith(AndroidJUnit4::class)
class PhotoDeviceSourceDiagnosticTest {
    @Test fun reviewedDeviceSourceCannotMoveAfterRevisionOrAuthorityChanges(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,Manifest.permission.READ_MEDIA_IMAGES)
        val resolver=context.contentResolver
        val name="nova-photo-synthetic-"+UUID.randomUUID()+".png"
        val uri=checkNotNull(resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply{
                put(MediaStore.MediaColumns.DISPLAY_NAME,name)
                put(MediaStore.MediaColumns.MIME_TYPE,"image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH,"Pictures/NovaPhotoDiagnostic")
                put(MediaStore.MediaColumns.IS_PENDING,1)
            }))
        val bitmap=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888)
        val live=AtomicBoolean(true)
        try{
            bitmap.eraseColor(Color.BLUE)
            resolver.openOutputStream(uri)?.use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
                ?: fail("Synthetic image stream unavailable")
            assertEquals(1,resolver.update(uri,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null))
            val source=PhotoDeviceScanSource(context,live::get,{true})
            val volume=source.volumes().single{it.name==MediaStore.VOLUME_EXTERNAL_PRIMARY}
            val id=ContentUris.parseId(uri)
            val row=source.page(volume,id-1).single{it.id==id}
            assertTrue(source.isCurrent(row))
            PhotoDeviceReviewSession.open(context,live::get,{false},{true}).use{session->
                val result=session.scan(listOf(row),"a photo of a blue square")
                assertEquals(1,result.scanned)
                val match=session.results().single()
                assertEquals(row.item,match.item())
                val preview=session.protectedPreview(row.item)
                try{assertEquals(128,preview.width);assertEquals(Color.BLUE,preview.getPixel(40,40))}
                finally{preview.eraseColor(Color.BLACK);preview.recycle()}
                session.select(row.item,true)
                val staged=session.stage(PhotoReviewPolicy.Destination.HIDDEN)
                assertEquals(uri,session.verifiedTransferUri(staged,row))
                assertTrue(session.transferCurrent(staged,row,uri))
                assertEquals(1,resolver.update(uri,ContentValues().apply{
                    put(MediaStore.MediaColumns.DISPLAY_NAME,"changed-"+name)
                },null,null))
                assertFalse(source.isCurrent(row))
                assertFalse(PhotoTransferRevisionGate.current(live::get,{session.transferCurrent(staged,row,uri)}))
                live.set(false)
                assertFalse(PhotoTransferRevisionGate.current(live::get,{session.transferCurrent(staged,row,uri)}))
            }
            assertTrue(resolver.query(uri,arrayOf(MediaStore.MediaColumns._ID),null,null,null)?.use{it.moveToFirst()}==true)
        }finally{
            live.set(false);bitmap.eraseColor(Color.BLACK);bitmap.recycle()
            resolver.delete(uri,null,null) // cleanup synthetic fixture only
        }
    }
}
