package uk.co.traynor.privategallery.core.photointelligence

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.sync.Semaphore
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import java.util.Locale

/** Aggregate encrypted checkpoint only, never used to grant access or imply a scan. */
internal data class PhotoIndexCheckpointPresentation(
    val matching:Int,val eligible:Int,val stored:Int,val truncated:Boolean,val atEnd:Boolean,
)
/** Snapshot from the authenticated foreground session only, never persisted or saved. */
internal data class PhotoIntelligenceReviewState(
    val matches: List<PhotoReviewPolicy.Match>,
    val selected: Set<PhotoReviewPolicy.Item>,
    val scanned: Int,
    val skipped: Int,
    val scanEnded: Boolean,
    val allSourcesExhausted: Boolean,
    val fullPermission: Boolean,
    val stoppedEarly: Boolean,
    val paused:Boolean=false,
    val stopReason:PhotoScanLimits.Stop=PhotoScanLimits.Stop.NONE,
    val indexProgress:PhotoVaultReviewSession.IndexProgress?=null,
    val indexCheckpoint:PhotoIndexCheckpointPresentation?=null,
)

/**
 * Protected review presentation candidate; no entry point until real session wiring
 * and release acceptance. The host alone owns the selection, preview, generation
 * authority and verified copy-before-delete dispatcher. Callbacks never authorize
 * a move on their own. Do not present this in Primary Space.
 */
