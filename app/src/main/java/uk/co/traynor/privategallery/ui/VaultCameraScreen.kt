package uk.co.traynor.privategallery.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.video.Quality
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.MainActivity
import uk.co.traynor.privategallery.core.camera.*
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VaultCameraScreen(controller:VaultCameraController,onExit:()->Unit) =
    VaultCameraScreen(controller,onStopAndLock=null,onExit=onExit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VaultCameraScreen(controller:VaultCameraController,onStopAndLock:(()->Unit)?,onExit:()->Unit) {
    val context=LocalContext.current
    val activity=androidx.activity.compose.LocalActivity.current as? MainActivity
    val owner=LocalLifecycleOwner.current
    val scope=rememberCoroutineScope()
    var focusPoint by remember {mutableStateOf<androidx.compose.ui.geometry.Offset?>(null)}
    var focusMessage by remember {mutableStateOf("")}
    var recent by remember {mutableStateOf<android.graphics.Bitmap?>(null)}
    DisposableEffect(recent){val bitmap=recent;onDispose {bitmap?.recycle()}}
    var active by remember {mutableStateOf(false)}
    var black by remember {mutableStateOf(false)}
    var reading by remember {mutableStateOf(false)}
    var initialOpenAttempted by remember {mutableStateOf(false)}
    var permissionRevision by remember {mutableIntStateOf(0)}
    var defaultVideo by remember {mutableStateOf(false)}
    var video by remember {mutableStateOf(false)}
    var front by remember {mutableStateOf(false)}
    var quality by remember {mutableStateOf(Quality.FHD)}
    var audio by remember {mutableStateOf(false)}
    var audioReady by remember {mutableStateOf(false)}
    var audioSaving by remember {mutableStateOf(false)}
    var captureAudio by remember {mutableStateOf(false)}
    var grid by remember {mutableStateOf(false)}
    var fillPreview by remember {mutableStateOf(true)}
    var photoCrop by remember {mutableStateOf(PhotoCrop.ORIGINAL)}
    val landscape=androidx.compose.ui.platform.LocalConfiguration.current.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
    var timerSeconds by remember {mutableIntStateOf(0)}
    var countdown by remember {mutableIntStateOf(0)}
    var photoQuality by remember {mutableIntStateOf(95)}
    var haptics by remember {mutableStateOf(false)}
    var permissionMessage by remember {mutableStateOf("")}
    var details by remember {mutableStateOf(false)}
    var recoveryMessage by remember {mutableStateOf("")}
    var recovering by remember {mutableStateOf(false)}
    val preview=remember {PreviewView(context).apply {implementationMode=PreviewView.ImplementationMode.COMPATIBLE;scaleType=PreviewView.ScaleType.FILL_CENTER}}
    val permissionContract=remember(context) {PrivacyPermissionContract(context.playerActivity() as? uk.co.traynor.privategallery.MainActivity)}
    DisposableEffect(permissionContract) {onDispose {permissionContract.close()}}
    val permission=rememberLauncherForActivityResult(permissionContract) {grants ->
        if(grants.isNotEmpty()&&grants.values.all {it})permissionRevision++
        permissionMessage=if(grants.values.any {!it}) "Permission denied. Silent video needs camera permission only." else "Permission granted. Tap Open camera."
    }
    LaunchedEffect(controller){
        val options=withContext(Dispatchers.IO){runCatching {controller.access.options()}.getOrDefault(CameraOptions())}
        photoQuality=options.photoQuality;quality=listOf(Quality.HD,Quality.FHD,Quality.UHD)[options.videoQuality]
        grid=options.grid;timerSeconds=options.timer;haptics=options.vibration;defaultVideo=options.defaultVideo;video=defaultVideo
        audio=withContext(Dispatchers.IO){runCatching {controller.access.audio()}.getOrDefault(false)};audioReady=true
    }
    LaunchedEffect(audioReady,photoQuality,quality,grid,timerSeconds,haptics,defaultVideo) {
        if(audioReady) {
            val options=CameraOptions(photoQuality,listOf(Quality.HD,Quality.FHD,Quality.UHD).indexOf(quality),grid,timerSeconds,haptics,defaultVideo)
            kotlinx.coroutines.delay(300)
            val result=withContext(Dispatchers.IO){runCatching {controller.access.options(options)}}
            if(result.isFailure&&controller.access.allowed())permissionMessage="Camera preferences could not be saved."
        }
    }
    DisposableEffect(controller){onDispose {activity?.cameraVolumeAction=null;controller.revoke()}}
    DisposableEffect(controller,activity) {
        val manager=context.getSystemService(android.hardware.display.DisplayManager::class.java)
        fun update(){controller.setDisplayRotation(activity?.windowManager?.defaultDisplay?.rotation ?: preview.display?.rotation ?: android.view.Surface.ROTATION_0)}
        val listener=object:android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(id:Int)=update()
            override fun onDisplayRemoved(id:Int)=Unit
            override fun onDisplayChanged(id:Int)=update()
        }
        update();manager.registerDisplayListener(listener,android.os.Handler(android.os.Looper.getMainLooper()))
        onDispose {manager.unregisterDisplayListener(listener)}
    }
    val input by rememberUpdatedState<()->Unit>({
        if(video||black||reading)controller.input(video,captureAudio)
        else controller.photoInput(photoCrop,landscape,captureAudio)
    })
    DisposableEffect(active,black,reading){if(active&&(black||reading))activity?.cameraVolumeAction={input()};onDispose {activity?.cameraVolumeAction=null}}
    val requestedPhotoCrop=if(video||black||reading)PhotoCrop.ORIGINAL else photoCrop
    LaunchedEffect(active,front,video,quality,black,reading,requestedPhotoCrop){
        if(active)controller.bind(owner,if(black||reading)null else preview,video,front,quality,requestedPhotoCrop)
    }
    LaunchedEffect(active,controller.completedRevision) {
        if(active) {
            var owned:android.graphics.Bitmap?=null
            try {
                withContext(Dispatchers.IO){owned=runCatching {controller.access.recentPreview()}.getOrNull()}
                if(controller.access.allowed()){recent=owned;owned=null}
            } finally {owned?.recycle()}
        }
    }
    LaunchedEffect(active,black,reading,front,video) {focusPoint=null;focusMessage=""}
    BackHandler {onExit()}
    fun open() {
        if(!audioReady||audioSaving)return
        val required=mutableListOf(Manifest.permission.CAMERA)
        if(video&&audio)required+=Manifest.permission.RECORD_AUDIO
        val missing=required.filter {ContextCompat.checkSelfPermission(context,it)!=PackageManager.PERMISSION_GRANTED}
        if(missing.isNotEmpty()){permissionContract.launch(permission,missing.toTypedArray());return}
        controller.haptics=haptics;controller.jpegQuality=photoQuality;captureAudio=audio
        if(controller.enter())active=true
    }
    LaunchedEffect(audioReady,permissionRevision) {
        if (audioReady && activity != null && ((!controller.startInSettings&&!initialOpenAttempted) || permissionRevision>0)) { initialOpenAttempted = true; open() }
    }
    fun recover() {
        if(recovering)return
        recovering=true
        scope.launch {
            val message=withContext(Dispatchers.IO) {
                var saved=0;var pending=0
                controller.access.journal.entries().forEach {id ->
                    runCatching {controller.access.recover(id).use {ticket ->
                        if(ticket.hash==null)controller.access.journal.seal(ticket,false,0)
                        else if(ticket.plain.exists())controller.access.journal.seal(ticket,ticket.complete,ticket.duration)
                        if(ticket.complete){controller.access.import(ticket);saved++}else pending++
                    }}.onFailure {pending++}
                }
                "$saved saved to this vault · $pending incomplete or awaiting recovery"
            }
            if(controller.access.allowed())recoveryMessage=message
            recovering=false
        }
    }
    Surface(Modifier.fillMaxSize(),color=if(active&&black)Color.Black else MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if(!active) {
                val security=novaSecurityActions()
                NovaAppHeader("Camera",security?.space,onHome={onExit();security?.home?.invoke()},onLock=security?.lock,onPanic=security?.panic)
            }
            if(active && !reading && !black) {
                val security=novaSecurityActions()
                NovaAppHeader("Camera",security?.space,
                    onHome={onExit();security?.home?.invoke()},onBack=onExit,
                    onLock=security?.lock,onPanic=security?.panic)
                Surface(color=MaterialTheme.colorScheme.surfaceContainer) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal=8.dp),
                        horizontalArrangement=Arrangement.SpaceBetween,
                        verticalArrangement=Arrangement.Center) {
                        if(controller.hasFlash)CameraVisibleFlashButton(video=video,flash=controller.flash,
                            known=controller.flashKnown,pending=controller.flashPending,
                            enabled=controller.bound&&!controller.busy&&countdown==0,onToggle=controller::toggleFlash)
                        TextButton(onClick={timerSeconds=when(timerSeconds){0->3;3->10;else->0}},enabled=!controller.busy&&countdown==0) {
                            Icon(Icons.Default.Timer,null,Modifier.size(18.dp));Spacer(Modifier.width(4.dp))
                            Text(if(timerSeconds==0)"Timer off" else "${timerSeconds}s")
                        }
                        TextButton(onClick={fillPreview=!fillPreview;preview.scaleType=if(fillPreview)PreviewView.ScaleType.FILL_CENTER else PreviewView.ScaleType.FIT_CENTER},enabled=!controller.busy) {
                            Text(if(fillPreview)"Fill" else "Fit")
                        }
                        if(!video)CameraPhotoCropButton(photoCrop,landscape,controller.bound&&!controller.busy&&countdown==0){if(controller.prepareVisibleRebind())photoCrop=it}
                        IconButton(onClick={if(controller.pauseForSettings())active=false},enabled=!controller.busy&&countdown==0) {
                            Icon(Icons.Default.Tune,"Camera modes and settings")
                        }
                    }
                }
                if(!video&&photoCrop!=PhotoCrop.ORIGINAL)Text("Saved photo crop: "+photoCrop.label(landscape)+" · Preview framing unchanged",
                    Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp),
                    style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CameraStopAndLockControl(visible=active&&!reading&&!black,onStopAndLock=onStopAndLock)
            // Concealed capture keeps its minimal exit/status strip and never exposes a preview.
            if(active && black && !reading) Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick=onExit){Icon(Icons.Default.Close,"Stop and exit camera",tint=Color.Gray)}
                Spacer(Modifier.weight(1f))
                if(!controller.busy&&countdown==0)IconButton(onClick={if(controller.pauseForSettings())active=false}) {
                    Icon(Icons.Default.Tune,"Camera modes and settings",tint=Color.Gray)
                }
                Text(if(controller.recordingNow)"REC ${controller.elapsed}s" else controller.status,
                    Modifier.weight(1f),color=Color.DarkGray,style=MaterialTheme.typography.labelSmall)
            }
            if(!active)Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                GalleryPageTitle("Capture to this vault", "Vault Camera")
                Text("Photos and videos stay in ${controller.access.label}. Locking or leaving the app stops capture.",
                    style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                GalleryCard(Modifier.fillMaxWidth()) {
                    GalleryCardHeading("Camera mode")
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected=!black&&!reading,onClick={black=false;reading=false},modifier=Modifier.heightIn(min=48.dp),label={Text("Normal Camera")})
                        FilterChip(selected=black,onClick={black=true;reading=false},modifier=Modifier.heightIn(min=48.dp),label={Text("Black-Screen Camera")})
                        FilterChip(selected=reading,onClick={reading=true;black=false},modifier=Modifier.heightIn(min=48.dp),label={Text("Reading View Camera")})
                    }
                    Text(if(reading) "Original local reading page, without a preview. Choose Photo or Video before entering. Tap the article text for a photo; use the explicit start/stop control for video. Volume Down also captures or starts/stops. Close or Back exits. Android camera/microphone indicators remain visible. Locking stops capture." else if(black)"No preview. Tap the black area or press Volume Down to ${if(video)"start/stop video" else "take a photo"}. Swipe navigation does not capture. Android privacy indicators stay visible."
                        else "Frame your shot with a live preview. Use the capture button to take a photo or start a video.",
                        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(black)Text("Video enters ready, not recording. REC and vibration (if enabled) confirm recording. Close or Android Back stops and exits.",style=MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected=!video,onClick={video=false},modifier=Modifier.heightIn(min=48.dp),label={Text("Photo")})
                        FilterChip(selected=video,onClick={video=true},modifier=Modifier.heightIn(min=48.dp),label={Text("Video")})
                    }
                    OutlinedButton(onClick={front=!front},enabled=controller.canSwitchCamera(front),modifier=Modifier.heightIn(min=48.dp)) {
                        Icon(Icons.Default.Cameraswitch,null,Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if(front)"Front camera" else "Rear camera")
                    }
                }
                if(video)GalleryCard(Modifier.fillMaxWidth()) {
                    GalleryCardHeading("Video settings")
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Record audio",style=MaterialTheme.typography.titleSmall)
                            Text(if(audio)"Audio On · microphone permission required" else "Audio Off · no microphone permission needed",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked=audio,enabled=audioReady&&!audioSaving,modifier=Modifier.semantics {contentDescription="Record audio"},onCheckedChange={enabled->
                            audioSaving=true
                            scope.launch {val result=withContext(Dispatchers.IO){runCatching {controller.access.audio(enabled)}};if(result.isSuccess)audio=enabled else permissionMessage="Audio preference could not be saved.";audioSaving=false}
                        })
                    }
                    HorizontalDivider()
                    Text("Video quality",style=MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        listOf("HD" to Quality.HD,"Full HD" to Quality.FHD,"4K" to Quality.UHD).filter {controller.discoveredFront==front&&it.second in controller.supportedVideoQualities}.forEach {(label,value)->
                            FilterChip(selected=quality==value,onClick={quality=value},modifier=Modifier.heightIn(min=48.dp),label={Text(label)})
                        }
                    }
                    if(controller.discoveredFront!=front||controller.supportedVideoQualities.isEmpty())Text("Open camera to discover supported resolutions.",style=MaterialTheme.typography.bodySmall)
                    Text("Uses the nearest supported quality. No time limit; recording stops at the vault's 2 GiB file limit or storage reserve.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                GalleryCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment=Alignment.CenterVertically) {Text("Camera grid",Modifier.weight(1f));Switch(grid,{grid=it})}
                    Row(verticalAlignment=Alignment.CenterVertically) {Text("Start in video mode",Modifier.weight(1f));Switch(defaultVideo,{defaultVideo=it})}
                    Text("Photo quality",style=MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {listOf(85,95,100).forEach {value->FilterChip(selected=photoQuality==value,onClick={photoQuality=value},label={Text("$value%")})}}
                    Text("Fill previews crop to fit the display; Fit shows the full camera framing. Neither changes capture resolution. Frame-rate selection is unavailable until verified against device capabilities. Resolution choices appear only after hardware discovery.",style=MaterialTheme.typography.bodySmall)
                }
                GalleryCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Capture vibration",style=MaterialTheme.typography.titleSmall)
                            Text("Feel a brief confirmation when capture starts or saves.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked=haptics,onCheckedChange={haptics=it},modifier=Modifier.semantics {contentDescription="Capture vibration"})
                    }
                }
                if(permissionMessage.isNotEmpty())CameraMessage(permissionMessage)
                Button(onClick=::open,enabled=!recovering&&audioReady&&!audioSaving,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                    Icon(Icons.Default.PhotoCamera,null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text("Open camera")
                }
                GalleryCard(Modifier.fillMaxWidth()) {
                    GalleryCardHeading("Saving & recovery")
                    Text("CameraX temporarily writes in private app storage. Verified encrypted saving removes that temporary file. A crash may leave private temporary bytes until authenticated recovery; some interrupted videos cannot be played.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick=::recover,enabled=!recovering,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(recovering)"Recovering…" else "Recover interrupted captures")}
                    TextButton(onClick={details=true},modifier=Modifier.heightIn(min=48.dp)){Text("Recording details")}
                    if(recoveryMessage.isNotEmpty())CameraMessage(recoveryMessage)
                }
            } else {
                if(reading) ReadingCameraView(video,controller.recordingNow,controller.saving,controller.bound,controller.status,controller.elapsed,captureAudio,{input()},onExit)
                else if(black)Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)
                    .semantics {contentDescription=if(video)"Black video capture" else "Black photo capture";stateDescription=if(controller.recordingNow)"Recording" else controller.status
                        onClick(if(controller.recordingNow)"Stop recording" else if(video)"Start recording" else "Take photo"){input();true}}
                    .cameraConcealedTapInput(controller.bound) {input()})
                else {
                    val controls: @Composable () -> Unit = {
                            CameraCaptureControls(
                                video=video,front=front,audio=captureAudio,
                                bound=controller.bound&&(video||controller.boundPhotoCrop==photoCrop),busy=controller.busy||countdown>0||controller.flashPending,
                                saving=controller.saving,recording=controller.recordingNow,flash=controller.flash,
                                hasFlash=false,zoom=controller.zoom,status=if(countdown>0)"Capture in $countdown" else controller.status,elapsed=controller.elapsed,
                                onVideoChange={if(it!=video&&controller.prepareVisibleRebind())video=it},onSwitchCamera={if(controller.canSwitchCamera(front)&&controller.prepareVisibleRebind())front=!front},onCapture={
                                    if(countdown==0) {
                                        if(video||timerSeconds==0)input()
                                        else scope.launch {
                                            try {for(second in timerSeconds downTo 1){if(!controller.access.allowed())break;countdown=second;kotlinx.coroutines.delay(1000)};if(controller.access.allowed())input()}
                                            finally {countdown=0}
                                        }
                                    }
                                },
                                onFlash=controller::toggleFlash,onZoom=controller::changeZoom,
                                zoomPresets=controller.zoomPresets(),onZoomRatio=controller::changeZoomRatio,
                                recentPreview=recent?.takeIf {controller.access.allowed()},
                                exposureRange=controller.exposureRange,exposureIndex=controller.exposureIndex,
                                exposureStep=controller.exposureStep,onExposureIndex=controller::changeExposure,
                                actualZoomRatio=controller.zoomRatio,zoomEnabled=controller.zoomAdjustable,
                                cameraSwitchEnabled=controller.canSwitchCamera(front),
                            )
                        }
                    CameraViewfinderLayout(Modifier.weight(1f).fillMaxWidth(),
                        preview = {
                            AndroidView(factory={preview},modifier=Modifier.fillMaxSize())
                            Box(Modifier.fillMaxSize().pointerInput(controller,active,front,video) {
                                detectTapGestures {point ->
                                    controller.focus(preview,point.x,point.y) {message ->
                                        focusPoint=androidx.compose.ui.geometry.Offset(point.x/preview.width,point.y/preview.height)
                                        focusMessage=message
                                    }
                                }
                            }.semantics {contentDescription="Camera viewfinder. Tap to focus"})
                            CameraFocusOverlay(focusPoint,focusMessage) {focusPoint=null;focusMessage=""}
                            if(grid)androidx.compose.foundation.Canvas(Modifier.fillMaxSize().semantics {contentDescription="Camera grid"}) {
                                for(part in 1..2) {
                                    drawLine(Color.White.copy(alpha=0.4f),androidx.compose.ui.geometry.Offset(size.width*part/3,0f),androidx.compose.ui.geometry.Offset(size.width*part/3,size.height))
                                    drawLine(Color.White.copy(alpha=0.4f),androidx.compose.ui.geometry.Offset(0f,size.height*part/3),androidx.compose.ui.geometry.Offset(size.width,size.height*part/3))
                                }
                            }
                        }, controls = controls)

                }
            }
            if(!active)NovaNativeNavigation(onBack=onExit)
        }
    }
    if(details)CaptureDetails(controller.access,onDismiss={details=false})
}

