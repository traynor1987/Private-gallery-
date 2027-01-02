package uk.co.traynor.privategallery.core.photointelligence

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.*
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.os.*
import android.view.WindowManager
import android.widget.*
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/** Fresh Hidden entry ticket plus fresh Android credential and explicit consent. */
class PhotoWholeGalleryActivity:Activity(){
    companion object{
        private val ticket=AtomicLong(0)
        internal fun launch(c:Context,owner:()->Boolean):Boolean{
            if(!owner())return false
            val now=SystemClock.elapsedRealtime()
            val old=ticket.get()
            if(old>now||!ticket.compareAndSet(old,now+5_000L))return false
            return try{
                check(owner());c.startActivity(Intent(c,PhotoWholeGalleryActivity::class.java));true
            }catch(_:Exception){ticket.set(0);false}
        }
        private const val AUTH=881
        private const val MEDIA=882
    }
    private val main=Handler(Looper.getMainLooper())
    private val keyguard get()=getSystemService(KeyguardManager::class.java)
    private var authAt=0L
    private var pending=false
    private var permissionVerified=false
    @Volatile private var resumed=false
    @Volatile private var dead=false
    @Volatile private var viewEpoch=0L
    private lateinit var column:LinearLayout
    private lateinit var status:TextView
    private var preview:Bitmap?=null
    private var imageView:ImageView?=null
    private var registered=false
    private var displayLease:PhotoWholeGalleryTask.Lease?=null
    private var checkingSnapshot=false
    private val screen=object:BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){if(i.action==Intent.ACTION_SCREEN_OFF)finish()}}
    private val poll=object:Runnable{
        override fun run(){
            if(dead||!resumed)return
            if(!credentialCurrent()){finish();return}
            if(!PhotoWholeGalleryTask.full(this@PhotoWholeGalleryActivity)&&PhotoWholeGalleryTask.lease()!=null){
                try{PhotoWholeGalleryTask.revoke(this@PhotoWholeGalleryActivity)}catch(_:Exception){status.text="Permission ended; encrypted cleanup needs retry"}
            }
            val displayed=displayLease
            if(displayed!=null){
                if(!PhotoWholeGalleryTask.live(this@PhotoWholeGalleryActivity,displayed)){
                    controls();status.text="Index authorization ended.";return
                }
                if(!checkingSnapshot){
                    checkingSnapshot=true
                    val epoch=viewEpoch
                    val app=applicationContext
                    PhotoWholeGalleryTask.executor.execute{
                        val same=try{PhotoWholeGalleryPolicy.sameSnapshot(displayed.state?.volumes,PhotoWholeGalleryTask.snapshot(app))}catch(_:Exception){false}
                        main.post{
                            checkingSnapshot=false
                            if(!same&&resumed&&!dead&&viewEpoch==epoch){controls();status.text="Gallery changed. Start a new index."}
                        }
                    }
                }
            }
            val l=PhotoWholeGalleryTask.lease()
            if(l!=null&&PhotoWholeGalleryTask.live(this@PhotoWholeGalleryActivity,l)){
                val s=l.state
                status.text=l.status+(if(s!=null)"\nIndexed ${s.indexed}; skipped ${s.skipped}" else "")
            }
            main.postDelayed(this,750L)
        }
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.setHideOverlayWindows(true)
        if(savedInstanceState!=null||ticket.getAndSet(0)<=SystemClock.elapsedRealtime()||keyguard?.isDeviceSecure!=true){finish();return}
        registerReceiver(screen,IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED);registered=true
        show("Offline whole-gallery index")
        paragraph("Index all local photos visible through Android's full photo permission, including mounted storage. No picker limit, no videos or cloud photos, no vault access, no uploads. Android schedules short background batches while the device remains unlocked. Screen-off, lock, app process death or 30 minutes ends authorization. Encrypted progress can be resumed with fresh authorization if the gallery has not changed.")
        paragraph("Unsupported, empty or larger-than-16 MiB photos are counted as skipped. Originals are never moved or deleted. Search is available only when the indexed gallery is complete and unchanged.")
        button("Authenticate") {
            if(pending)return@button
            val intent=keyguard?.createConfirmDeviceCredentialIntent("Authorize offline gallery index","Confirm with your Android device credential")
            if(intent==null){finish();return@button}
            pending=true
            try{startActivityForResult(intent,AUTH)}catch(_:Exception){finish()}
        }
        button("Cancel"){finish()}
    }
    @Deprecated("Credential result applies only to this live Activity")
    override fun onActivityResult(code:Int,result:Int,data:Intent?){
        super.onActivityResult(code,result,data)
        if(code!=AUTH||!pending||result!=RESULT_OK||keyguard?.isDeviceLocked!=false){finish();return}
        pending=false;authAt=SystemClock.elapsedRealtime();controls()
    }
    private fun credentialCurrent()=authAt>0&&SystemClock.elapsedRealtime()-authAt in 0L until PhotoWholeGalleryTask.LEASE_MS&&keyguard?.isDeviceLocked==false
    private fun usable()=!dead&&resumed&&credentialCurrent()
    private fun controls(){
        if(!credentialCurrent()){finish();return}
        show("Local photo indexing")
        paragraph("Only full Android photo access qualifies; selected-only access cannot authorize a whole-gallery index. Start new replaces the prior encrypted index; Resume opens it only after current permission and gallery identity checks.")
        if(!PhotoWholeGalleryTask.full(this)){
            permissionVerified=false
            try{PhotoWholeGalleryTask.revoke(this)}catch(_:Exception){status.text="Permission ended; encrypted cleanup needs retry"}
        }
        if(!permissionVerified)button("Verify Android full photo access"){
            if(usable())requestPermissions(arrayOf(Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED),MEDIA)
        }
        fun enroll(fresh:Boolean){
            if(!usable()||!permissionVerified){status.text="Verify Android full photo access first.";return}
            if(PhotoWholeGalleryTask.enroll(this,fresh,authAt))controls()
            else status.text="Could not start: full photo access and a fresh credential (within one minute) are required."
        }
        button("Start new whole-gallery index"){enroll(true)}
        button("Resume encrypted index"){enroll(false)}
        button("Pause and retain encrypted progress"){
            if(usable()){PhotoWholeGalleryTask.pause(this);controls();status.text="Paused. Fresh enrollment required to continue."}
        }
        button("Stop and clear index"){
            if(usable()){
                try{PhotoWholeGalleryTask.revoke(this);controls();status.text="Encrypted index cleared."}
                catch(_:Exception){status.text="Stopped; encrypted cleanup failed. Retry clear."}
            }
        }
        val field=EditText(this).apply{
            hint="Search completed index";setTextColor(INK);setHintTextColor(ACCENT)
            isSingleLine=true;filters=arrayOf(android.text.InputFilter.LengthFilter(512));isSaveEnabled=false
        }
        column.addView(field)
        button("Search"){
            val l=PhotoWholeGalleryTask.lease()?:return@button
            val q=field.text.toString().trim()
            if(!usable()||!permissionVerified||!PhotoWholeGalleryTask.live(this,l)||l.state?.finished!=true){status.text="Finish or resume the index before searching.";return@button}
            if(q.isEmpty())return@button
            field.text.clear();runSearch(l,q)
        }
        button("Close (background job may continue)"){finish()}
        main.removeCallbacks(poll);main.post(poll)
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,grants:IntArray){
        super.onRequestPermissionsResult(code,permissions,grants)
        if(code==MEDIA&&credentialCurrent()){
            permissionVerified=PhotoWholeGalleryTask.full(this)
            controls()
            if(!PhotoWholeGalleryTask.full(this)){
                try{PhotoWholeGalleryTask.revoke(this);status.text="Full permission was not granted. Index stopped and cleared."}
                catch(_:Exception){status.text="Permission not granted; encrypted cleanup needs retry."}
            }
        }else finish()
    }
    private fun runSearch(l:PhotoWholeGalleryTask.Lease,q:String){
        show("Searching local encrypted index")
        button("Back"){controls()}
        val epoch=viewEpoch
        val app=applicationContext
        PhotoWholeGalleryTask.executor.execute{
            try{
                val result=PhotoWholeGalleryTask.search(app,l,q){resumed&&!dead&&viewEpoch==epoch}
                runOnUiThread{
                    if(usable()&&viewEpoch==epoch&&PhotoWholeGalleryTask.live(app,l)){
                        show("Suggested visual matches");displayLease=l
                        paragraph("Offline suggestions are not proof of a person's identity, age or gender. Open a match to verify the current original.")
                        result.forEachIndexed{n,match->button("Preview match ${n+1}"){runPreview(l,match.ordinal)}}
                        button("Back"){controls()}
                    }
                }
            }catch(_:Throwable){runOnUiThread{if(usable()&&viewEpoch==epoch)status.text="Search unavailable. Reauthorize or rebuild if the gallery changed."}}
        }
    }
    private fun runPreview(l:PhotoWholeGalleryTask.Lease,ordinal:Int){
        if(!usable()||!PhotoWholeGalleryTask.live(this,l))return
        show("Verifying current local photo")
        button("Back"){controls()}
        val epoch=viewEpoch;val app=applicationContext
        PhotoWholeGalleryTask.executor.execute{
            try{
                val bitmap=PhotoWholeGalleryTask.preview(app,l,ordinal){resumed&&!dead&&viewEpoch==epoch}
                runOnUiThread{
                    if(usable()&&viewEpoch==epoch&&PhotoWholeGalleryTask.live(app,l)){
                        show("Verified local photo");displayLease=l
                        preview=bitmap;imageView=ImageView(this).apply{setImageBitmap(bitmap);adjustViewBounds=true}
                        column.addView(checkNotNull(imageView))
                        button("Back"){controls()}
                    }else{bitmap.eraseColor(Color.BLACK);bitmap.recycle()}
                }
            }catch(_:Throwable){runOnUiThread{if(usable()&&viewEpoch==epoch)status.text="Photo changed or is unavailable. Rebuild the index."}}
        }
    }
    private fun dp(n:Int)=(n*resources.displayMetrics.density).roundToInt()
    private fun show(title:String){
        clearPreview();viewEpoch++;displayLease=null
        column=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(24),dp(28),dp(24),dp(24));setBackgroundColor(BG)}
        setContentView(ScrollView(this).apply{setBackgroundColor(BG);isFillViewport=true;addView(column)})
        window.statusBarColor=BG;window.navigationBarColor=BG
        column.addView(TextView(this).apply{text=title;textSize=25f;setTextColor(INK);setTypeface(typeface,Typeface.BOLD)})
        status=TextView(this).apply{setTextColor(ACCENT);textSize=15f;setPadding(0,dp(8),0,dp(12))};column.addView(status)
    }
    private fun paragraph(value:String){column.addView(TextView(this).apply{text=value;textSize=16f;setTextColor(INK);setPadding(0,dp(8),0,dp(12))})}
    private fun button(value:String,click:()->Unit){
        column.addView(Button(this).apply{text=value;isAllCaps=false;minHeight=dp(48);setTextColor(INK);backgroundTintList=ColorStateList.valueOf(PANEL);setOnClickListener{click()}})
    }
    private val BG=0xFF0E1623.toInt();private val PANEL=0xFF192332.toInt()
    private val INK=0xFFE9EDF5.toInt();private val ACCENT=0xFF71C9F0.toInt()
    private val panicTouchGate=uk.co.traynor.privategallery.core.ui.PanicTouchGate()
    override fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean {
        val settings=uk.co.traynor.privategallery.ui.PrivacyShieldPreferences(this)
        val exploring=(getSystemService(ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)?.isTouchExplorationEnabled==true
        val dispatch=panicTouchGate.dispatch(event.actionMasked,event.pointerCount,settings.enabled&&settings.shortcut,exploring)
        if(dispatch==2)return true
        if(dispatch==1){
            val cancel=android.view.MotionEvent.obtain(event)
            cancel.action=android.view.MotionEvent.ACTION_CANCEL
            try{super.dispatchTouchEvent(cancel)}finally{cancel.recycle()}
            runCatching{PhotoWholeGalleryTask.pause(applicationContext)}
            clearPreview();finish();return true
        }
        return super.dispatchTouchEvent(event)
    }
    private fun clearPreview(){imageView?.setImageDrawable(null);imageView=null;preview?.let{it.eraseColor(Color.BLACK);it.recycle()};preview=null}
    override fun onResume(){super.onResume();resumed=true;if(authAt>0){if(!credentialCurrent())finish()else main.post(poll)}}
    override fun onPause(){
        resumed=false;viewEpoch++;main.removeCallbacks(poll)
        if(displayLease!=null){clearPreview();if(credentialCurrent())controls()}
        main.removeCallbacks(poll)
        super.onPause()
    }
    override fun onDestroy(){dead=true;main.removeCallbacks(poll);clearPreview();if(registered)unregisterReceiver(screen);super.onDestroy()}
}