@Composable
internal fun PhotoIntelligenceReviewDialog(
    sessionGeneration: Long,
    authorityCurrent: Boolean,
    primaryCurrent: Boolean,
    state: PhotoIntelligenceReviewState,
    onSelection: (List<PhotoReviewPolicy.Item>, Boolean) -> Unit,
    onProtectedPreview: (PhotoReviewPolicy.Item) -> Unit,
    onStopScan: () -> Unit,
    onConfirmMove: (PhotoReviewPolicy.Destination,Set<PhotoReviewPolicy.Item>) -> Unit,
    onClose: () -> Unit,
    transferBusy:Boolean=false,
    transferStatus:String="",
    readOnly:Boolean=false,
    initialCategory:PhotoReviewDisplayPolicy.Category=PhotoReviewDisplayPolicy.Category.SENSITIVE,
    primaryDestinationAvailable:Boolean=primaryCurrent,
    onPauseScan:(()->Unit)?=null,
    onResumeScan:(()->Unit)?=null,
    loadPhoto:(suspend (PhotoReviewPolicy.Item)->Bitmap)?=null,
) {
    val primaryRequired=state.matches.any { it.item().source()==PhotoReviewPolicy.Source.PRIMARY }
    if(!authorityCurrent || primaryRequired&&!primaryCurrent){
        LaunchedEffect(sessionGeneration) { onClose() }
        return
    }
    var category by remember(sessionGeneration,initialCategory){mutableStateOf(initialCategory)}
    var sensitiveLevel by remember(sessionGeneration){mutableStateOf(PhotoReviewDisplayPolicy.SensitiveReviewLevel.SUGGESTED)}
    var semanticLimit by remember(sessionGeneration){mutableStateOf(PhotoReviewDisplayPolicy.SemanticReviewLimit.TOP_25)}
    var confirmation by remember(sessionGeneration){mutableStateOf<Pair<PhotoReviewPolicy.Destination,Set<PhotoReviewPolicy.Item>>?>(null)}
    val visible=remember(state.matches,category,sensitiveLevel,semanticLimit){
        val ranked=PhotoReviewDisplayPolicy.visible(state.matches,category,sensitiveLevel.threshold(),-1.0)
        if(category==PhotoReviewDisplayPolicy.Category.SEMANTIC)PhotoReviewDisplayPolicy.limitSemantic(ranked,semanticLimit) else ranked
    }
    var previewItem by remember(sessionGeneration){mutableStateOf<PhotoReviewPolicy.Item?>(null)}
    val decodeSlots=remember(sessionGeneration){Semaphore(1)}
    val selected=state.selected
    val count=selected.size
    val outside=remember(visible,selected){PhotoReviewDisplayPolicy.selectedOutside(visible,selected)}
    val canMove=outside==0&&!readOnly&&!transferBusy&&selected.none { it.source()==PhotoReviewPolicy.Source.HIDDEN }&&PhotoReviewDisplayPolicy.canReviewTransfer(authorityCurrent,state.scanEnded,count)
    val canChoosePrimary=remember(primaryDestinationAvailable,state.matches,selected){primaryDestinationAvailable && PhotoReviewPolicy.primaryDestinationAllowed(state.matches,selected)}
    val status=PhotoReviewDisplayPolicy.scanStatus(state.scanned,state.skipped,
        state.allSourcesExhausted,state.fullPermission,state.stoppedEarly||state.scanEnded&&!state.allSourcesExhausted)
    // A change in selection or destination authority invalidates pending confirmation.
    LaunchedEffect(count,selected,canMove,canChoosePrimary){
        val pending=confirmation
        if(pending!=null && (!canMove || pending.second!=selected || pending.first==PhotoReviewPolicy.Destination.PRIMARY&&!canChoosePrimary))confirmation=null
    }
    Dialog(onDismissRequest=onClose,
        properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn)){
        BindPhotoPanicWindow()
        Surface(modifier=Modifier.fillMaxWidth().padding(14.dp),
            shape=MaterialTheme.shapes.large,tonalElevation=4.dp){
            Column(modifier=Modifier.verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("Photo Intelligence",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                    TextButton(onClick=onClose){Text("Close")}
                }
                Text("Offline review · your photos stay on this device")
                if(transferStatus.isNotBlank())Text(transferStatus)
                Text("Scanned ${state.scanned} · skipped ${state.skipped}"+(if(readOnly)"" else " · selected $count"),
                    style=MaterialTheme.typography.bodyMedium)
                state.indexCheckpoint?.let{checkpoint->
                    val observed=if(checkpoint.atEnd)"after this review" else "at review start"
                    Text("Saved index checkpoint $observed · ${checkpoint.matching} / ${checkpoint.eligible} eligible snapshot entries matched",
                        style=MaterialTheme.typography.bodySmall)
                    Text("${checkpoint.stored} / ${PhotoIndexStore.MAX_ROWS} encrypted cache slots occupied."+
                        (if(checkpoint.truncated)" Snapshot limited." else "")+
                        " Cached entries are not a completed scan; originals are checked again during review.",
                        style=MaterialTheme.typography.bodySmall)
                }
                state.indexProgress?.let{progress->
                    Text("Encrypted cache · reused ${progress.reused} · newly cached ${progress.saved}",
                        style=MaterialTheme.typography.bodySmall)
                    if(progress.sessionOnly>0)Text("Encrypted cache full (${PhotoIndexStore.MAX_ROWS} photos). ${progress.sessionOnly} more reviewed for this session only; they will need rescanning next time.",
                        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
                }
                when(status){
                    PhotoReviewDisplayPolicy.ScanStatus.SCANNING->{
                        if(state.paused)Text("Scan paused. Resume within 30 seconds to continue.")
                        else LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
                        Row {
                            if(state.paused)onResumeScan?.let{TextButton(onClick=it){Text("Resume scan")}}
                            else onPauseScan?.let{TextButton(onClick=it){Text("Pause scan")}}
                            TextButton(onClick=onStopScan){Text("Stop scanning")}
                        }
                    }
                    PhotoReviewDisplayPolicy.ScanStatus.PARTIAL->Text(
                        when(state.stopReason){
                            PhotoScanLimits.Stop.THERMAL -> "Partial review. Device thermal status is too high or unavailable."
                            PhotoScanLimits.Stop.ATTEMPT_LIMIT -> "Partial review. The 10,000-photo scan limit was reached."
                            PhotoScanLimits.Stop.PAUSE_TIMEOUT -> "Partial review. The pause expired; start a new scan to continue."
                            else -> "Partial review. Some photos were not scanned."
                        },color=MaterialTheme.colorScheme.error)
                    PhotoReviewDisplayPolicy.ScanStatus.COMPLETE->Text("Available photos scanned")
                }
                Text(if(readOnly)"Read-only suggestions may be wrong; preview to verify." else "Suggestions may be wrong. Preview and select photos before moving.",
                    style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    FilterChip(selected=category==PhotoReviewDisplayPolicy.Category.SENSITIVE,
                        onClick={category=PhotoReviewDisplayPolicy.Category.SENSITIVE},label={Text("Sensitive")})
                    FilterChip(selected=category==PhotoReviewDisplayPolicy.Category.SEMANTIC,
                        onClick={category=PhotoReviewDisplayPolicy.Category.SEMANTIC},label={Text("Search matches")})
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    FilterChip(selected=category==PhotoReviewDisplayPolicy.Category.ALL,
                        onClick={category=PhotoReviewDisplayPolicy.Category.ALL},label={Text("All photos")})
                    Spacer(Modifier.weight(1f))
                    Text("${visible.size} shown")
                }
                if(category==PhotoReviewDisplayPolicy.Category.SENSITIVE){
                    Text("Minimum sensitive score · not proof of nudity.",style=MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        PhotoReviewDisplayPolicy.SensitiveReviewLevel.values().forEach { level ->
                            FilterChip(selected=sensitiveLevel==level,onClick={sensitiveLevel=level},
                                label={Text(String.format(Locale.ROOT,"%.2f+",level.threshold()))})
                        }
                    }
                }
                if(!readOnly && outside>0)Text(
                    "$outside selected outside this view. Choose All photos or clear selection before moving.",
                    color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                if(category==PhotoReviewDisplayPolicy.Category.SEMANTIC){
                    Text("Ranked by search similarity, not identity or certainty.",style=MaterialTheme.typography.bodySmall)
                    Text("Only the shown ranked suggestions are included by Select shown.",style=MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        PhotoReviewDisplayPolicy.SemanticReviewLimit.values().forEach { limit ->
                            FilterChip(selected=semanticLimit==limit,onClick={semanticLimit=limit},
                                label={Text(if(limit==PhotoReviewDisplayPolicy.SemanticReviewLimit.ALL)"All ranked" else "Top ${limit.max()}")})
                        }
                    }
                }
                if(!readOnly)Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    TextButton(enabled=!transferBusy&&state.scanEnded&&confirmation==null&&visible.any{it.item().source()!=PhotoReviewPolicy.Source.HIDDEN},
                        onClick={onSelection(visible.map{it.item()}.filter{it.source()!=PhotoReviewPolicy.Source.HIDDEN},true)}){Text("Select shown")}
                    TextButton(enabled=!transferBusy&&state.scanEnded&&confirmation==null&&selected.isNotEmpty(),
                        onClick={onSelection(selected.toList(),false)}){Text("Clear selection")}
                }
                if(visible.isEmpty())Text(if(state.scanEnded)"No photos in this view." else "Waiting for results…")
                else LazyVerticalGrid(columns=GridCells.Adaptive(104.dp), modifier=Modifier.fillMaxWidth().heightIn(min=140.dp,max=430.dp),
                    horizontalArrangement=Arrangement.spacedBy(6.dp), verticalArrangement=Arrangement.spacedBy(6.dp)){
                    items(visible,key={it.item().let{i->"${i.source()}:${i.id()}:${i.revision()}"}}){match->
                        val item=match.item()
                        val enabled=authorityCurrent&&!transferBusy&&state.scanEnded&&confirmation==null
                        val selectable=enabled&&!readOnly&&item.source()!=PhotoReviewPolicy.Source.HIDDEN
                        Surface(shape=MaterialTheme.shapes.medium,color=if(item in selected)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant){
                            Column {
                                Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("photo-review-open-${item.id()}")
                                    .clickable(enabled=enabled,onClick={if(loadPhoto!=null)previewItem=item else onProtectedPreview(item)}),contentAlignment=Alignment.Center){
                                    if(loadPhoto!=null)ProtectedReviewImage(item,enabled&&previewItem==null,loadPhoto,decodeSlots,true,
                                        Modifier.fillMaxSize(),ContentScale.Crop,"Open photo")
                                    else Text("Open photo")
                                }
                                Text(when(item.source()){
                                    PhotoReviewPolicy.Source.DEVICE->"Device"
                                    PhotoReviewPolicy.Source.PRIMARY->"Nova Space"
                                    PhotoReviewPolicy.Source.HIDDEN->"Hidden · read-only"
                                },modifier=Modifier.padding(horizontal=6.dp,vertical=3.dp),style=MaterialTheme.typography.labelSmall)
                                if(!readOnly&&item.source()!=PhotoReviewPolicy.Source.HIDDEN) TextButton(
                                    enabled=selectable, onClick={onSelection(listOf(item),item !in selected)},
                                    modifier=Modifier.fillMaxWidth().testTag("photo-review-select-${item.id()}")
                                ){Text(if(item in selected)"Selected ✓" else "Select")}
                            }
                        }
                    }
                }
                if(!readOnly && confirmation==null){
                    Button(modifier=Modifier.fillMaxWidth(),enabled=canMove,
                        onClick={confirmation=PhotoReviewPolicy.Destination.HIDDEN to selected.toSet()}){Text("Review move to Hidden Vault")}
                    if(primaryDestinationAvailable && count>0 && !canChoosePrimary)Text("Nova Space is for ordinary Device photos only. Review sensitive suggestions carefully; verify photos yourself.",style=MaterialTheme.typography.bodySmall)
                    OutlinedButton(modifier=Modifier.fillMaxWidth(),enabled=canMove&&canChoosePrimary,
                        onClick={confirmation=PhotoReviewPolicy.Destination.PRIMARY to selected.toSet()}){Text("Review move to Nova Vault")}
                }else if(!readOnly){
                    val pending=confirmation!!
                    val destination=pending.first
                    Text("Move $count selected photos to " +
                        (if(destination==PhotoReviewPolicy.Destination.HIDDEN)"Hidden Vault?" else "Nova Vault?"))
                    if(destination==PhotoReviewPolicy.Destination.PRIMARY)Text("Confirm that these are ordinary photos. You must enter your independent Nova Space PIN for this transfer only. A low sensitive score is not proof.",style=MaterialTheme.typography.bodySmall)
                    Text(if(selected.all{it.source()==PhotoReviewPolicy.Source.PRIMARY})
                        "After encrypted copies are verified, Nova Space originals move to Recently Deleted. Failed or interrupted originals stay in Nova Space."
                        else "Existing transfer checks must verify encrypted copies before asking to delete originals. A denied deletion leaves the source intact.",
                        style=MaterialTheme.typography.bodySmall)
                    Button(modifier=Modifier.fillMaxWidth(),enabled=canMove&&pending.second==selected&&
                        (destination!=PhotoReviewPolicy.Destination.PRIMARY||canChoosePrimary),onClick={
                        if(pending.second==selected && canMove && (destination!=PhotoReviewPolicy.Destination.PRIMARY||canChoosePrimary)){confirmation=null;onConfirmMove(destination,pending.second)}
                    }){Text("Confirm selected move")}
                    TextButton(onClick={confirmation=null}){Text("Go back")}
                }
            }
        }
    }
    val activePreview=previewItem
    val previewItems=visible.map{it.item()}
    if(activePreview!=null&&loadPhoto!=null&&!transferBusy&&state.scanEnded&&activePreview in previewItems){
        ProtectedReviewSwipePreview(previewItems,activePreview,loadPhoto,decodeSlots,selected,
            canSelect={!readOnly&&it.source()!=PhotoReviewPolicy.Source.HIDDEN&&authorityCurrent},
            onSelect={item->onSelection(listOf(item),item !in selected)},onItem={previewItem=it},onClose={previewItem=null})
    }else if(activePreview!=null){LaunchedEffect(activePreview){previewItem=null}}
}

/** Presets only edit the draft query. An explicit Scan action remains mandatory. */
@Composable internal fun PhotoSearchPresets(onQuery:(String)->Unit){
    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
        TextButton(onClick={onQuery("")}){Text("Sensitive photos")}
        TextButton(onClick={onQuery(PhotoReviewDisplayPolicy.PORTRAIT_QUERY)}){Text("Women’s portraits")}
    }
}

