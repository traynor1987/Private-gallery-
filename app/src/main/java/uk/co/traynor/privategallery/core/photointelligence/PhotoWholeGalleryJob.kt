package uk.co.traynor.privategallery.core.photointelligence

import android.Manifest
import android.app.KeyguardManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.*

/** Exactly one process-local owner-approved authority. No reboot/boot receiver,
 * persistent job, persisted media grant, credentials, destination, or network. */
internal object PhotoWholeGalleryTask {
    const val JOB=11505464
    const val LEASE_MS=30*60*1000L
    private const val MAX_BYTES=16*1024*1024
    private val main=Handler(Looper.getMainLooper())
    val executor=Executors.newSingleThreadExecutor()
    class Lease(val until:Long,val fresh:Boolean) {
        val initial=AtomicBoolean(true)
        @Volatile var state:PhotoWholeGalleryStore.State?=null
        @Volatile var status="Waiting for Android to schedule"
    }
    private val current=AtomicReference<Lease?>(null)
    private var registered=false
    private val off=object:BroadcastReceiver(){
        override fun onReceive(c:Context,i:Intent){if(i.action==Intent.ACTION_SCREEN_OFF)pause(c)}
    }
    fun full(c:Context)=c.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)==PackageManager.PERMISSION_GRANTED
    private fun unlocked(c:Context):Boolean =
        c.getSystemService(KeyguardManager::class.java)?.isDeviceSecure==true &&
        c.getSystemService(KeyguardManager::class.java)?.isDeviceLocked==false &&
        c.getSystemService(UserManager::class.java)?.isUserUnlocked==true &&
        c.getSystemService(PowerManager::class.java)?.isInteractive==true
    fun lease()=current.get()
    fun live(c:Context,l:Lease):Boolean=try{
        PhotoWholeGalleryPolicy.live(current.get()===l,SystemClock.elapsedRealtime(),l.until,full(c),unlocked(c))
    }catch(_:Exception){false}
    /** UI calls only after a fresh Android device credential and explicit mode
     * confirmation; permission by itself never creates an authority. */
    fun enroll(c:Context,fresh:Boolean,authenticatedAt:Long):Boolean {
        val app=c.applicationContext
        val now=SystemClock.elapsedRealtime()
        if(!PhotoWholeGalleryPolicy.newAuthority(now,authenticatedAt,full(app),unlocked(app)))return false
        pause(app)
        val l=Lease(authenticatedAt+LEASE_MS,fresh)
        current.set(l)
        try{
            if(!registered){app.registerReceiver(off,IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED);registered=true}
            main.postDelayed({if(current.get()===l)pause(app)},max(1,l.until-now))
            if(!schedule(app,l,1_000L)){pause(app);return false}
            return true
        }catch(_:Exception){pause(app);return false}
    }
    private fun schedule(c:Context,l:Lease,delay:Long):Boolean {
        if(delay<0||!live(c,l))return false
        return try{
            val scheduler=checkNotNull(c.getSystemService(JobScheduler::class.java))
            val job=JobInfo.Builder(JOB,ComponentName(c,PhotoWholeGalleryJob::class.java))
                .setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true)
                .setMinimumLatency(delay).setBackoffCriteria(10_000L,JobInfo.BACKOFF_POLICY_LINEAR)
                .setPersisted(false).build()
            live(c,l)&&scheduler.schedule(job)==JobScheduler.RESULT_SUCCESS
        }catch(_:Exception){false}
    }
    fun continueAfterSuccessfulSlice(c:Context,l:Lease,outcome:PhotoWholeGalleryPolicy.SliceOutcome) {
        val delay=PhotoWholeGalleryPolicy.nextDelay(outcome,live(c,l))
        if(delay<0)return
        if(!schedule(c,l,delay)&&live(c,l)){
            l.status="Android could not schedule another batch. Encrypted progress retained; authenticate to resume."
        }
    }
    fun pause(c:Context){
        val app=c.applicationContext
        current.set(null)
        app.getSystemService(JobScheduler::class.java)?.cancel(JOB)
        if(registered){registered=false;try{app.unregisterReceiver(off)}catch(_:Exception){}}
    }
    /** Permission loss observed by the live job, or explicitly by the owner screen. */
    fun revoke(c:Context){
        pause(c)
        PhotoWholeGalleryStore.clear(c.applicationContext)
    }
    private fun guard(c:Context,l:Lease,stopped:()->Boolean) {
        check(!stopped()&&live(c,l)){"Offline gallery task ended"}
    }
    fun snapshot(c:Context):List<PhotoWholeGalleryStore.Volume>{
        check(full(c))
        val names=MediaStore.getExternalVolumeNames(c).sorted()
        check(names.size in 1..128)
        return names.map{name->
            val version=MediaStore.getVersion(c,name);val generation=MediaStore.getGeneration(c,name)
            check(version.isNotBlank()&&generation>=0)
            PhotoWholeGalleryStore.Volume(name,version,generation)
        }
    }
    private fun sameSnapshot(c:Context,l:Lease,s:PhotoWholeGalleryStore.State,stopped:()->Boolean){
        guard(c,l,stopped)
        check(PhotoWholeGalleryPolicy.sameSnapshot(s.volumes,snapshot(c))){"Gallery changed; start a new index"}
        guard(c,l,stopped)
    }
    private fun collection(s:PhotoWholeGalleryStore.State,v:Int)=MediaStore.Images.Media.getContentUri(s.volumes[v].name)
    private fun uri(s:PhotoWholeGalleryStore.State,v:Int,id:Long)=ContentUris.withAppendedId(collection(s,v),id)
    private fun next(c:Context,s:PhotoWholeGalleryStore.State):Long? {
        val args=Bundle().apply{
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION,"_id > ? AND is_pending = 0 AND is_trashed = 0")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,arrayOf(s.lastId.toString()))
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS,arrayOf(MediaStore.Images.Media._ID))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION,ContentResolver.QUERY_SORT_DIRECTION_ASCENDING)
            putInt(ContentResolver.QUERY_ARG_LIMIT,1)
        }
        return checkNotNull(c.contentResolver.query(collection(s,s.volume),arrayOf(MediaStore.Images.Media._ID),args,null)).use{cursor->
            if(!cursor.moveToFirst())null else cursor.getLong(0).also{check(it>s.lastId)}
        }
    }
    private fun thermal(c:Context):Boolean {
        val battery=c.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?:-1
        return battery in 20..100 && (c.getSystemService(PowerManager::class.java)?.currentThermalStatus?:Int.MAX_VALUE)<PowerManager.THERMAL_STATUS_SEVERE
    }
    /** A bounded byte stream of a physically mounted local MediaStore image;
     * no file-system traversal, cloud picker, vault, video, or other provider. */
    private fun read(c:Context,u:Uri,guard:()->Unit):ByteArray? {
        guard()
        val buf=ByteArray(MAX_BYTES+1)
        try{
            var n=0
            checkNotNull(c.contentResolver.openInputStream(u)).use{input->
                while(n<buf.size){
                    guard()
                    val count=input.read(buf,n,min(65536,buf.size-n))
                    if(count<0)break
                    check(count>0);n+=count
                }
            }
            guard()
            return if(n in 1..MAX_BYTES)buf.copyOf(n) else null
        }finally{buf.fill(0)}
    }
    private fun digest(data:ByteArray)=MessageDigest.getInstance("SHA-256").digest(data)
    private fun decode(bytes:ByteArray,guard:()->Unit):Bitmap? {
        return try{
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))){d,info,_->
                guard()
                val w=info.size.width;val h=info.size.height
                if(w<=0||h<=0||max(w,h).toLong()>16L*min(w,h))throw IllegalArgumentException("Unsupported image dimensions")
                val ratio=min(1.0,1024.0/max(w,h))
                d.setTargetSize(max(1,(w*ratio).roundToInt()),max(1,(h*ratio).roundToInt()))
                d.allocator=ImageDecoder.ALLOCATOR_SOFTWARE;d.isMutableRequired=true
                d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
        }catch(_:ImageDecoder.DecodeException){guard();null}
        catch(_:IllegalArgumentException){guard();null}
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
    private fun infer(c:Context,u:Uri,s:PhotoWholeGalleryStore.State,id:Long,engine:AndroidPhotoOnnxEngine,checkLive:()->Unit):PhotoWholeGalleryStore.Row? {
        val bytes=read(c,u,checkLive)?:return null
        var image:Bitmap?=null;var sem:IntArray?=null;var sens:IntArray?=null
        var st:FloatArray?=null;var zt:FloatArray?=null;var logits:FloatArray?=null
        var semantic:PhotoInferenceSession.Embeddings?=null;var original:ByteArray?=null
        try{
            val bitmap=decode(bytes,checkLive)?:return null;image=bitmap
            original=digest(bytes)
            checkLive();val p=pixels(bitmap,224,true);sem=p
            val q=pixels(bitmap,384,false);sens=q
            val a=PhotoModelMath.clipPixels(p);st=a
            val b=PhotoModelMath.marqoPixels(q);zt=b
            checkLive();val result=engine.sensitive(b);logits=result
            checkLive();val vector=engine.semantic(a,"a photograph");semantic=vector
            checkLive()
            val latest=checkNotNull(read(c,u,checkLive))
            try{
                val d=digest(latest)
                try{check(MessageDigest.isEqual(original,d)){"Image changed during indexing"}}finally{d.fill(0)}
            }finally{latest.fill(0)}
            checkLive();return PhotoWholeGalleryStore.Row(s.volume,id,original.copyOf(),vector.image().copyOf(),PhotoModelMath.sensitiveProbability(result))
        }finally{
            bytes.fill(0);original?.fill(0);image?.let{it.eraseColor(Color.BLACK);it.recycle()}
            sem?.fill(0);sens?.fill(0);st?.fill(0f);zt?.fill(0f);logits?.fill(0f)
            semantic?.image()?.fill(0f);semantic?.text()?.fill(0f)
        }
    }
    /** Each slice is at most 32 images or 60s between native inference calls.
     * A normal checkpoint is not a failure. No restart of expired/dead authority. */
    fun slice(c:Context,l:Lease,stopped:()->Boolean):PhotoWholeGalleryPolicy.SliceOutcome {
        val checkLive={guard(c,l,stopped)}
        checkLive()
        if(!thermal(c)){l.status="Waiting for safe battery and temperature";return PhotoWholeGalleryPolicy.SliceOutcome.WAIT_FOR_POWER}
        val volumes=snapshot(c)
        val store=PhotoWholeGalleryStore.open(c,l.initial.get()&&l.fresh,volumes){live(c,l)&&!stopped()}
        l.initial.set(false)
        var s=store.state();l.state=s
        if(s.finished){l.status="Index complete";return PhotoWholeGalleryPolicy.SliceOutcome.COMPLETE}
        val until=SystemClock.elapsedRealtime()+60_000L
        AndroidPhotoOnnxEngine.open(c.assets).use{engine->
            var processed=0
            while(!s.finished&&processed<32&&SystemClock.elapsedRealtime()<until){
                sameSnapshot(c,l,s,stopped)
                if(!thermal(c)){l.status="Waiting for safe battery and temperature";return PhotoWholeGalleryPolicy.SliceOutcome.WAIT_FOR_POWER}
                val id=next(c,s)
                sameSnapshot(c,l,s,stopped)
                if(id==null){s=store.nextVolume(s);l.state=s;continue}
                val row=infer(c,uri(s,s.volume,id),s,id,engine,checkLive)
                try{
                    sameSnapshot(c,l,s,stopped)
                    s=store.put(s,id,row)
                    l.state=s;processed++
                    l.status="Indexed ${s.indexed}; skipped ${s.skipped}"
                }finally{row?.close()}
            }
        }
        checkLive()
        l.status=if(s.finished)"Index complete" else "Waiting for next background slice"
        return if(s.finished) PhotoWholeGalleryPolicy.SliceOutcome.COMPLETE else PhotoWholeGalleryPolicy.SliceOutcome.MORE
    }
    data class Match(val ordinal:Int,val similarity:Double)
    /** Only a fresh live owner session, full permission and unchanged local
     * gallery generation may use the journal. Returns no private metadata. */
    fun search(c:Context,l:Lease,query:String,foreground:()->Boolean):List<Match>{
        val store=PhotoWholeGalleryStore.open(c,false,snapshot(c)){live(c,l)&&foreground()}
        val s=store.state();check(s.finished)
        check(query.length in 1..512&&query.all{it.code in 32..126}&&!query.contains("<|startoftext|>",true)&&!query.contains("<|endoftext|>",true))
        val best=java.util.PriorityQueue<Match>(compareBy{it.similarity})
        AndroidPhotoOnnxEngine.open(c.assets).use{engine->
            val text=engine.indexTextEmbedding(query)
            try{
                for(n in 0 until s.indexed){
                    guard(c,l){!foreground()}
                    store.row(s,n).use{r->
                        val score=PhotoModelMath.cosine(r.vector,text)
                        val candidate=Match(n,score)
                        best.add(candidate);if(best.size>20)best.poll()
                    }
                }
            }finally{text.fill(0f)}
        }
        sameSnapshot(c,l,s){!foreground()}
        return best.sortedByDescending{it.similarity}
    }
    fun preview(c:Context,l:Lease,ordinal:Int,foreground:()->Boolean):Bitmap {
        val checkLive={guard(c,l){!foreground()}}
        val store=PhotoWholeGalleryStore.open(c,false,snapshot(c)){live(c,l)&&foreground()}
        val s=store.state();check(s.finished)
        store.row(s,ordinal).use{r->
            sameSnapshot(c,l,s){!foreground()}
            val bytes=checkNotNull(read(c,uri(s,r.volume,r.id),checkLive))
            try{
                val d=digest(bytes)
                try{check(MessageDigest.isEqual(d,r.digest))}finally{d.fill(0)}
                val result=checkNotNull(decode(bytes,checkLive))
                try{sameSnapshot(c,l,s){!foreground()};return result}catch(t:Throwable){result.eraseColor(Color.BLACK);result.recycle();throw t}
            }finally{bytes.fill(0)}
        }
    }
}

