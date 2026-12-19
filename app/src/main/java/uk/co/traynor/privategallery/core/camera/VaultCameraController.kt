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
import kotlinx.coroutines.*

/** Active foreground camera only. No service, persistent recording or public output URI. */
internal class VaultCameraController(context: Context, val access: VaultCaptureAccess, private val onAuthorityLost:()->Unit = {},val startInSettings:Boolean=false) {
    private val app=context.applicationContext
    private val executor=ContextCompat.getMainExecutor(app)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val gate=CaptureInputGate()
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
        entered=false;bindingGeneration++;bound=false;clearExposure()
        camera?.cameraControl?.enableTorch(false);provider?.unbindAll()
        previewUseCase=null;photo=null;video=null;camera=null
        return true
    }
    var bound by mutableStateOf(false);private set
    var recordingNow by mutableStateOf(false);private set
    var saving by mutableStateOf(false);private set
    var status by mutableStateOf("Ready");private set
    var zoom by mutableFloatStateOf(0f);private set
    var supportedVideoQualities by mutableStateOf<List<Quality>>(emptyList());private set
    var minZoomRatio by mutableFloatStateOf(1f);private set
    var maxZoomRatio by mutableFloatStateOf(1f);private set
    fun zoomPresets():List<Float> = listOf(0.6f,1f,2f,3f).filter {it>=minZoomRatio&&it<=maxZoomRatio}
    fun changeZoomRatio(ratio:Float) {
        val state=camera?.cameraInfo?.zoomState?.value ?: return
        if(!revoked&&bound&&access.allowed()&&ratio in state.minZoomRatio..state.maxZoomRatio) {
            camera?.cameraControl?.setZoomRatio(ratio)
        }
    }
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
    var elapsed by mutableLongStateOf(0L);private set
    var completedRevision by mutableIntStateOf(0);private set
    var jpegQuality=95
    var haptics=false
    val busy get()=recordingNow||saving
    fun bind(owner:LifecycleOwner,preview:PreviewView?,isVideo:Boolean,front:Boolean,quality:Quality,crop:PhotoCrop=PhotoCrop.ORIGINAL) {
        if(revoked||busy||!entered||!access.allowed())return
        bound=false;clearExposure()
        val generation=++bindingGeneration
        val future=ProcessCameraProvider.getInstance(app)
        future.addListener({
            if(revoked||generation!=bindingGeneration||!access.allowed())return@addListener
            runCatching {
                provider=future.get();provider!!.unbindAll()
                val selector=if(front)CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val uses=mutableListOf<UseCase>()
                previewUseCase=null;photo=null;video=null
                if(preview!=null)uses+=Preview.Builder().setTargetRotation(displayRotation).build().also { previewUseCase=it;it.surfaceProvider=preview.surfaceProvider }
                if(isVideo) {
                    val recorder=Recorder.Builder().setQualitySelector(QualitySelector.from(quality,FallbackStrategy.lowerQualityOrHigherThan(quality))).build()
                    video=VideoCapture.withOutput(recorder).also {it.targetRotation=displayRotation};uses+=video!!
                } else {photo=ImageCapture.Builder().setTargetRotation(displayRotation).setJpegQuality(jpegQuality.coerceIn(80,100)).setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build();uses+=photo!!}
                camera=provider!!.bindToLifecycle(owner,selector,*uses.toTypedArray())
                camera!!.cameraInfo.zoomState.value?.let {minZoomRatio=it.minZoomRatio;maxZoomRatio=it.maxZoomRatio}
                supportedVideoQualities=QualitySelector.getSupportedQualities(camera!!.cameraInfo)
                readExposure(camera!!,preview!=null)
                hasFlash=camera!!.cameraInfo.hasFlashUnit();flash=false;zoom=0f;boundVideo=isVideo
                boundPhotoCrop=if(!isVideo&&preview!=null)crop else PhotoCrop.ORIGINAL
                bound=true;status="Ready"
            }.onFailure {bound=false;clearExposure();status="Camera unavailable. Check permission or choose the other camera."}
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
    fun changeZoom(value:Float){if(!revoked&&bound&&access.allowed()){zoom=value.coerceIn(0f,1f);camera?.cameraControl?.setLinearZoom(zoom)}}
    fun toggleFlash(){if(!busy&&!revoked&&hasFlash&&access.allowed()){flash=!flash;photo?.flashMode=if(flash)ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF; if(video!=null)camera?.cameraControl?.enableTorch(flash)}}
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
        if(isVideo&&recordingNow) {
            if(SystemClock.elapsedRealtime()-startedAt>=500){recordingNow=false;saving=true;status="Finalising";recording?.stop()}
            return
        }
        setDisplayRotation(displayRotation)
        if(!gate.begin(SystemClock.elapsedRealtime()))return
        val microphone=ContextCompat.checkSelfPermission(app,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
        if(isVideo&&!CaptureInputGate.audioAllowed(audio,microphone)){gate.finished(SystemClock.elapsedRealtime());status="Microphone permission required for Audio On. Choose Audio Off for silent video.";return}
        val current=runCatching {access.create(if(isVideo)"video/mp4" else "image/jpeg",isVideo&&audio)}.getOrElse {gate.finished(SystemClock.elapsedRealtime());status="Cannot start capture. Check storage and unlock status.";return}
        ticket=current
        if(isVideo) {
            try {
                val pending=checkNotNull(video).output.prepareRecording(app,FileOutputOptions.Builder(current.plain)
                    .setFileSizeLimit(2L*1024*1024*1024-1024*1024).build())
                if(audio)pending.withAudioEnabled()
                saving=true;status="Starting recording"
                recording=pending.start(executor) {event ->
                    when(event) {
                        is VideoRecordEvent.Start -> {saving=false;recordingNow=!revoked;startedAt=SystemClock.elapsedRealtime();status="Recording";vibrate();if(revoked)recording?.stop()}
                        is VideoRecordEvent.Status -> {elapsed=event.recordingStats.recordedDurationNanos/1_000_000_000L
                            if(current.plain.parentFile!!.usableSpace < current.plain.length()+32L*1024*1024 && !saving){saving=true;recordingNow=false;status="Storage reserve reached; finalising";recording?.stop()}}
                        is VideoRecordEvent.Finalize -> {
                            recording=null;recordingNow=false;saving=true
                            val usableError=event.error in setOf(VideoRecordEvent.Finalize.ERROR_NONE,VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE,VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED,VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE)
                            finish(current,usableError)
                        }
                    }
                }
            }catch(_:Exception){recording=null;recordingNow=false;finish(current,false)}
        } else {
            saving=true;status="Capturing"
            try {checkNotNull(photo).takePicture(ImageCapture.OutputFileOptions.Builder(current.plain).build(),executor,object:ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output:ImageCapture.OutputFileResults){finish(current,true)}
                override fun onError(exception:ImageCaptureException){finish(current,false)}
            })}catch(_:Exception){finish(current,false)}
        }
    }
    private fun finish(current:CaptureJournal.Ticket,reportedComplete:Boolean) {
        scope.launch {
            val result=withContext(Dispatchers.IO) {runCatching {
                val duration=if(current.mime.startsWith("video/")) videoDuration(current.plain.absolutePath) else 0L
                val valid=if(current.mime.startsWith("video/"))runCatching { uk.co.traynor.privategallery.core.browser.v2.VideoFileValidator.inspect(current.plain,current.mime,current.audio); duration>0 }.getOrDefault(false) else BitmapFactory.Options().let {o->o.inJustDecodeBounds=true;BitmapFactory.decodeFile(current.plain.absolutePath,o);o.outWidth>0&&o.outHeight>0}
                access.journal.seal(current,reportedComplete&&valid,duration)
                if(current.complete&&access.allowed())access.import(current) else null
            }}
            current.close();if(ticket===current)ticket=null
            saving=false;setDisplayRotation(displayRotation);gate.finished(SystemClock.elapsedRealtime());completedRevision++
            CaptureCompletionEvents.completed()
            status=when {result.isFailure->"Capture needs recovery. Retained bytes were not deleted.";result.getOrNull()!=null->"Saved encrypted";else->"Encrypted capture retained. Unlock this vault to recover."}
            if(result.getOrNull()!=null)vibrate()
            if(revoked)scope.cancel()
        }
    }
    /** Inputs close synchronously; CameraX callback seals using only the capture-only key. */
    fun revoke() {
        if(revoked)return
        revoked=true;access.revoke();gate.revoke();bindingGeneration++;bound=false;clearExposure()
        recording?.stop();recordingNow=false
        camera?.cameraControl?.enableTorch(false);provider?.unbindAll()
        if(ticket==null)scope.cancel()
    }
    private fun vibrate(){if(haptics&&!revoked){(app.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)?.vibrate(android.os.VibrationEffect.createOneShot(30,android.os.VibrationEffect.DEFAULT_AMPLITUDE))}}
    companion object {
        fun videoDuration(path:String):Long = runCatching {MediaMetadataRetriever().let {r->try{r.setDataSource(path);r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0}finally{r.release()}}}.getOrDefault(0)
    }
}
