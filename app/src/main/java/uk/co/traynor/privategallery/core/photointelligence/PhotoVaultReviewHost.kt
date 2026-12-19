package uk.co.traynor.privategallery.core.photointelligence

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import uk.co.traynor.privategallery.MainActivity

/** Protected foreground read-only review; supplied source is bound to the exact
 * authentication epoch before opening. No transfer callback or egress path. */
@Composable internal fun PhotoVaultReviewHost(
    source:PhotoVaultScanSource,
    hiddenCurrent:()->Boolean,
    primaryCurrent:()->Boolean,
    onClose:()->Unit,
){
    val context=LocalContext.current
    val owner=LocalActivity.current as? MainActivity
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val scope=rememberCoroutineScope()
    val consent=remember(source){AtomicBoolean(false)}
    val closeStarted=remember(source){AtomicBoolean(false)}
    val current={hiddenCurrent()&&source.isAuthorized()}
    var controller by remember(source){mutableStateOf<PhotoVaultReviewController?>(null)}
    var query by remember(source){mutableStateOf("")}
    var preview by remember(source){mutableStateOf<Bitmap?>(null)}
    var previewRevision by remember(source){mutableStateOf(0L)}
    var status by remember(source){mutableStateOf("")}
    fun clearPreview(){
        previewRevision++
        val old=preview;preview=null
        // Wipe immediately; Compose can still hold its rendering reference until
        // frame disposal, so do not recycle a published bitmap synchronously.
        old?.let{if(it.isMutable)it.eraseColor(Color.BLACK)}
    }
    fun close(){
        if(!closeStarted.compareAndSet(false,true))return
        consent.set(false);controller?.close();controller=null;query="";status="";clearPreview();onClose()
    }
    DisposableEffect(lifecycle,source){
        val protection=owner?.beginProtectedPage()
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_PAUSE||event==Lifecycle.Event.ON_STOP)close()}
        lifecycle.addObserver(observer)
        onDispose{
            lifecycle.removeObserver(observer);closeStarted.set(true);consent.set(false);controller?.close();query="";status="";clearPreview()
            if(protection!=null)owner?.endProtectedPage(protection)
        }
    }
    PhotoReviewHostAuthorityEffect(source,current,{close()})
    if(closeStarted.get()||!current())return
    val active=controller
    if(active==null){
        PhotoProtectedDialog(onClose={close()}){
            Text(if(source.kind==PhotoReviewPolicy.Source.PRIMARY)"Primary Vault photo review" else "Hidden Vault photo review",style=MaterialTheme.typography.titleLarge)
            Text("Read-only offline review. Photos remain encrypted in the vault; suggestions may be wrong. Nothing is moved or uploaded.")
            OutlinedTextField(value=query,onValueChange={if(it.length<=512)query=it},label={Text("Search photos")},singleLine=true,modifier=Modifier.fillMaxWidth())
            Text("Use a brief English phrase, or leave it blank to review available photos.")
            Button(enabled=current()&&query.all{it.code in 32..126}&&!query.contains("<|startoftext|>",true)&&!query.contains("<|endoftext|>",true),onClick={
                if(current()){
                    consent.set(true)
                    val text=query.trim().ifEmpty{"a photograph"};query=""
                    controller=PhotoVaultReviewController(context,scope,source,hiddenCurrent,primaryCurrent,consent::get,text)
                }
            }){Text("Scan vault photos")}
            TextButton(onClick={close()}){Text("Cancel")}
        }
        return
    }
    val state by active.state.collectAsState()
    when(val shown=state){
        PhotoVaultReviewController.State.Opening->PhotoProtectedDialog(onClose={close()}){Text("Opening offline models…");TextButton(onClick={close()}){Text("Cancel")}}
        PhotoVaultReviewController.State.Closed->LaunchedEffect(Unit){close()}
        is PhotoVaultReviewController.State.Failed->PhotoProtectedDialog(onClose={close()}){Text(shown.message);TextButton(onClick={close()}){Text("Close")}}
        is PhotoVaultReviewController.State.Review->{
            PhotoIntelligenceReviewDialog(sessionGeneration=1,authorityCurrent=current(),primaryCurrent=primaryCurrent(),
                state=shown.presentation,onSelection={_,_->},onStopScan=active::stopScan,onConfirmMove={_,_->},
                onProtectedPreview={item->
                    clearPreview();val request=previewRevision
                    scope.launch{
                        var bitmap:Bitmap?=null
                        try{
                            bitmap=active.protectedPreview(item)
                            if(current()&&consent.get()&&controller===active&&request==previewRevision){preview=bitmap;bitmap=null}
                        }catch(cancelled:CancellationException){throw cancelled}
                        catch(_:Exception){if(current()&&consent.get()&&controller===active&&request==previewRevision)status="Unavailable. Rescan if the photo changed."}
                        finally{bitmap?.let{if(it.isMutable)it.eraseColor(Color.BLACK);it.recycle()}}
                    }
                },onClose={close()},transferStatus=status,readOnly=true)
            preview?.let{image->
                PhotoProtectedDialog(onClose={clearPreview()}){
                    Image(image.asImageBitmap(),contentDescription="Protected vault photo",
                        modifier=Modifier.fillMaxWidth().heightIn(max=420.dp),contentScale=ContentScale.Fit)
                    TextButton(onClick={clearPreview()}){Text("Close preview")}
                }
            }
        }
    }
}
