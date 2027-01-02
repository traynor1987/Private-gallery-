package uk.co.traynor.privategallery.core.photointelligence

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.*
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.UserManager
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.*
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.*

/** Nonexported, explicitly owner-launched device-only workspace. A fresh device
 * credential and exact local system-picker result are required on each launch.
 * Temporary OS read grants only; no retained authority on process death. */
class PhotoDeviceBackgroundActivity : Activity() {
    companion object {
        private val launchUntil=AtomicLong(0)
        private val active=AtomicReference<PhotoDeviceBackgroundActivity?>(null)
        internal fun launch(context:Context,authorized:()->Boolean):Boolean {
            if(!authorized()||active.get()!=null)return false
            val now=SystemClock.elapsedRealtime()
            val previous=launchUntil.get()
            if(previous>now||!launchUntil.compareAndSet(previous,now+5_000))return false
            return try {
                check(authorized())
                context.startActivity(Intent(context,PhotoDeviceBackgroundActivity::class.java))
                true
            }catch(_:Exception){launchUntil.set(0);false}
        }
        private const val AUTH=710
        private const val PICK=711
        private const val TTL=5*60*1000L
    }
    private val stopped=AtomicBoolean(false)
    private val eraseRequired=AtomicBoolean(false)
    private val worker=Executors.newSingleThreadExecutor()
    private var stage=0
    private var authorizedUntil=0L
    private var receiverRegistered=false
    @Volatile private var deadline=0L
    @Volatile private var selection:List<Uri> = emptyList()
    @Volatile private var index:PhotoDeviceTemporaryIndex?=null
    @Volatile private var resumed=false
    private lateinit var body:LinearLayout
    private lateinit var status:TextView
    private var preview:Bitmap?=null
    private var previewView:ImageView?=null
    private val timer=Handler(Looper.getMainLooper())
    private val expire=Runnable{finishTask()}
    private val keyguard get()=getSystemService(KeyguardManager::class.java)
    private val screenOff=object:BroadcastReceiver(){
        override fun onReceive(context:Context?,intent:Intent?){if(intent?.action==Intent.ACTION_SCREEN_OFF)finishTask()}
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.setHideOverlayWindows(true)
        val ticket=launchUntil.getAndSet(0)
        if(savedInstanceState!=null||ticket<=SystemClock.elapsedRealtime()||keyguard?.isDeviceSecure!=true||!active.compareAndSet(null,this)){
            finishTask();return
        }
        registerReceiver(screenOff,IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED)
        receiverRegistered=true
        show("Temporary offline photo index")
        paragraph("Choose up to 16 local device photos. After confirming, they may be processed while this screen is in the background for up to five minutes. Only device photos are accessed. Nothing is uploaded. Encrypted progress may survive screen lock, expiry or process exit, but cannot restore permissions. To resume, authenticate anew and reselect the exact same photos. Stop and clear deletes the checkpoint. Keep this screen open or return to search.")
        button("Authenticate and choose photos"){
            if(stage!=0)return@button
            val auth=keyguard?.createConfirmDeviceCredentialIntent("Confirm offline photo task","Confirm with your Android device credential")
            if(auth==null){finishTask();return@button}
            stage=1
            try{startActivityForResult(auth,AUTH)}catch(_:Exception){finishTask()}
        }
        button("Cancel"){finishTask()}
    }
    @Deprecated("Framework credential/picker result is bounded to this Activity instance.")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(stopped.get())return
        if(requestCode==AUTH&&stage==1&&resultCode==RESULT_OK&&keyguard?.isDeviceLocked==false){
            stage=-1
            authorizedUntil=SystemClock.elapsedRealtime()+TTL
            show("Device credential confirmed")
            paragraph("Choose local photos to start or resume. Clearing existing progress does not require selecting originals.")
            button("Choose local photos"){
                if(stage!=-1||authorizedUntil<=SystemClock.elapsedRealtime()||keyguard?.isDeviceLocked!=false){finishTask();return@button}
                stage=2
                val limit=min(PhotoDeviceTemporaryIndex.MAX,MediaStore.getPickImagesMaxLimit())
                val picker=Intent(MediaStore.ACTION_PICK_IMAGES).apply{
                    type="image/*"
                    putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                    if(limit>1)putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX,limit)
                }
                try{startActivityForResult(picker,PICK)}catch(_:Exception){finishTask()}
            }
            button("Clear existing encrypted progress"){
                if(stage==-1&&authorizedUntil>SystemClock.elapsedRealtime()&&keyguard?.isDeviceLocked==false)clearAndFinish()
                else finishTask()
            }
            button("Cancel"){finishTask()}
        }else if(requestCode==PICK&&stage==2&&resultCode==RESULT_OK&&data!=null&&keyguard?.isDeviceLocked==false&&authorizedUntil>SystemClock.elapsedRealtime()){
            val chosen=data.clipData?.let{clip->(0 until clip.itemCount).mapNotNull{clip.getItemAt(it).uri}}
                ?:listOfNotNull(data.data)
            val local=Regex("content://media/picker/[0-9]+/com\\.android\\.providers\\.media\\.photopicker/media/[0-9]+")
            if(chosen.isEmpty()||chosen.size>PhotoDeviceTemporaryIndex.MAX||chosen.distinct().size!=chosen.size||
                chosen.any{!local.matches(it.toString())||!exactGrant(it)}){
                finishTask();return
            }
            selection=chosen.sortedBy{it.toString()};stage=3
            show("Confirm offline photo task")
            paragraph("Index exactly ${chosen.size} selected photos? Originals are never moved or removed. Resume requires the same selected photos, unchanged bytes, matching verified models and fresh authority. Starting new replaces previous encrypted progress.")
            fun start(resume:Boolean){
                if(stage==3&&!stopped.get()&&resumed&&keyguard?.isDeviceLocked==false&&
                    authorizedUntil>SystemClock.elapsedRealtime()&&selection.all(::exactGrant)){
                    deadline=min(SystemClock.elapsedRealtime()+TTL,authorizedUntil)
                    stage=4;begin(resume)
                }else finishTask()
            }
            button("Start new encrypted index"){start(false)}
            button("Resume encrypted progress"){start(true)}
            button("Clear existing encrypted progress"){
                if(stage==3&&authorizedUntil>SystemClock.elapsedRealtime()&&keyguard?.isDeviceLocked==false)clearAndFinish() else finishTask()
            }
            button("Cancel"){finishTask()}
        }else finishTask()
    }
    private fun exactGrant(uri:Uri):Boolean=try {
        // checkUriPermission is the explicit URI grant check, not broad media permission.
        checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED &&
            checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_WRITE_URI_PERMISSION)!=PackageManager.PERMISSION_GRANTED &&
            contentResolver.persistedUriPermissions.none{it.uri==uri}
    }catch(_:Exception){false}
    private fun live():Boolean=try {
        if(stopped.get()||deadline<=SystemClock.elapsedRealtime()||keyguard?.isDeviceLocked!=false||
            getSystemService(UserManager::class.java)?.isUserUnlocked!=true||selection.isEmpty())false
        else if(!selection.all(::exactGrant)){revokeCheckpoint();false}else true
    }catch(_:Exception){false}
    private fun revokeCheckpoint(){
        eraseRequired.set(true);stopped.set(true);index?.retire()
        try{PhotoDeviceDiskCheckpoint.clear(applicationContext);eraseRequired.set(false)}
        catch(_:Exception){/* clearAndFinish retries/reports; task cannot continue */}
    }
    private fun requireSameBytes(first:ByteArray,second:ByteArray){
        if(!MessageDigest.isEqual(first,second)){revokeCheckpoint();error("Photo revision changed")}
    }
    private fun requireLive(){if(!live()){stopped.set(true);error("Offline task ended")}}
    private fun thermal(){
        requireLive()
        check((getSystemService(PowerManager::class.java)?.currentThermalStatus?:Int.MAX_VALUE)<PowerManager.THERMAL_STATUS_SEVERE)
        val battery=getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?:-1
        check(battery in 20..100)
    }
    private fun read(uri:Uri):ByteArray {
        requireLive();check(uri in selection&&exactGrant(uri))
        val buffer=ByteArray(PhotoDeviceTemporaryIndex.MAX_BYTES+1)
        try {
            var length=0
            checkNotNull(contentResolver.openInputStream(uri)).use{input->
                while(length<buffer.size){
                    requireLive()
                    val count=input.read(buffer,length,min(65536,buffer.size-length))
                    if(count<0)break
                    check(count>0);length+=count
                }
            }
            requireLive();check(length in 1..PhotoDeviceTemporaryIndex.MAX_BYTES&&exactGrant(uri))
            return buffer.copyOf(length)
        }catch(failure:Exception){if(live())revokeCheckpoint();throw failure}
        finally{buffer.fill(0)}
    }
    private fun digest(uri:Uri):ByteArray{
        val bytes=read(uri)
        return try{MessageDigest.getInstance("SHA-256").digest(bytes)}finally{bytes.fill(0)}
    }
    private fun decoded(bytes:ByteArray):Bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))){decoder,info,_->
        requireLive()
        val w=info.size.width;val h=info.size.height
        check(w>0&&h>0&&max(w,h).toLong()<=16L*min(w,h))
        val ratio=min(1.0,1024.0/max(w,h))
        decoder.setTargetSize(max(1,(w*ratio).roundToInt()),max(1,(h*ratio).roundToInt()))
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE;decoder.isMutableRequired=true
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
    }
    private fun pixels(source:Bitmap,side:Int,crop:Boolean):IntArray{
        val output=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
        try{
            val canvas=Canvas(output);canvas.drawColor(Color.WHITE)
            val edge=min(source.width,source.height)
            val rect=if(crop)Rect((source.width-edge)/2,(source.height-edge)/2,(source.width+edge)/2,(source.height+edge)/2)
                else Rect(0,0,source.width,source.height)
            canvas.drawBitmap(source,rect,Rect(0,0,side,side),Paint(Paint.FILTER_BITMAP_FLAG))
            return IntArray(side*side).also{output.getPixels(it,0,side,0,0,side,side)}
        }finally{output.eraseColor(Color.BLACK);output.recycle()}
    }
    private fun begin(resume:Boolean){
        show("Indexing selected photos")
        paragraph("Processing only the selected local photos. You can leave this screen and return before expiry; Android may end a background process.")
        button("Pause and retain encrypted progress"){finishTask()}
        button("Stop and clear"){clearAndFinish()}
        timer.postDelayed(expire,max(1L,deadline-SystemClock.elapsedRealtime()))
        worker.execute {
            try{
                thermal()
                val owned=PhotoDeviceTemporaryIndex(selection.map{it.toString()},::live)
                index=owned
                AndroidPhotoOnnxEngine.open(assets).use{engine->
                    requireLive()
                    val checkpoint=PhotoDeviceDiskCheckpoint.open(applicationContext,selection.map{it.toString()},resume,::live)
                    for((n,uri) in selection.withIndex()){
                        thermal()
                        val bytes=read(uri)
                        val original=MessageDigest.getInstance("SHA-256").digest(bytes)
                        val saved=try{checkpoint.restore(n,original)}catch(failure:Throwable){
                            bytes.fill(0);original.fill(0);if(live())revokeCheckpoint();throw failure
                        }
                        if(saved!=null){
                            try{
                                val latest=digest(uri)
                                try{
                                    requireSameBytes(original,latest)
                                    owned.put(uri.toString(),original,saved.vector(),saved.sensitive())
                                    requireLive()
                                }finally{latest.fill(0)}
                            }finally{saved.close();bytes.fill(0);original.fill(0)}
                            runOnUiThread{if(!stopped.get())status.text="Verified ${n+1} of ${selection.size} photos"}
                            continue
                        }
                        var image:Bitmap?=null
                        var sem:IntArray?=null;var sens:IntArray?=null
                        var semTensor:FloatArray?=null;var sensTensor:FloatArray?=null
                        var semantic:PhotoInferenceSession.Embeddings?=null;var logits:FloatArray?=null
                        var latest:ByteArray?=null
                        try{
                            val bitmap=decoded(bytes);image=bitmap
                            requireLive()
                            val s=pixels(bitmap,224,true);sem=s
                            val z=pixels(bitmap,384,false);sens=z
                            val st=PhotoModelMath.clipPixels(s);semTensor=st
                            val zt=PhotoModelMath.marqoPixels(z);sensTensor=zt
                            requireLive();val row=engine.sensitive(zt);logits=row
                            requireLive();val vector=engine.semantic(st,"a photograph");semantic=vector
                            requireLive();val currentDigest=digest(uri);latest=currentDigest
                            requireSameBytes(original,currentDigest)
                            val score=PhotoModelMath.sensitiveProbability(row)
                            requireLive();checkpoint.put(n,original,vector.image(),score)
                            requireLive();owned.put(uri.toString(),original,vector.image(),score)
                            requireLive()
                        }finally{
                            bytes.fill(0);original.fill(0);latest?.fill(0)
                            image?.let{it.eraseColor(Color.BLACK);it.recycle()}
                            sem?.fill(0);sens?.fill(0);semTensor?.fill(0f);sensTensor?.fill(0f);logits?.fill(0f)
                            semantic?.image()?.fill(0f);semantic?.text()?.fill(0f)
                        }
                        runOnUiThread{if(!stopped.get())status.text="Indexed ${n+1} of ${selection.size} photos"}
                    }
                }
                requireLive()
                runOnUiThread{if(live()){stage=5;searchUi()}else finishTask()}
            }catch(_:Throwable){runOnUiThread{fail()}}
        }
    }
    private fun searchUi(){
        show("Temporary photo index")
        paragraph("${selection.size} selected photos indexed. Enter an English search phrase to rank them without running inference on the selected images again. Results are suggestions only. Stop and clear erases encrypted progress; Pause keeps it for fresh re-authorization.")
        val input=EditText(this).apply{hint="Search selected photos";setTextColor(ink);setHintTextColor(accent);isSingleLine=true;filters=arrayOf(android.text.InputFilter.LengthFilter(512));isSaveEnabled=false}
        body.addView(input)
        button("Search"){
            if(stage!=5||!resumed||!live())return@button
            val q=input.text.toString().trim()
            if(q.isEmpty()||q.any{it.code !in 32..126}||q.contains("<|startoftext|>",true)||q.contains("<|endoftext|>",true))return@button
            input.text.clear();stage=6
            show("Searching temporary index")
            button("Pause and retain encrypted progress"){finishTask()}
            button("Stop and clear"){clearAndFinish()}
            worker.execute {
                try {
                    thermal()
                    val ranked=AndroidPhotoOnnxEngine.open(assets).use{engine->
                        val vector=engine.indexTextEmbedding(q)
                        try{
                            selection.mapIndexed{n,uri->
                                requireLive()
                                val revision=digest(uri)
                                try{n to checkNotNull(index).match(uri.toString(),revision,vector).similarity()}
                                catch(failure:SecurityException){if(live())revokeCheckpoint();throw failure}
                                finally{revision.fill(0)}
                            }.sortedByDescending{it.second}
                        }finally{vector.fill(0f)}
                    }
                    requireLive()
                    runOnUiThread{if(live()&&resumed){
                        stage=5;searchUi()
                        for((n,_) in ranked)button("Preview selected photo ${n+1}"){preview(n)}
                    }else if(live()){stage=5;searchUi()}else finishTask()}
                }catch(_:Throwable){runOnUiThread{fail()}}
            }
        }
        button("Pause and retain encrypted progress"){finishTask()}
        button("Stop and clear"){clearAndFinish()}
    }
    private fun preview(n:Int){
        if(stage!=5||!resumed||!live())return
        stage=7
        worker.execute {
            var bitmap:Bitmap?=null
            try{
                val uri=selection[n];val bytes=read(uri)
                val revision=MessageDigest.getInstance("SHA-256").digest(bytes)
                val dummy=FloatArray(512).apply{this[0]=1f}
                try{
                    try{checkNotNull(index).match(uri.toString(),revision,dummy)}catch(failure:SecurityException){if(live())revokeCheckpoint();throw failure}
                    bitmap=decoded(bytes)
                    requireLive()
                    val delivered=checkNotNull(bitmap);bitmap=null
                    runOnUiThread{
                        if(live()&&resumed&&stage==7){
                            show("Selected photo preview")
                            preview=delivered;previewView=ImageView(this).apply{setImageBitmap(delivered);adjustViewBounds=true}
                            body.addView(checkNotNull(previewView))
                            button("Back to search"){stage=5;searchUi()}
                            button("Pause and retain encrypted progress"){finishTask()}
                            button("Stop and clear"){clearAndFinish()}
                        }else{delivered.eraseColor(Color.BLACK);delivered.recycle();if(live()){stage=5;searchUi()}else finishTask()}
                    }
                }finally{bytes.fill(0);revision.fill(0);dummy.fill(0f)}
            }catch(_:Throwable){runOnUiThread{fail()}}
            finally{bitmap?.let{it.eraseColor(Color.BLACK);it.recycle()}}
        }
    }
    private val ink=0xFFE9EDF5.toInt()
    private val panel=0xFF192332.toInt()
    private val surfaceColor=0xFF0E1623.toInt()
    private val accent=0xFF71C9F0.toInt()
    private fun dp(n:Int)=(n*resources.displayMetrics.density).roundToInt()
    private fun show(title:String){
        clearPreview()
        body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(24),dp(32),dp(24),dp(24));setBackgroundColor(surfaceColor)}
        setContentView(ScrollView(this).apply{setBackgroundColor(surfaceColor);isFillViewport=true;addView(body)})
        window.statusBarColor=surfaceColor;window.navigationBarColor=surfaceColor
        body.addView(TextView(this).apply{text=title;textSize=26f;setTextColor(ink);setTypeface(typeface,Typeface.BOLD);setPadding(0,0,0,dp(12))})
        status=TextView(this).apply{setTextColor(accent);textSize=14f};body.addView(status)
    }
    private fun paragraph(text:String){body.addView(TextView(this).apply{this.text=text;textSize=16f;setTextColor(ink);setLineSpacing(dp(4).toFloat(),1f);setPadding(0,dp(8),0,dp(12))})}
    private fun button(text:String,action:()->Unit){body.addView(Button(this).apply{this.text=text;isAllCaps=false;minHeight=dp(48);setTextColor(ink);backgroundTintList=ColorStateList.valueOf(panel);setOnClickListener{action()}})}
    private fun clearPreview(){previewView?.setImageDrawable(null);previewView=null;preview?.let{it.eraseColor(Color.BLACK);it.recycle()};preview=null}
    override fun onResume(){super.onResume();resumed=true;if(stage>=4&&!live())finishTask()}
    override fun onPause(){resumed=false;if(stage==7){stage=5;searchUi()};super.onPause()}
    override fun onDestroy(){
        stopped.set(true);index?.retire();clearPreview();timer.removeCallbacks(expire)
        if(receiverRegistered)unregisterReceiver(screenOff)
        worker.execute{try{index?.close();index=null;selection=emptyList()}finally{active.compareAndSet(this,null)}}
        worker.shutdown()
        super.onDestroy()
    }
    @Deprecated("Back explicitly retires this temporary task.")
    override fun onBackPressed(){if(stage>=4)clearAndFinish() else finishTask()}
    private fun fail(){if(eraseRequired.get()){clearAndFinish();return};if(resumed&&!stopped.get())Toast.makeText(this,"Offline task stopped. Resume only with the same unchanged selection, or start new.",Toast.LENGTH_LONG).show();finishTask()}
    private fun clearAndFinish(){
        // Stop authority immediately; the disk lock is held only around bounded
        // checkpoint I/O, never model inference. Erase the key before reporting.
        stopped.set(true);index?.retire();clearPreview()
        try{PhotoDeviceDiskCheckpoint.clear(applicationContext);eraseRequired.set(false);finish()}
        catch(_:Exception){
            show("Could not clear encrypted progress")
            paragraph("The task is stopped. Retry clearing the encrypted checkpoint.")
            button("Retry clear"){clearAndFinish()}
            button("Close without confirming clear"){finish()}
        }
    }
    private fun finishTask(){if(eraseRequired.get()){clearAndFinish();return};stopped.set(true);index?.retire();clearPreview();finish()}
}