/** Ordinary visible camera only. Lock authority is separate from capture or exit.
 * Do not wait for finalisation or claim an encrypted-save receipt here. */
@Composable
internal fun CameraStopAndLockControl(visible:Boolean,onStopAndLock:(()->Unit)?) {
    if(!visible||onStopAndLock==null)return
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick=onStopAndLock,modifier=Modifier.heightIn(min=48.dp)) {Text("Stop and lock")}
        Text("Locks now. Pending capture may need recovery after unlock.",
            Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Stable framing: capture controls have their own dock, never obscure the preview. */
@Composable
internal fun CameraViewfinderLayout(modifier: Modifier = Modifier, preview: @Composable () -> Unit, controls: @Composable () -> Unit) {
    BoxWithConstraints(modifier.background(Color.Black)) {
        val landscape=maxWidth>maxHeight
        val dockHeight=maxHeight*0.42f
        val dockWidth=minOf(240.dp,maxWidth*0.38f)
        val viewfinder: @Composable (Modifier) -> Unit = { area ->
            Box(area.testTag("camera-viewfinder"),contentAlignment=Alignment.Center) { preview() }
        }
        val dock: @Composable (Modifier) -> Unit = { area ->
            Surface(area.testTag("camera-capture-dock"),color=Color(0xFF101318),contentColor=Color.White) {
                Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) { controls() }
            }
        }
        if(landscape)Row(Modifier.fillMaxSize()) {
            viewfinder(Modifier.weight(1f).fillMaxHeight())
            dock(Modifier.width(dockWidth).fillMaxHeight())
        } else Column(Modifier.fillMaxSize()) {
            viewfinder(Modifier.weight(1f).fillMaxWidth())
            dock(Modifier.fillMaxWidth().heightIn(max=dockHeight))
        }
    }
}

