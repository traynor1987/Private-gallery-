package uk.co.traynor.privategallery.core.photointelligence

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import uk.co.traynor.privategallery.MainActivity
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess

/** Protected foreground review. Only Primary can stage a separately confirmed
 * exact-original move to Hidden; Hidden review stays read-only. */
@Composable internal fun PhotoVaultReviewHost(
    source:PhotoVaultScanSource,
    hiddenCurrent:()->Boolean,
    primaryCurrent:()->Boolean,
    onClose:()->Unit,
    onMove:(suspend (List<PhotoReviewPolicy.Item>,()->Boolean,(Int,Int)->Unit)->String)?=null,
    indexAccess:(()->EvidenceAccess?)?=null,
){
    val context=LocalContext.current
    val owner=LocalActivity.current as? MainActivity
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val scope=rememberCoroutineScope()
    val consent=remember(source){AtomicBoolean(false)}
    val maintenance=remember(source){AtomicBoolean(false)}
    var indexMode by remember(source){mutableStateOf(PhotoIndexMode.SESSION_ONLY)}
    var resetConfirm by remember(source){mutableStateOf(false)}
    var resetBusy by remember(source){mutableStateOf(false)}
    var resetStatus by remember(source){mutableStateOf("")}
    val closeStarted=remember(source){AtomicBoolean(false)}
    val current={hiddenCurrent()&&source.isAuthorized()}
    var controller by remember(source){mutableStateOf<PhotoVaultReviewController?>(null)}
    var query by remember(source){mutableStateOf("")}
    var initialCategory by remember(source){mutableStateOf(PhotoReviewDisplayPolicy.Category.SENSITIVE)}
    var preview by remember(source){mutableStateOf<Bitmap?>(null)}
    var previewRevision by remember(source){mutableStateOf(0L)}
    var status by remember(source){mutableStateOf("")}
    var selected by remember(source){mutableStateOf(setOf<PhotoReviewPolicy.Item>())}
    var transferBusy by remember(source){mutableStateOf(false)}
    var finished by remember(source){mutableStateOf<String?>(null)}
    val movable=source.kind==PhotoReviewPolicy.Source.PRIMARY&&onMove!=null
    fun clearPreview(){
        previewRevision++
        val old=preview;preview=null
        // Wipe immediately; Compose can still hold its rendering reference until
        // frame disposal, so do not recycle a published bitmap synchronously.
        old?.let{if(it.isMutable)it.eraseColor(Color.BLACK)}
    }
    fun close(){
        if(!closeStarted.compareAndSet(false,true))return
        maintenance.set(false);consent.set(false);controller?.close();controller=null;query="";status="";resetStatus="";selected=emptySet();finished=null;clearPreview();onClose()
    }
    DisposableEffect(lifecycle,source){
        val protection=owner?.beginProtectedPage()
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_PAUSE||event==Lifecycle.Event.ON_STOP)close()}
        lifecycle.addObserver(observer)
        onDispose{
            lifecycle.removeObserver(observer);closeStarted.set(true);maintenance.set(false);consent.set(false);controller?.close();query="";status="";resetStatus="";selected=emptySet();finished=null;clearPreview()
            if(protection!=null)owner?.endProtectedPage(protection)
        }
    }
    PhotoReviewHostAuthorityEffect(source,current,{close()})
    if(closeStarted.get()||!current())return
    finished?.let{result->
        PhotoProtectedDialog(onClose={close()}){
            Text(result)
            TextButton(onClick={close()}){Text("Close")}
        }
        return
    }
    val active=controller
    if(active==null){
        if(resetConfirm){
            PhotoProtectedDialog(onClose={maintenance.set(false);resetConfirm=false}){
                Text("Clear encrypted photo index",style=MaterialTheme.typography.titleLarge)
                Text("Clear only this vault’s saved image embeddings and sensitivity scores. Original photos and vault data are unchanged. A missing or damaged index will not be silently recreated.")
                Button(enabled=!resetBusy&&current()&&PhotoIndexQualification.ready()&&indexAccess!=null,onClick={
                    val factory=indexAccess
                    if(factory!=null&&current()&&PhotoIndexQualification.ready()&&!resetBusy){
                        resetBusy=true;maintenance.set(true)
                        scope.launch{
                            try{
                                withContext(Dispatchers.IO){
                                    PhotoIndexEnrollment.clear(PhotoIndexEnrollment.scopedFactory(source.kind,factory)){maintenance.get()&&hiddenCurrent()&&source.isAuthorized()}
                                }
                                if(current())resetStatus="Encrypted index cleared. Originals unchanged."
                            }catch(cancelled:CancellationException){throw cancelled}
                            catch(_:Exception){if(current())resetStatus="Index could not be cleared safely. Originals unchanged."}
                            finally{maintenance.set(false);resetBusy=false;resetConfirm=false}
                        }
                    }
                }){Text(if(resetBusy)"Clearing…" else "Confirm clear index")}
                TextButton(onClick={maintenance.set(false);resetConfirm=false}){Text("Cancel")}
            }
            return
        }
        PhotoProtectedDialog(onClose={close()}){
            Text(if(source.kind==PhotoReviewPolicy.Source.PRIMARY)"Primary Vault photo review" else "Hidden Vault photo review",style=MaterialTheme.typography.titleLarge)
            Text(if(movable)"Offline review. Preview and select matching photos to move to Hidden. Originals move to Primary Recently Deleted only after encrypted copy verification. Nothing is uploaded."
                else "Read-only offline review. Photos remain encrypted in the vault; suggestions may be wrong. Nothing is moved or uploaded.")
            OutlinedTextField(value=query,onValueChange={if(it.length<=512)query=it},label={Text("Search photos")},singleLine=true,modifier=Modifier.fillMaxWidth())
            PhotoSearchPresets(onQuery={query=it})
            Text("Leave the search blank for sensitive-photo suggestions, or enter an English phrase for ranked visual matches. Matches do not establish identity, gender or age.")
            if(indexAccess!=null){
                Text("Photo index",style=MaterialTheme.typography.titleMedium)
                if(PhotoIndexQualification.ready()){
                    val choices=listOf(PhotoIndexMode.SESSION_ONLY to "Session only (default)",
                        PhotoIndexMode.REUSE_EXISTING to "Reuse this vault’s encrypted index",
                        PhotoIndexMode.CREATE_NEW to "Create a new encrypted index")
                    for((mode,label) in choices)Row(verticalAlignment=Alignment.CenterVertically){
                        RadioButton(selected=indexMode==mode,onClick={indexMode=mode},modifier=Modifier.testTag("photo-index-mode-"+mode.name))
                        Text(label)
                    }
                    Text("Encrypted indexing saves image embeddings and sensitivity scores only, never search text, photos or previews. Creation requires both an absent index and absent independent marker; an existing or uncertain index is not overwritten.")
                    TextButton(enabled=!resetBusy,onClick={resetConfirm=true}){Text("Clear encrypted index")}
                    if(resetStatus.isNotEmpty())Text(resetStatus)
                }else Text("Persistent encrypted indexing is awaiting runtime qualification. Session-only review is available.")
            }
            Button(enabled=!resetBusy&&current()&&query.all{it.code in 32..126}&&!query.contains("<|startoftext|>",true)&&!query.contains("<|endoftext|>",true),onClick={
                if(current()){
                    consent.set(true)
                    initialCategory=PhotoReviewDisplayPolicy.initialCategory(query)
                    val text=query.trim().ifEmpty{"a photograph"};query=""
                    val mode=if(PhotoIndexQualification.ready()&&indexAccess!=null)indexMode else PhotoIndexMode.SESSION_ONLY
                    controller=PhotoVaultReviewController(context,scope,source,hiddenCurrent,primaryCurrent,consent::get,text,mode,indexAccess)
                }
            }){Text(if(indexMode!=PhotoIndexMode.SESSION_ONLY&&PhotoIndexQualification.ready())"Scan with encrypted index" else "Scan vault photos")}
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
            PhotoReviewHostAuthorityEffect(active,{current()&&active.authorityCurrent()},{close()})
            if(!current()||!active.authorityCurrent())return
            PhotoIntelligenceReviewDialog(sessionGeneration=1,authorityCurrent=current()&&active.authorityCurrent(),primaryCurrent=primaryCurrent(),
                state=shown.presentation.copy(selected=selected),onSelection={items,value->
                    if(movable&&current()&&active.authorityCurrent()&&consent.get()&&!transferBusy&&shown.presentation.scanEnded){
                        val matches=shown.presentation.matches.mapTo(HashSet()){it.item()}
                        if(items.all{it in matches&&it.source()==PhotoReviewPolicy.Source.PRIMARY})
                            selected=if(value)selected+items else selected-items.toSet()
                    }
                },onStopScan=active::stopScan,onPauseScan=active::pauseScan,onResumeScan=active::resumeScan,onConfirmMove={destination,expected->
                    val move=onMove
                    if(movable&&move!=null&&destination==PhotoReviewPolicy.Destination.HIDDEN&&
                        current()&&active.authorityCurrent()&&consent.get()&&!transferBusy&&expected==selected&&expected.isNotEmpty()){
                        transferBusy=true;clearPreview()
                        scope.launch{
                            try{
                                val staged=active.stagePrimaryMove(expected)
                                if(!current()||!active.authorityCurrent()||!consent.get()||closeStarted.get())return@launch
                                val result=move(staged,{closeStarted.get()||!consent.get()||!current()||!active.authorityCurrent()}){done,total->
                                    if(current()&&active.authorityCurrent()&&consent.get()&&!closeStarted.get())status="$done / $total processed"
                                }
                                if(current()&&active.authorityCurrent()&&consent.get()&&!closeStarted.get()){
                                    selected=emptySet();finished=result;active.close();controller=null
                                }
                            }catch(cancelled:CancellationException){throw cancelled}
                            catch(_:Exception){
                                if(current()&&active.authorityCurrent()&&consent.get()&&!closeStarted.get()){
                                    selected=emptySet();finished="Review expired or transfer interrupted. Verified copies and remaining originals retained. Review again."
                                    active.close();controller=null
                                }
                            }finally{transferBusy=false}
                        }
                    }
                },
                onProtectedPreview={item->
                    clearPreview();val request=previewRevision
                    scope.launch{
                        var bitmap:Bitmap?=null
                        try{
                            bitmap=active.protectedPreview(item)
                            if(current()&&active.authorityCurrent()&&consent.get()&&controller===active&&request==previewRevision){preview=bitmap;bitmap=null}
                        }catch(cancelled:CancellationException){throw cancelled}
                        catch(_:Exception){if(current()&&active.authorityCurrent()&&consent.get()&&controller===active&&request==previewRevision)status="Unavailable. Rescan if the photo changed."}
                        finally{bitmap?.let{if(it.isMutable)it.eraseColor(Color.BLACK);it.recycle()}}
                    }
                },onClose={close()},transferStatus=status,transferBusy=transferBusy,readOnly=!movable,initialCategory=initialCategory,loadPhoto=active::protectedPreview)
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
