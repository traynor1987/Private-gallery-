package uk.co.traynor.privategallery.core.photointelligence

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import uk.co.traynor.privategallery.MainActivity

/** Hidden foreground review. Primary destination obtains an independent, one-shot PIN grant;
 * the host never opens a Primary session or retains the destination key in UI state. */
@Composable
internal fun PhotoDeviceReviewHost(
    authorityCurrent:()->Boolean,
    onTransfer:(List<Uri>,(Uri)->Boolean, PhotoPrimaryDestinationGrant?,Map<Uri,Long>,(Int,Int)->Unit,(String)->Unit)->Unit,
    authorizePrimary:((CharArray,()->Boolean)->PhotoPrimaryDestinationGrant?)?=null,
    onClose:()->Unit,
){
    val context=LocalContext.current
    val owner=LocalActivity.current as? MainActivity
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val scope=rememberCoroutineScope()
    val consent=remember{AtomicBoolean(false)}
    val closeStarted=remember{AtomicBoolean(false)}
    val primaryGrant=remember{AtomicReference<PhotoPrimaryDestinationGrant?>(null)}
    var pendingPrimary by remember{mutableStateOf<Set<PhotoReviewPolicy.Item>?>(null)}
    fun retirePrimary(){primaryGrant.getAndSet(null)?.close();pendingPrimary=null}
    var controller by remember{mutableStateOf<PhotoDeviceReviewController?>(null)}
    var query by remember{mutableStateOf("")}
    var initialCategory by remember{mutableStateOf(PhotoReviewDisplayPolicy.Category.SENSITIVE)}
    var preview by remember{mutableStateOf<Bitmap?>(null)}
    var busy by remember{mutableStateOf(false)}
    var previewRequest by remember{mutableStateOf(0L)}
    var status by remember{mutableStateOf("")}
    var finished by remember{mutableStateOf<String?>(null)}
    fun clearPreview(){
        previewRequest++
        val old=preview;preview=null
        old?.let{if(it.isMutable)it.eraseColor(Color.BLACK)}
    }
    fun close(){
        if(!closeStarted.compareAndSet(false,true))return
        consent.set(false);retirePrimary();controller?.close();controller=null
        query="";status="";finished=null;busy=false;clearPreview();onClose()
    }
    // A completed attempt retires the exact scan and all its private review
    // data. A denied deletion or copy-only outcome never revives the old rows;
    // another attempt must start from a newly consented review.
    fun finish(active:PhotoDeviceReviewController,message:String){
        if(closeStarted.get()||!authorityCurrent()||!consent.get()||controller!==active)return
        consent.set(false);retirePrimary();active.close();controller=null
        query="";status="";busy=false;clearPreview();finished=message
    }
    DisposableEffect(lifecycle){
        val protection=owner?.beginProtectedPage()
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_PAUSE||event==Lifecycle.Event.ON_STOP)close()
        }
        lifecycle.addObserver(observer)
        onDispose{
            lifecycle.removeObserver(observer)
            closeStarted.set(true);consent.set(false);retirePrimary();controller?.close();controller=null;query="";status="";finished=null;clearPreview()
            if(protection!=null)owner?.endProtectedPage(protection)
        }
    }
    PhotoReviewHostAuthorityEffect(Unit,authorityCurrent,{close()})
    if(closeStarted.get()||!authorityCurrent())return
    finished?.let{result->
        PhotoProtectedDialog(onClose={close()}){
            Text(result)
            Text("Start a new review to scan current photos again.")
            TextButton(onClick={close()}){Text("Close")}
        }
        return
    }
    val active=controller
    if(active==null){
        PhotoProtectedDialog(onClose={close()}){
            Text("Offline Photo Intelligence",style=MaterialTheme.typography.titleLarge)
            Text("Review permitted photos from Device Gallery. Nothing is uploaded. Search suggestions can be wrong; select and verify photos yourself.")
            OutlinedTextField(value=query,onValueChange={if(it.length<=512)query=it},
                label={Text("Search photos")},singleLine=true,modifier=Modifier.fillMaxWidth())
            PhotoSearchPresets(onQuery={query=it})
            Text("Leave the search blank for sensitive-photo suggestions, or enter an English phrase for ranked visual matches. Matches do not establish identity, gender or age.")
            Button(enabled=authorityCurrent()&&query.all{it.code in 32..126}&&!query.contains("<|startoftext|>",true)&&!query.contains("<|endoftext|>",true),onClick={
                if(authorityCurrent()){
                    consent.set(true)
                    initialCategory=PhotoReviewDisplayPolicy.initialCategory(query)
                    val text=query.trim().ifEmpty{"a photograph"}
                    query=""
                    controller=PhotoDeviceReviewController(context,scope,authorityCurrent,{primaryGrant.get()?.current()==true},consent::get,text)
                }
            }){Text("Scan permitted photos")}
            TextButton(enabled=authorityCurrent(),onClick={
                if(authorityCurrent()&&PhotoDeviceBackgroundActivity.launch(context){authorityCurrent()})close()
            }){Text("Index selected local photos in background")}
            TextButton(enabled=authorityCurrent(),onClick={
                if(authorityCurrent()&&PhotoWholeGalleryActivity.launch(context){authorityCurrent()})close()
            }){Text("Index all local photos in background")}
            TextButton(onClick={close()}){Text("Cancel")}
        }
        return
    }
    LaunchedEffect(active,busy){
        val grant=if(busy)primaryGrant.get() else null
        if(grant!=null){
            while(grant.current())delay(250L)
            if(primaryGrant.get()===grant)finish(active,"Nova Space authorization ended. Verified copies and remaining originals retained. Review again.")
        }
    }
    val state by active.state.collectAsState()
    when(val current=state){
        PhotoDeviceReviewController.State.Opening -> PhotoProtectedDialog(onClose={close()}){
            Text("Opening offline models…")
            TextButton(onClick={close()}){Text("Cancel")}
        }
        PhotoDeviceReviewController.State.Closed -> LaunchedEffect(Unit){close()}
        is PhotoDeviceReviewController.State.Failed -> PhotoProtectedDialog(onClose={close()}){
            Text(current.message)
            TextButton(onClick={close()}){Text("Close")}
        }
        is PhotoDeviceReviewController.State.Review -> {
            fun dispatch(destination:PhotoReviewPolicy.Destination,expected:Set<PhotoReviewPolicy.Item>){
                if(busy||!authorityCurrent()||!consent.get()||controller!==active)return
                val grant=if(destination==PhotoReviewPolicy.Destination.PRIMARY)primaryGrant.get() else null
                if(destination==PhotoReviewPolicy.Destination.PRIMARY && grant?.unclaimed()!=true){
                    retirePrimary();return
                }
                busy=true;clearPreview();status="Checking selected photo revisions…"
                scope.launch{
                    try{
                        val stage=active.stage(destination,expected)
                        val rows=stage.items.associateBy {active.verifiedTransferUri(stage,it)}
                        check(rows.size==stage.items.size && authorityCurrent()&&consent.get())
                        check(grant?.unclaimed()!=false)
                        onTransfer(rows.keys.toList(),{uri->rows[uri]?.let{active.transferCurrent(stage,it,uri)}==true},grant,rows.mapValues{it.value.size},
                            {done,total->if(authorityCurrent()&&consent.get()&&controller===active)status="Processing $done of $total"},
                            {message->finish(active,message)})
                    }catch(cancelled:CancellationException){retirePrimary();throw cancelled}
                    catch(_:Exception){finish(active,"Review expired or transfer interrupted. Verified copies and remaining originals retained. Review again.")}
                }
            }
            PhotoIntelligenceReviewDialog(
                sessionGeneration=1L,authorityCurrent=authorityCurrent(),primaryCurrent=primaryGrant.get()?.current()==true,
                state=current.presentation,
                onSelection={items,selected->if(!busy&&pendingPrimary==null){active.select(items,selected)}},
                onProtectedPreview={item->
                    if(!busy&&pendingPrimary==null){
                        clearPreview()
                        val request=previewRequest
                        scope.launch {
                            var bitmap:Bitmap?=null
                            try {
                                bitmap=active.protectedPreview(item)
                                if(authorityCurrent()&&consent.get()&&controller===active&&previewRequest==request){
                                    clearPreview();preview=bitmap;bitmap=null
                                }
                            } catch(cancelled:CancellationException){throw cancelled}
                            catch(_:Exception){if(authorityCurrent()&&consent.get()&&controller===active&&previewRequest==request)status="Photo preview unavailable. Rescan if the photo changed."}
                            finally{bitmap?.let{if(it.isMutable)it.eraseColor(Color.BLACK);it.recycle()}}
                        }
                    }
                },
                onStopScan=active::stopScan,onPauseScan=active::pauseScan,onResumeScan=active::resumeScan,
                onConfirmMove={destination,expected->
                    if(!busy&&pendingPrimary==null&&authorityCurrent()&&consent.get()){
                        if(destination==PhotoReviewPolicy.Destination.HIDDEN)dispatch(destination,expected)
                        else if(authorizePrimary!=null&&PhotoReviewPolicy.primaryDestinationAllowed(current.presentation.matches,expected)){
                            clearPreview();pendingPrimary=expected.toSet()
                        }
                    }
                },
                onClose={close()},transferBusy=busy||pendingPrimary!=null,transferStatus=status,
                initialCategory=initialCategory,primaryDestinationAvailable=authorizePrimary!=null,
                loadPhoto=active::protectedPreview,
            )
            pendingPrimary?.let { expected->
                PhotoPrimaryPinDialog(onCancel={pendingPrimary=null},onConfirm={pin->
                    val authorizer=authorizePrimary
                    if(authorizer==null||busy||!authorityCurrent()||!consent.get()||controller!==active||
                        pendingPrimary!==expected){
                        pin.fill('\u0000');false
                    }else{
                        val grant=try{authorizer(pin){authorityCurrent()&&consent.get()&&!closeStarted.get()}}finally{pin.fill('\u0000')}
                        if(grant==null)false
                        else if(!authorityCurrent()||!consent.get()||controller!==active||!grant.unclaimed()){
                            grant.close();false
                        }else{
                            primaryGrant.getAndSet(grant)?.close()
                            pendingPrimary=null
                            dispatch(PhotoReviewPolicy.Destination.PRIMARY,expected)
                            true
                        }
                    }
                })
            }
            preview?.let { image->
                PhotoProtectedDialog(onClose={clearPreview()}){
                    Image(image.asImageBitmap(),contentDescription="Protected photo preview",
                        modifier=Modifier.fillMaxWidth().heightIn(max=420.dp),contentScale=ContentScale.Fit)
                    TextButton(onClick={clearPreview()}){Text("Close preview")}
                }
            }
        }
    }
}

