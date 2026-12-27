package uk.co.traynor.privategallery.core.photointelligence

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Owns decoded pixels only while the specific authenticated review cell is composed.
 * No URI, thumbnail file, disk cache, or persisted Compose state is created. */
@Composable
internal fun ProtectedReviewImage(item:PhotoReviewPolicy.Item, enabled:Boolean,
    load:suspend (PhotoReviewPolicy.Item)->Bitmap, slots:Semaphore, thumbnail:Boolean,
    modifier:Modifier, scale:ContentScale, description:String){
    var image by remember(item,enabled,thumbnail){mutableStateOf<Bitmap?>(null)}
    var unavailable by remember(item,enabled,thumbnail){mutableStateOf(false)}
    DisposableEffect(item,enabled,thumbnail){
        onDispose{image?.let{if(it.isMutable&&!it.isRecycled)it.eraseColor(Color.BLACK)};image=null}
    }
    LaunchedEffect(item,enabled,thumbnail){
        if(!enabled)return@LaunchedEffect
        var owned:Bitmap?=null
        var published:Bitmap?=null
        try{
            slots.withPermit{
                owned=load(item)
                currentCoroutineContext().ensureActive()
                published=if(thumbnail)reviewThumbnail(checkNotNull(owned))
                    else if(checkNotNull(owned).isMutable)owned.also{owned=null}
                    else checkNotNull(owned).copy(Bitmap.Config.ARGB_8888,true)
                currentCoroutineContext().ensureActive()
                image=published;published=null
            }
        }catch(cancelled:CancellationException){throw cancelled}
        catch(_:Exception){unavailable=true}
        finally{
            // Unpublished pixels are never held by Compose and can be recycled.
            listOfNotNull(owned,published).forEach{if(!it.isRecycled){if(it.isMutable)it.eraseColor(Color.BLACK);it.recycle()}}
        }
    }
    val bitmap=image
    if(!enabled||bitmap==null) Box(modifier,contentAlignment=Alignment.Center){
        Text(if(unavailable)"Unavailable" else if(enabled)"Loading…" else "Photo",style=MaterialTheme.typography.labelSmall)
    }else Image(bitmap.asImageBitmap(),contentDescription=description,modifier=modifier,contentScale=scale)
}

/** A bounded mutable in-memory thumbnail, wiped with its owning cell. */
internal fun reviewThumbnail(source:Bitmap, limit:Int=240):Bitmap{
    require(limit in 1..512)
    val ratio=minOf(1f,limit.toFloat()/maxOf(source.width,source.height))
    val width=(source.width*ratio).toInt().coerceAtLeast(1)
    val height=(source.height*ratio).toInt().coerceAtLeast(1)
    return Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also{target->
        try{Canvas(target).drawBitmap(source,null,Rect(0,0,width,height),Paint(Paint.FILTER_BITMAP_FLAG))}
        catch(failure:Throwable){target.eraseColor(Color.BLACK);target.recycle();throw failure}
    }
}

/** One exact photo at a time; a swipe retires the previous image before decoding the next. */
@Composable
internal fun ProtectedReviewSwipePreview(items:List<PhotoReviewPolicy.Item>,item:PhotoReviewPolicy.Item,
    load:suspend (PhotoReviewPolicy.Item)->Bitmap,slots:Semaphore,selected:Set<PhotoReviewPolicy.Item>,
    canSelect:(PhotoReviewPolicy.Item)->Boolean,onSelect:(PhotoReviewPolicy.Item)->Unit,
    onItem:(PhotoReviewPolicy.Item)->Unit,onClose:()->Unit){
    val index=items.indexOf(item)
    if(index<0)return
    val navigate:(Int)->Unit={step->items.getOrNull(index+step)?.let(onItem)}
    val currentNavigate by rememberUpdatedState(navigate)
    Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)){
        BindPhotoPanicWindow()
        Surface(Modifier.fillMaxWidth().padding(12.dp),shape=MaterialTheme.shapes.large){
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("${index+1} of ${items.size}",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    TextButton(onClick=onClose){Text("Close preview")}
                }
                Box(Modifier.fillMaxWidth().heightIn(min=220.dp,max=510.dp).aspectRatio(.8f)
                    .testTag("photo-review-swipe-preview").pointerInput(item){
                        var distance=0f
                        detectHorizontalDragGestures(onDragStart={distance=0f},onDragEnd={if(distance>64.dp.toPx())currentNavigate(-1) else if(distance< -64.dp.toPx())currentNavigate(1)},
                            onHorizontalDrag={change,amount->change.consume();distance+=amount})
                    },contentAlignment=Alignment.Center){
                    ProtectedReviewImage(item,true,load,slots,false,Modifier.fillMaxSize(),ContentScale.Fit,"Protected photo preview")
                }
                Row(horizontalArrangement=Arrangement.SpaceBetween,modifier=Modifier.fillMaxWidth()){
                    TextButton(enabled=index>0,onClick={navigate(-1)}){Text("Previous")}
                    if(canSelect(item))Button(onClick={onSelect(item)},modifier=Modifier.testTag("photo-review-preview-select")){Text(if(item in selected)"Deselect" else "Select")}
                    TextButton(enabled=index<items.lastIndex,onClick={navigate(1)}){Text("Next")}
                }
            }
        }
    }
}
