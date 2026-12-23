package uk.co.traynor.privategallery.core.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import kotlinx.coroutines.*

/** Active foreground camera only. No service, persistent recording or public output URI. */
internal class VaultCameraController(context: Context, val access: VaultCaptureAccess, private val onAuthorityLost:()->Unit = {},val startInSettings:Boolean=false) {
    private val app=context.applicationContext
    private val executor=ContextCompat.getMainExecutor(app)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val gate=CaptureInputGate()
    private val callbacks=CaptureCallbackGate<CaptureJournal.Ticket>()
    private var provider:ProcessCameraProvider?=null
    private var previewUseCase:Preview?=null
    private var displayRotation=android.view.Surface.ROTATION_0
    private var photo:ImageCapture?=null
    private var video:VideoCapture<Recorder>?=null
    private var recording:Recording?=null
    private var camera:Camera?=null
    private var ticket:CaptureJournal.Ticket?=null
    private var revoked=false
    private var bindingGeneration=0
    private var focusGeneration=0L
    private var exposureGeneration=0L
    private var startedAt=0L
    private var boundVideo=false
    var boundPhotoCrop by mutableStateOf(PhotoCrop.ORIGINAL);private set
    private var authorityMonitor: Job?=null
    var entered by mutableStateOf(false);private set
    fun enter():Boolean {
        if(revoked||!access.allowed())return false
        if(authorityMonitor?.isActive!=true)authorityMonitor=scope.launch {
            while(isActive&&!revoked) { delay(100);if(!access.allowed()){onAuthorityLost();revoke();break} }
        }
        entered=true;return true
    }
    /** Settings/permission entry only while idle; no camera use case or capture input survives. */
    fun pauseForSettings(): Boolean {
        if(revoked||busy||!access.allowed())return false
        authorityMonitor?.cancel();authorityMonitor=null
        entered=false;bindingGeneration++;bound=false;clearExposure();clearZoom();clearFlash()
        runCatching {camera?.cameraControl?.enableTorch(false)}
        runCatching {provider?.unbindAll()}
        previewUseCase=null;photo=null;video=null;camera=null
        return true
    }
    var bound by mutableStateOf(false);private set
    var recordingNow by mutableStateOf(false);private set
    var saving by mutableStateOf(false);private set
    var status by mutableStateOf("Ready");private set
    var zoom by mutableFloatStateOf(0f);private set
    var zoomRatio by mutableStateOf<Float?>(null);private set
    var supportedVideoQualities by mutableStateOf<List<Quality>>(emptyList());private set
    var discoveredFront by mutableStateOf<Boolean?>(null);private set
    var frontAvailable by mutableStateOf<Boolean?>(null);private set
    var rearAvailable by mutableStateOf<Boolean?>(null);private set
    var minZoomRatio by mutableFloatStateOf(1f);private set
    var maxZoomRatio by mutableFloatStateOf(1f);private set
    private var zoomSource:LiveData<ZoomState>?=null
    private var zoomObserver:Observer<ZoomState>?=null
    private var zoomRequestGeneration=0L
    val zoomAdjustable get()=zoomRatio!=null&&CameraZoomPolicy.adjustable(minZoomRatio,maxZoomRatio)
    fun zoomPresets():List<Float> = if(!zoomAdjustable)emptyList() else listOf(0.6f,1f,2f,3f).filter {it in minZoomRatio..maxZoomRatio}
    fun canSwitchCamera(front:Boolean):Boolean = (if(front)rearAvailable else frontAvailable)!=false
    /** Invalidate capture synchronously before a visible lens/mode/crop change is composed. */
    fun prepareVisibleRebind():Boolean {
        if(revoked||busy||!entered||!access.allowed())return false
        bound=false;bindingGeneration++;clearExposure();clearZoom();clearFlash()
        runCatching {camera?.cameraControl?.enableTorch(false)}
        runCatching {provider?.unbindAll()}
        previewUseCase=null;camera=null;photo=null;video=null
        status="Switching camera…"
        return true
    }
    private fun clearZoom() {
        zoomRequestGeneration++
        zoomObserver?.let {zoomSource?.removeObserver(it)}
        zoomSource=null;zoomObserver=null
        zoomRatio=null;zoom=0f;minZoomRatio=1f;maxZoomRatio=1f
    }
    private fun zoomCurrent(target:Camera,generation:Int)=CameraZoomPolicy.current(generation,bindingGeneration,
        camera===target,bound,entered,access.allowed(),revoked,previewUseCase!=null,
        ContextCompat.checkSelfPermission(app,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)
    private fun observeZoom(target:Camera,owner:LifecycleOwner,generation:Int) {
        val source=target.cameraInfo.zoomState
        val observer=Observer<ZoomState> {state ->
            if(zoomCurrent(target,generation)) {
                if(state!=null&&CameraZoomPolicy.valid(state.minZoomRatio,state.maxZoomRatio,state.zoomRatio,state.linearZoom)) {
                    minZoomRatio=state.minZoomRatio;maxZoomRatio=state.maxZoomRatio
                    zoomRatio=state.zoomRatio;zoom=state.linearZoom
                } else {zoomRatio=null;zoom=0f;minZoomRatio=1f;maxZoomRatio=1f}
            }
        }
        zoomSource=source;zoomObserver=observer
        source.observe(owner,observer)
    }
    private fun requestZoom(linear:Float?=null,ratio:Float?=null) {
        val target=camera ?: return
        val generation=bindingGeneration
        if(!zoomCurrent(target,generation)||busy||!zoomAdjustable)return
        if(linear!=null&&!CameraZoomPolicy.validLinearRequest(linear))return
        if(ratio!=null&&!CameraZoomPolicy.validRatioRequest(minZoomRatio,maxZoomRatio,ratio))return
        val request=++zoomRequestGeneration
        fun current()=request==zoomRequestGeneration&&zoomCurrent(target,generation)
        val future=runCatching {
            if(linear!=null)target.cameraControl.setLinearZoom(linear) else target.cameraControl.setZoomRatio(requireNotNull(ratio))
        }.getOrElse {if(current())status="Zoom adjustment unavailable";return}
        future.addListener({if(current())runCatching {future.get()}.onFailure {status="Zoom adjustment unavailable"}},executor)
    }
    fun changeZoomRatio(ratio:Float)=requestZoom(ratio=ratio)
    var exposureRange by mutableStateOf<IntRange?>(null);private set
    var exposureIndex by mutableIntStateOf(0);private set
    var exposureStep by mutableFloatStateOf(0f);private set

    private fun clearExposure() {
        exposureGeneration++
        exposureRange=null;exposureIndex=0;exposureStep=0f
    }
    /** Only offer CameraX-confirmed compensation levels for the current visible preview. */
    private fun readExposure(target:Camera, visiblePreview:Boolean) {
        clearExposure()
        if(!visiblePreview)return
        val state=target.cameraInfo.exposureState
        val range=state.exposureCompensationRange
        val step=state.exposureCompensationStep.toFloat()
        if(CameraExposurePolicy.supported(state.isExposureCompensationSupported,range.lower,range.upper,step)) {
            exposureRange=range.lower..range.upper
            exposureIndex=state.exposureCompensationIndex.coerceIn(range.lower,range.upper)
            exposureStep=step
        }
    }
    fun changeExposure(requested:Int) {
        val target=camera ?: return
        val range=exposureRange ?: return
        val generation=bindingGeneration
        val request=++exposureGeneration
        fun current()=CameraExposurePolicy.current(request,exposureGeneration,generation,bindingGeneration,
            camera===target,bound,entered,!busy,access.allowed(),revoked,previewUseCase!=null,
            ContextCompat.checkSelfPermission(app,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)
        if(!current()||requested !in range)return
        val future=runCatching {target.cameraControl.setExposureCompensationIndex(requested)}.getOrElse {
            if(current())status="Exposure adjustment unavailable"
            return
        }
        future.addListener({
            if(current()) {
                runCatching {future.get()}.onSuccess {actual ->
                    if(actual in range){exposureIndex=actual;status="Ready"}
                }.onFailure {status="Exposure adjustment unavailable"}
            }
        },executor)
    }
    var flash by mutableStateOf(false);private set
    var hasFlash by mutableStateOf(false);private set
    var flashKnown by mutableStateOf(false);private set
    var flashPending by mutableStateOf(false);private set
    private var torchSource:LiveData<Int>?=null
    private var torchObserver:Observer<Int>?=null
    private var flashGeneration=0L
    private fun clearFlash() {
        flashGeneration++
        torchObserver?.let {torchSource?.removeObserver(it)}
        torchSource=null;torchObserver=null
        hasFlash=false;flash=false;flashKnown=false;flashPending=false
    }
    private fun flashBindingCurrent(target:Camera,generation:Int)=CameraZoomPolicy.current(generation,bindingGeneration,
        camera===target,bound,entered,access.allowed(),revoked,previewUseCase!=null,
        ContextCompat.checkSelfPermission(app,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)
    private fun readTorchState(state:Int?) {
        flashKnown=state==TorchState.ON||state==TorchState.OFF
        flash=state==TorchState.ON
    }
    private fun readPhotoFlash(target:ImageCapture) {
        flashKnown=target.flashMode==ImageCapture.FLASH_MODE_ON||target.flashMode==ImageCapture.FLASH_MODE_OFF
        flash=target.flashMode==ImageCapture.FLASH_MODE_ON
    }
    private fun observeFlash(target:Camera,owner:LifecycleOwner,generation:Int) {
        hasFlash=target.cameraInfo.hasFlashUnit()
        if(!hasFlash)return
        if(!boundVideo) {
            photo?.let(::readPhotoFlash)
            return
        }
        val source=target.cameraInfo.torchState
        val observer=Observer<Int> {state ->
            if(flashBindingCurrent(target,generation))readTorchState(state)
        }
        torchSource=source;torchObserver=observer
        readTorchState(source.value)
        source.observe(owner,observer)
    }
    var elapsed by mutableLongStateOf(0L);private set
    var completedRevision by mutableIntStateOf(0);private set
    var jpegQuality=95
    var haptics=false
    val busy get()=recordingNow||saving
    fun bind(owner:LifecycleOwner,preview:PreviewView?,isVideo:Boolean,front:Boolean,quality:Quality,crop:PhotoCrop=PhotoCrop.ORIGINAL) {
        if(revoked||busy||!entered||!access.allowed())return
        bound=false;clearExposure();clearZoom();clearFlash()
        val generation=++bindingGeneration
        val future=ProcessCameraProvider.getInstance(app)
        future.addListener({
            if(revoked||generation!=bindingGeneration||!access.allowed())return@addListener
            if(ContextCompat.checkSelfPermission(app,Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){status="Camera permission required";return@addListener}
            runCatching {
                provider=future.get();provider!!.unbindAll()
                frontAvailable=runCatching {provider!!.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)}.getOrNull()
                rearAvailable=runCatching {provider!!.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)}.getOrNull()
                val selector=if(front)CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val uses=mutableListOf<UseCase>()
                previewUseCase=null;photo=null;video=null
                if(preview!=null)uses+=Preview.Builder().setTargetRotation(displayRotation).build().also { previewUseCase=it;it.surfaceProvider=preview.surfaceProvider }
                if(isVideo) {
                    val recorder=Recorder.Builder().setQualitySelector(QualitySelector.from(quality,FallbackStrategy.lowerQualityOrHigherThan(quality))).build()
                    video=VideoCapture.withOutput(recorder).also {it.targetRotation=displayRotation};uses+=video!!
                } else {photo=ImageCapture.Builder().setTargetRotation(displayRotation).setJpegQuality(jpegQuality.coerceIn(80,100)).setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build();uses+=photo!!}
                camera=provider!!.bindToLifecycle(owner,selector,*uses.toTypedArray())
                supportedVideoQualities=QualitySelector.getSupportedQualities(camera!!.cameraInfo);discoveredFront=front
                readExposure(camera!!,preview!=null)
                zoom=0f;boundVideo=isVideo
                boundPhotoCrop=if(!isVideo&&preview!=null)crop else PhotoCrop.ORIGINAL
                bound=true;status="Ready"
                if(preview!=null){
                    observeZoom(camera!!,owner,generation)
                    runCatching {observeFlash(camera!!,owner,generation)}.onFailure {clearFlash()}
                }
            }.onFailure {bound=false;clearExposure();clearZoom();clearFlash();runCatching {provider?.unbindAll()};previewUseCase=null;camera=null;photo=null;video=null;status="Camera unavailable. Check permission or choose the other camera."}
        },executor)
    }
    /** Rotation changes do not rebind or interrupt a live recording; apply to the next capture. */
    fun setDisplayRotation(value:Int) {
        require(value in 0..3)
        if(revoked)return
        displayRotation=value
        if(!busy&&access.allowed()){previewUseCase?.targetRotation=value;photo?.targetRotation=value;video?.targetRotation=value}
    }
    /** Preview coordinates are transformed by CameraX, including crop, rotation and mirroring. */
    fun focus(preview:PreviewView,x:Float,y:Float,onFeedback:(String)->Unit) {
        val target=camera ?: return
        val generation=bindingGeneration
        val request=++focusGeneration
        fun current()=CameraFocusPolicy.current(request,focusGeneration,generation,bindingGeneration,
            camera===target,bound,entered,access.allowed(),revoked,
            ContextCompat.checkSelfPermission(app,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)
        if(!current()||previewUseCase==null||!CameraFocusPolicy.validPoint(x,y,preview.width,preview.height))return
        try {
            val point=preview.meteringPointFactory.createPoint(x,y)
            val action=FocusMeteringAction.Builder(point,FocusMeteringAction.FLAG_AF)
                .setAutoCancelDuration(3,java.util.concurrent.TimeUnit.SECONDS).build()
            if(!target.cameraInfo.isFocusMeteringSupported(action)) {
                if(current())onFeedback("Tap focus unavailable on this camera")
                return
            }
            val future=target.cameraControl.startFocusAndMetering(action)
            if(current())onFeedback("Focusing…")
            future.addListener({
                if(current()) {
                    val result=runCatching {future.get()}
                    onFeedback(result.fold({if(it.isFocusSuccessful)"Focus confirmed" else "Focus not confirmed"},
                        {"Focus unavailable"}))
                }
            },executor)
        } catch(_:Exception) {if(current())onFeedback("Focus unavailable")}
    }
    fun changeZoom(value:Float)=requestZoom(linear=value)
    /** Photo flash is a configured setting; video torch is CameraX-reported state only. */
    fun toggleFlash() {
        val target=camera ?: return
        val generation=bindingGeneration
        if(!CameraFlashPolicy.mayRequest(flashBindingCurrent(target,generation),hasFlash,flashKnown,busy,flashPending))return
        val requested=!flash
        if(!boundVideo) {
            val capture=photo ?: return
            runCatching { capture.flashMode=if(requested)ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF }
                .onSuccess { readPhotoFlash(capture);status="Ready" }
                .onFailure { status="Photo flash setting unavailable" }
            return
        }
        val request=++flashGeneration
        fun current()=CameraFlashPolicy.mayComplete(request,flashGeneration,flashBindingCurrent(target,generation))
        flashPending=true
        val future=runCatching {target.cameraControl.enableTorch(requested)}.getOrElse {
            if(current()){flashPending=false;readTorchState(target.cameraInfo.torchState.value);status="Video torch adjustment unavailable"}
            return
        }
        future.addListener({
            if(current()) {
                flashPending=false
                readTorchState(target.cameraInfo.torchState.value)
                runCatching {future.get()}.onSuccess {
                    status=if(flashKnown&&flash==requested)"Ready" else "Video torch change not confirmed"
                }.onFailure {status="Video torch adjustment unavailable"}
            }
        },executor)
    }
    /** Selected crop is applied only to the ordinary visible photo output, never video or preview-free capture. */
    fun photoInput(crop:PhotoCrop,landscape:Boolean,audio:Boolean) {
        if(revoked||busy||!bound||!entered||!access.allowed()||boundVideo||previewUseCase==null||crop!=boundPhotoCrop)return
        if(ContextCompat.checkSelfPermission(app,Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return
        if(crop!=PhotoCrop.ORIGINAL) {
            val capture=photo ?: return
            // CameraX expresses its JPEG crop in the target-rotation coordinate frame.
            setDisplayRotation(displayRotation)
            if(runCatching {capture.setCropAspectRatio(android.util.Rational(crop.width(landscape),crop.height(landscape)))}.isFailure) {
                status="Photo crop unavailable. Original was not captured."
                return
            }
        }
        captureInput(false,audio)
    }
    fun input(isVideo:Boolean,audio:Boolean) {
        if(!isVideo&&boundPhotoCrop!=PhotoCrop.ORIGINAL)return
        captureInput(isVideo,audio)
    }
    private fun captureInput(isVideo:Boolean,audio:Boolean) {
        if(revoked||!bound||!access.allowed()||isVideo!=boundVideo)return
        if(!recordingNow&&(flashPending||ContextCompat.checkSelfPermission(app,Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED))return
        if(isVideo&&recordingNow) {
            if(SystemClock.elapsedRealtime()-startedAt>=500){recordingNow=false;saving=true;status="Finalising";recording?.stop()}
            return
        }
        setDisplayRotation(displayRotation)
        if(!gate.begin(SystemClock.elapsedRealtime()))return
        val microphone=ContextCompat.checkSelfPermission(app,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
        if(isVideo&&!CaptureInputGate.audioAllowed(audio,microphone)){gate.finished(SystemClock.elapsedRealtime());status="Microphone permission required for Audio On. Choose Audio Off for silent video.";return}
        val current=runCatching {access.create(if(isVideo)"video/mp4" else "image/jpeg",isVideo&&audio)}.getOrElse {gate.finished(SystemClock.elapsedRealtime());status="Cannot start capture. Check storage and unlock status.";return}
        if(!callbacks.begin(current)){current.close();revoke();onAuthorityLost();return}
        ticket=current
        if(isVideo) {
            try {
                val pending=checkNotNull(video).output.prepareRecording(app,FileOutputOptions.Builder(current.plain)
                    .setFileSizeLimit(2L*1024*1024*1024-1024*1024).build())
                if(audio)pending.withAudioEnabled()
                saving=true;status="Starting recording"
                recording=pending.start(executor) callback@{event ->
                    when(event) {
                        is VideoRecordEvent.Start -> {
                            if(!callbacks.eventCurrent(current))return@callback
                            if(revoked) {recordingNow=false;releaseCameraHardware(lateStart=true)}
                            else if(!access.allowed()){onAuthorityLost();revoke()}
                            else {saving=false;recordingNow=true;startedAt=SystemClock.elapsedRealtime();status="Recording";vibrate()}
                        }
                        is VideoRecordEvent.Status -> {
                            if(!callbacks.eventCurrent(current)||revoked)return@callback
                            if(!access.allowed()){onAuthorityLost();revoke();return@callback}
                            elapsed=event.recordingStats.recordedDurationNanos/1_000_000_000L
                            if(current.plain.parentFile!!.usableSpace < current.plain.length()+32L*1024*1024 && !saving){saving=true;recordingNow=false;status="Storage reserve reached; finalising";recording?.stop()}}
                        is VideoRecordEvent.Finalize -> {
                            val usableError=event.error in setOf(VideoRecordEvent.Finalize.ERROR_NONE,VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE,VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED,VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE)
                            finish(current,usableError)
                        }
                    }
                }
            }catch(_:Exception){finish(current,false)}
        } else {
            saving=true;status="Capturing"
            try {checkNotNull(photo).takePicture(ImageCapture.OutputFileOptions.Builder(current.plain).build(),executor,object:ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output:ImageCapture.OutputFileResults){finish(current,true)}
                override fun onError(exception:ImageCaptureException){finish(current,false)}
            })}catch(_:Exception){finish(current,false)}
        }
    }
    private fun finish(current:CaptureJournal.Ticket,reportedComplete:Boolean) {
        if(ticket!==current||!callbacks.claimFinalize(current))return
        recording=null;recordingNow=false;saving=true
        scope.launch {
            var retired=false
            var completedStatus:String?=null
            val result=try {withContext(Dispatchers.IO) {runCatching {
                val duration=if(current.mime.startsWith("video/")) videoDuration(current.plain.absolutePath) else 0L
                val valid=if(current.mime.startsWith("video/"))runCatching { uk.co.traynor.privategallery.core.browser.v2.VideoFileValidator.inspect(current.plain,current.mime,current.audio); duration>0 }.getOrDefault(false) else BitmapFactory.Options().let {o->o.inJustDecodeBounds=true;BitmapFactory.decodeFile(current.plain.absolutePath,o);o.outWidth>0&&o.outHeight>0}
                access.journal.seal(current,reportedComplete&&valid,duration)
                if(current.complete&&access.allowed())access.import(current) else null
            }}.also{outcome->
                completedStatus=when {outcome.isFailure->"Capture needs recovery. Retained bytes were not deleted.";outcome.getOrNull()!=null->"Saved encrypted";else->"Encrypted capture retained. Unlock this vault to recover."}
            }} finally {
                current.close()
                if(ticket===current&&callbacks.finish(current)){
                    ticket=null;retired=true
                    // Observers must never see a completed revision with the previous Finalising status.
                    completedStatus?.let{status=it}
                    saving=false;gate.finished(SystemClock.elapsedRealtime());completedRevision++
                    CaptureCompletionEvents.completed()
                    runCatching {setDisplayRotation(displayRotation)}
                }
            }
            if(!retired)return@launch
            if(result.getOrNull()!=null)vibrate()
            if(revoked)scope.cancel()
        }
    }
    /** Inputs close synchronously; CameraX callback seals using only the capture-only key. */
    fun revoke() {
        if(revoked)return
        // Revoke authorization before any fallible platform call. A stop failure must not
        // bypass unbind, journal recovery, or the Activity's full lock sequence.
        revoked=true;access.revoke();gate.revoke();bindingGeneration++;bound=false;recordingNow=false
        CameraRevocationCleanup.attemptAll(
            Runnable {clearExposure()},Runnable {clearZoom()},Runnable {clearFlash()}
        )
        releaseCameraHardware()
        if(ticket==null)scope.cancel()
    }
    private fun releaseCameraHardware(lateStart:Boolean=false) {
        val failures=CameraRevocationCleanup.attemptAll(
            Runnable {recording?.stop()},
            Runnable {if(!lateStart)camera?.cameraControl?.enableTorch(false)},
            Runnable {
                if(lateStart) {
                    // The process provider may now belong to a newer authenticated controller.
                    // Retry only this controller's use cases, never another controller's.
                    val owned=listOfNotNull<UseCase>(previewUseCase,photo,video).toTypedArray()
                    if(owned.isNotEmpty())provider?.unbind(*owned)
                } else provider?.unbindAll()
            }
        )
        if(failures>0)android.util.Log.w("VaultCameraController","Camera release reported an error; recovery may be required.")
    }
    private fun vibrate(){if(haptics&&!revoked){(app.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)?.vibrate(android.os.VibrationEffect.createOneShot(30,android.os.VibrationEffect.DEFAULT_AMPLITUDE))}}
    companion object {
        fun videoDuration(path:String):Long = runCatching {MediaMetadataRetriever().let {r->try{r.setDataSource(path);r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0}finally{r.release()}}}.getOrDefault(0)
    }
}