/** The system may terminate, delay or deny scheduling. Never treats the presence
 * of a JobInfo or an encrypted file as authority. */
class PhotoWholeGalleryJob:JobService(){
    private val task=AtomicReference<AtomicBoolean?>(null)
    override fun onStartJob(params:JobParameters):Boolean {
        val c=applicationContext
        val lease=PhotoWholeGalleryTask.lease()
        if(lease==null||!PhotoWholeGalleryTask.live(c,lease)){
            if(!PhotoWholeGalleryTask.full(c))try{PhotoWholeGalleryTask.revoke(c)}catch(_:Exception){}
            return false
        }
        val stopped=AtomicBoolean(false);task.getAndSet(stopped)?.set(true)
        PhotoWholeGalleryTask.executor.execute{
            var outcome:PhotoWholeGalleryPolicy.SliceOutcome?=null
            try{
                outcome=PhotoWholeGalleryTask.slice(c,lease,stopped::get)
            }catch(_:Throwable){
                lease.status="Index paused; authenticate again to resume, or start new if the gallery changed."
                if(!PhotoWholeGalleryTask.full(c)){
                    Handler(Looper.getMainLooper()).post{if(!PhotoWholeGalleryTask.full(c))try{PhotoWholeGalleryTask.revoke(c)}catch(_:Exception){}}
                }
            }finally{
                Handler(Looper.getMainLooper()).post{
                    if(task.compareAndSet(stopped,null)&&!stopped.get()){
                        // Let Android finish this successful job before requesting a new one.
                        // Failure/backoff remains reserved for OS interruptions and no automatic
                        // retry follows exceptions, permission loss, expiry or image changes.
                        jobFinished(params,false)
                        outcome?.let{completed ->
                            Handler(Looper.getMainLooper()).postDelayed({
                                PhotoWholeGalleryTask.continueAfterSuccessfulSlice(c,lease,completed)
                            },500L)
                        }
                    }
                }
            }
        }
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean {
        task.getAndSet(null)?.set(true)
        val l=PhotoWholeGalleryTask.lease()?:return false
        return PhotoWholeGalleryTask.live(applicationContext,l)
    }
}