/** Presentation only. The controller still decides whether a capture input is accepted. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CameraCaptureControls(
    video:Boolean,front:Boolean,audio:Boolean,bound:Boolean,busy:Boolean,saving:Boolean,
    recording:Boolean,flash:Boolean,hasFlash:Boolean,zoom:Float,status:String,elapsed:Long,
    onVideoChange:(Boolean)->Unit,onSwitchCamera:()->Unit,onCapture:()->Unit,
    onFlash:()->Unit,onZoom:(Float)->Unit,
    zoomPresets:List<Float> = listOf(1f),onZoomRatio:((Float)->Unit)? = null,
    recentPreview:android.graphics.Bitmap? = null,
    exposureRange:IntRange? = null,exposureIndex:Int = 0,exposureStep:Float = 0f,
    onExposureIndex:(Int)->Unit = {},
    actualZoomRatio:Float? = null,zoomEnabled:Boolean = true,cameraSwitchEnabled:Boolean = true,
) {
    val modeColors=FilterChipDefaults.filterChipColors(
        containerColor=Color.Black.copy(alpha=0.15f),labelColor=Color.White,
        selectedContainerColor=Color.White,selectedLabelColor=Color.Black,
        disabledLabelColor=Color.White.copy(alpha=0.65f),
    )
    Column(Modifier.fillMaxWidth().padding(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        CameraModeSelector(video,busy,onVideoChange,modeColors)
        FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp,Alignment.CenterHorizontally)) {
            Text(if(front)"Front camera" else "Rear camera",style=MaterialTheme.typography.labelMedium,color=Color.White.copy(alpha=0.85f))
            if(video)Text(if(audio)"Audio On" else "Audio Off",style=MaterialTheme.typography.labelMedium,color=Color.White.copy(alpha=0.85f))
        }
        // Announce state changes, but do not make every elapsed second a live announcement.
        Text(status,Modifier.fillMaxWidth().padding(horizontal=8.dp).semantics {liveRegion=LiveRegionMode.Polite},
            style=MaterialTheme.typography.bodySmall,color=Color.White.copy(alpha=0.85f),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        if(recording)Text("REC ${(elapsed/60).toString().padStart(2,'0')}:${(elapsed%60).toString().padStart(2,'0')}",
            color=Color(0xFFFF7070),style=MaterialTheme.typography.titleMedium,
            modifier=Modifier.semantics {contentDescription="Recording, ${elapsed/60} minutes ${elapsed%60} seconds"})
        if(actualZoomRatio!=null)Text("Zoom "+String.format(java.util.Locale.getDefault(),"%.1f×",actualZoomRatio),
            modifier=Modifier.fillMaxWidth(),style=MaterialTheme.typography.labelMedium,
            textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        if(zoomEnabled&&zoom.isFinite()&&zoom in 0f..1f) {
            // CameraX linearZoom is a normalized field-of-view control, not a fabricated lens ratio.
            Slider(value=zoom,onValueChange=onZoom,enabled=bound&&!busy,
                modifier=Modifier.fillMaxWidth().semantics {contentDescription="Zoom"},
                colors=SliderDefaults.colors(thumbColor=Color.White,activeTrackColor=Color.White,
                    inactiveTrackColor=Color.White.copy(alpha=0.24f),
                    disabledThumbColor=Color.White.copy(alpha=0.38f),
                    disabledActiveTrackColor=Color.White.copy(alpha=0.28f),
                    disabledInactiveTrackColor=Color.White.copy(alpha=0.14f)))
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center) {
                zoomPresets.forEach {ratio->TextButton(onClick={onZoomRatio?.invoke(ratio)},enabled=bound&&!busy&&onZoomRatio!=null,colors=ButtonDefaults.textButtonColors(contentColor=Color.White,disabledContentColor=Color.White.copy(alpha=0.45f))) {Text("${ratio}×")}}
            }
        }

        if(exposureRange!=null) CameraExposureControls(exposureRange,exposureIndex,exposureStep,bound&&!busy,onExposureIndex)
        if(hasFlash)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
            OutlinedIconButton(onClick=onFlash,enabled=!busy,modifier=Modifier.size(48.dp).semantics {stateDescription=if(flash)"On" else "Off"}) {Icon(if(flash)Icons.Default.FlashOn else Icons.Default.FlashOff,"Flash")}
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
            Surface(Modifier.size(48.dp),shape=GalleryTokens.RowShape,color=Color.White.copy(alpha=0.08f)) {
                Box(contentAlignment=Alignment.Center) {
                    if(recentPreview!=null)Image(recentPreview.asImageBitmap(),"Recent encrypted capture",Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
                    else Icon(Icons.Default.PhotoLibrary,"No recent encrypted capture",tint=Color.White.copy(alpha=0.5f),modifier=Modifier.size(24.dp))
                }
            }
            FilledIconButton(onClick=onCapture,enabled=bound&&!saving&&(!busy||recording),colors=IconButtonDefaults.filledIconButtonColors(containerColor=if(video)Color(0xFFD32F2F) else Color.White,contentColor=if(video)Color.White else Color.Black),shape=androidx.compose.foundation.shape.CircleShape,modifier=Modifier.size(72.dp).border(3.dp,Color.White,androidx.compose.foundation.shape.CircleShape).semantics {contentDescription=if(video){if(recording)"Stop recording" else "Start recording"}else "Take photo"}) {
                if(saving) Text("Saving…",style=MaterialTheme.typography.labelSmall)
                else Icon(if(video) {if(recording)Icons.Default.Stop else Icons.Default.Videocam} else Icons.Default.PhotoCamera, null, Modifier.size(36.dp))
            }
            OutlinedIconButton(onClick=onSwitchCamera,enabled=!busy&&cameraSwitchEnabled,modifier=Modifier.size(48.dp).semantics {stateDescription=if(front)"Front camera" else "Rear camera"}) {
                Icon(Icons.Default.Cameraswitch,"Switch camera")
            }

        }
    }
}

/** The visible photo setting and the live video torch are distinct, not optimistic states. */
@Composable
internal fun CameraVisibleFlashButton(video:Boolean,flash:Boolean,known:Boolean,pending:Boolean,enabled:Boolean,onToggle:()->Unit) {
    val reported=if(!known)"Unavailable" else if(flash)"On" else "Off"
    TextButton(onClick=onToggle,enabled=enabled&&known&&!pending,
        modifier=Modifier.heightIn(min=48.dp).semantics {
            contentDescription=if(video)"Video torch" else "Photo flash"
            stateDescription=if(pending)"Changing · reported $reported"
                else if(video)reported else "Flash setting: $reported"
        }) {
        Icon(if(flash)Icons.Default.FlashOn else Icons.Default.FlashOff,null,Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        Text(if(video)"Torch" else "Flash")
    }
}

/** Crops the actual saved JPEG using CameraX; this is not a video mode or a sensor claim. */
@Composable
internal fun CameraPhotoCropButton(crop:PhotoCrop,landscape:Boolean,enabled:Boolean,onChange:(PhotoCrop)->Unit) {
    TextButton(onClick={onChange(crop.next())},enabled=enabled,
        modifier=Modifier.heightIn(min=48.dp).semantics {
            contentDescription="Saved photo crop"
            stateDescription=crop.label(landscape)
        }) {Text("Crop "+crop.label(landscape))}
}

/** Horizontal swipes are confined to the visible mode strip; tapping chips remains supported. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CameraModeSelector(video:Boolean,busy:Boolean,onVideoChange:(Boolean)->Unit,modeColors:SelectableChipColors) {
    val selected by rememberUpdatedState(video)
    val onChange by rememberUpdatedState(onVideoChange)
    val gestures=if(busy)Modifier else Modifier.pointerInput(Unit) {
        var distance=0f
        detectHorizontalDragGestures(
            onDragStart={distance=0f},
            onDragCancel={distance=0f},
            onDragEnd={
                if(kotlin.math.abs(distance)>=48.dp.toPx()){
                    val next=distance<0f
                    if(next!=selected)onChange(next)
                }
            },
            onHorizontalDrag={change,amount->change.consume();distance+=amount}
        )
    }
    FlowRow(Modifier.fillMaxWidth().testTag("camera-mode-strip").then(gestures),
        horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally)) {
        FilterChip(selected=!video,colors=modeColors,onClick={onVideoChange(false)},enabled=!busy,
            modifier=Modifier.heightIn(min=48.dp),label={Text("Photo")})
        FilterChip(selected=video,colors=modeColors,onClick={onVideoChange(true)},enabled=!busy,
            modifier=Modifier.heightIn(min=48.dp),label={Text("Video")})
    }
}

/** Discrete compensation uses the camera's actual EV step, not a fabricated brightness slider. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CameraExposureControls(range:IntRange,index:Int,step:Float,enabled:Boolean,onChange:(Int)->Unit) {
    if(!CameraExposurePolicy.supported(true,range.first,range.last,step))return
    val actual=index.coerceIn(range)
    FlowRow(Modifier.fillMaxWidth().testTag("camera-exposure-controls"),
        horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally),
        verticalArrangement=Arrangement.Center) {
        OutlinedIconButton(onClick={onChange(actual-1)},enabled=enabled&&actual>range.first,
            modifier=Modifier.size(48.dp)){Icon(Icons.Default.Remove,"Decrease exposure")}
        Box(Modifier.heightIn(min=48.dp),contentAlignment=Alignment.Center) {
            Text("Exposure "+String.format(java.util.Locale.UK,"%+.2f EV",actual*step),
                color=Color.White,style=MaterialTheme.typography.labelMedium)
        }
        OutlinedIconButton(onClick={onChange(actual+1)},enabled=enabled&&actual<range.last,
            modifier=Modifier.size(48.dp)){Icon(Icons.Default.Add,"Increase exposure")}
    }
}

@Composable
private fun CameraMessage(message:String) {
    Surface(color=MaterialTheme.colorScheme.surfaceContainerHigh,shape=GalleryTokens.RowShape,modifier=Modifier.fillMaxWidth()) {
        Text(message,Modifier.padding(horizontal=12.dp,vertical=8.dp).semantics {liveRegion=LiveRegionMode.Polite},
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CaptureDetails(access:VaultCaptureAccess,onDismiss:()->Unit) {
    var text by remember {mutableStateOf("Loading…")}
    var integrity by remember {mutableStateOf("Not rechecked this session")}
    var verifying by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(access) {
        val result=withContext(Dispatchers.IO){runCatching {
            val originals=access.recordings().joinToString("\n\n") {item ->
                val parts=item.sourceUri!!.split('|');val date=DateFormat.getDateTimeInstance().format(Date(parts[2].toLong()))
                "Original capture · $date\nDuration: ${parts[3].toLong()/1000}s · ${item.plaintextSize} bytes\nSHA-256 recorded at verified import:\n${item.plaintextSha256.joinToString(""){"%02x".format(it)}}"
            }
            val pending=access.journal.entries().joinToString("\n") {id ->runCatching {access.open(id).use {t->
                "${DateFormat.getDateTimeInstance().format(Date(t.timestamp))} · ${if(t.complete)"Complete, awaiting import" else "Incomplete / recovery required"} · ${t.size} encrypted bytes"
            }}.getOrDefault("Capture requires recovery; original bytes retained")}
            listOf(originals,pending).filter {it.isNotBlank()}.joinToString("\n\n").ifBlank {"No camera recordings in this vault."}
        }.getOrDefault("Unlock this vault to view recording details.")}
        if(access.allowed())text=result
    }
    RecordingDetailsContentDialog(text,integrity,verifying,onVerify={
        verifying=true;scope.launch {
            val result=withContext(Dispatchers.IO){runCatching {access.verifyRecordings()}}
            if(access.allowed())integrity=result.fold({"Verified $it originals: encrypted data and SHA-256 match"},{"Verification did not complete. Media retained."})
            verifying=false
        }
    },onClose=onDismiss)
}