@Composable
internal fun PhotoPrimaryPinDialog(onCancel:()->Unit,onConfirm:(CharArray)->Boolean){
    var pin by remember{mutableStateOf("")}
    var failed by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    val owner=LocalActivity.current as? MainActivity
    DisposableEffect(Unit){onDispose{pin=""}}
    Dialog(onDismissRequest=onCancel,properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)){
        BindPhotoPanicWindow()
        uk.co.traynor.privategallery.ui.PasscodeKeypad(pin=pin,onPinChange={
            owner?.beginPasscodeEntry();pin=it;failed=false
        },appTitle="Authorize Nova Space destination",action="Authenticate and move",enabled=!busy,
            message=if(failed)"Authentication unavailable. Check your PIN or try again." else null,
            onSubmit={
                if(!busy&&pin.isNotEmpty()){
                    busy=true;owner?.beginPasscodeEntry()
                    val attempt=pin.toCharArray();pin=""
                    try{failed=!onConfirm(attempt)}finally{attempt.fill('\u0000');busy=false}
                }
            },secondary={
                Text("Use your independent Nova Space PIN for this selected move only. Nova Space will not open.",
                    style=MaterialTheme.typography.bodySmall)
                TextButton(enabled=!busy,onClick=onCancel){Text("Cancel")}
            })
    }
}

@Composable
internal fun PhotoProtectedDialog(onClose:()->Unit,content:@Composable ()->Unit){
    Dialog(onDismissRequest=onClose,properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn)){
        BindPhotoPanicWindow()
        Surface(shape=MaterialTheme.shapes.large){
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){content()}
        }
    }
}

@Composable
internal fun BindPhotoPanicWindow(){
    val host=LocalActivity.current as? MainActivity
    val window=(LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(host,window){
        val close=if(host!=null&&window!=null)host.bindOwnedPanicWindow(window)else null
        onDispose{close?.close()}
    }
}

