package uk.co.traynor.privategallery.core.companion

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.R
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryGuardian
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryUsageObserver
import uk.co.traynor.privategallery.intelligence.IntelligenceTab
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.privateIntelligenceEntryIntent
import uk.co.traynor.privategallery.privateTaskReminderDraftIntent

/** User-started, non-sticky, one-hour generic shortcut. Never observes text,
 * accesses notification content, creates reminders, or sends AI requests. */
class CompanionOutsideService : Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var monitor:Job?=null
    private var permit:Permit?=null
    private var window:LinearLayout?=null
    private var foreground:String?=null
    private var observedAt=-1L
    private var receiverRegistered=false
    private val screenOff=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent){hide();stopSelf()}
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action==STOP){hide();stopSelf();return START_NOT_STICKY}
        if(monitor?.isActive==true)return START_NOT_STICKY
        val grant=takePermit()
        if(grant==null||!CompanionOutsidePolicy.canRun(state(this,grant.expires))){hide();stopSelf();return START_NOT_STICKY}
        permit=grant
        try{
            startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            registerReceiver(screenOff,IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED)
            receiverRegistered=true
        }catch(_:Exception){hide();stopSelf();return START_NOT_STICKY}
        running.value=true
        monitor=scope.launch{
            val observer=SanctuaryUsageObserver(this@CompanionOutsideService)
            observer.suspendTracking()
            try{
                while(isActive&&CompanionOutsidePolicy.canRun(state(this@CompanionOutsideService,grant.expires))){
                    val app=withContext(Dispatchers.IO){observer.foreground()}
                    if(!CompanionOutsidePolicy.canRun(state(this@CompanionOutsideService,grant.expires)))break
                    val changed=app!=foreground
                    foreground=app;observedAt=SystemClock.elapsedRealtime()
                    if(CompanionOutsidePolicy.canShow(state(this@CompanionOutsideService,grant.expires),grant.apps,app)){
                        if(window==null||changed){hide();show(false)}
                    }else hide()
                    delay(350)
                }
            }finally{hide();stopSelf()}
        }
        return START_NOT_STICKY
    }
    private fun permitted():Boolean{
        val current=permit?:return false
        return CompanionOutsidePolicy.canAct(state(this,current.expires),current.apps,foreground,observedAt)
    }
    private fun show(open:Boolean){
        if(!permitted())return
        val wm=getSystemService(WindowManager::class.java)?:return
        val content=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(16,38,66))
        }
        fun action(label:String,invoke:()->Unit){
            content.addView(Button(this).apply{
                text=label;isAllCaps=false
                setTextColor(Color.WHITE)
                background=GradientDrawable().apply{setColor(Color.rgb(16,38,66));cornerRadius=dp(18).toFloat()}
                setOnClickListener{if(permitted())invoke()else hide()}
            },LinearLayout.LayoutParams(if(open)dp(160) else dp(60),dp(48)))
        }
        if(open){
            action("Ask Nova"){openPrivate{privateIntelligenceEntryIntent(this,IntelligenceTab.ASK_NOVA)}}
            action("New reminder"){openPrivate{privateTaskReminderDraftIntent(this)}}
            action("Close"){hide();show(false)}
            action("Stop floating"){hide();stopSelf()}
        }else action("Nova"){hide();show(true)}
        val params=WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT).apply{gravity=Gravity.END or Gravity.CENTER_VERTICAL;x=dp(8)}
        try{wm.addView(content,params);window=content}catch(_:Exception){hide();stopSelf()}
    }
    private fun openPrivate(intent:()->Intent){
        if(!permitted())return
        hide()
        // Existing entry points reauthenticate; no private data in this window.
        runCatching{startActivity(intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
    }
    private fun hide(){
        val old=window;window=null
        if(old!=null)runCatching{getSystemService(WindowManager::class.java)?.removeViewImmediate(old)}
    }
    override fun onConfigurationChanged(newConfig:android.content.res.Configuration){super.onConfigurationChanged(newConfig);hide()}
    override fun onDestroy(){
        permit=null;scope.cancel();hide()
        if(receiverRegistered)runCatching{unregisterReceiver(screenOff)}
        running.value=false
        super.onDestroy()
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density).toInt()
    private fun notification():Notification{
        val manager=checkNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"Nova Companion session",NotificationManager.IMPORTANCE_LOW).apply{
            description="Visible while the temporary outside-app shortcut runs";lockscreenVisibility=Notification.VISIBILITY_SECRET
        })
        check(manager.getNotificationChannel(CHANNEL).importance!=NotificationManager.IMPORTANCE_NONE)
        val stop=PendingIntent.getService(this,17291,Intent(this,CompanionOutsideService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Nova Companion").setContentText("Temporary floating shortcut · tap Stop to end")
            .setVisibility(Notification.VISIBILITY_SECRET).setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true).addAction(Notification.Action.Builder(null,"Stop",stop).build())
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE).build()
    }
    internal companion object{
        private const val CHANNEL="nova_companion_outside"
        private const val ID=17291
        private const val STOP="uk.co.traynor.privategallery.COMPANION_OUTSIDE_STOP"
        private data class Permit(val apps:Set<String>,val expires:Long,val acceptBefore:Long)
        private var pending:Permit?=null
        private val running=MutableStateFlow(false)
        val active=running.asStateFlow()
        @Synchronized private fun takePermit():Permit?=pending.also{pending=null}?.takeIf{SystemClock.elapsedRealtime()<it.acceptBefore}
        private fun state(context:Context,expires:Long):CompanionOutsidePolicy.State = runCatching {
            val now=SystemClock.elapsedRealtime()
            val optedIn=runCatching{context.getSharedPreferences("nova-companion",Context.MODE_PRIVATE).getBoolean("enabled",false)}.getOrDefault(false)
            val manager=context.getSystemService(NotificationManager::class.java)
            CompanionOutsidePolicy.State(
                optedIn&&!BuildConfig.NOVAOS_TEST_EDITION,
                SanctuaryGuardian.hasUsageAccess(context)&&Settings.canDrawOverlays(context),
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED&&
                    manager?.areNotificationsEnabled()==true&&manager.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE,
                context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked==false&&
                    context.getSystemService(UserManager::class.java)?.isUserUnlocked==true,
                context.getSystemService(PowerManager::class.java)?.isInteractive==true,
                normalLauncherMode(context)&&intelligencePrivateAllowed(context)&&SanctuaryStore.get(context).current.value==null,
                SanctuaryGuardian.resolvedHomePackage(context)==context.packageName,
                expires,now)
        }.getOrElse { CompanionOutsidePolicy.State(false,false,false,false,false,false,false,0L,0L) }
        internal fun normalLauncherMode(context:Context):Boolean =
            uk.co.traynor.privategallery.novaos2.LauncherEnvironment.current(context)==uk.co.traynor.privategallery.novaos2.LauncherEnvironment.NORMAL
        fun available(context:Context):Boolean=runCatching{CompanionOutsidePolicy.canRun(state(context,SystemClock.elapsedRealtime()+CompanionOutsidePolicy.SESSION_MILLIS))}.getOrDefault(false)
        @Synchronized fun start(context:Context,apps:Set<String>):Boolean{
            val now=SystemClock.elapsedRealtime()
            if(pending?.let{now>=it.acceptBefore}==true)pending=null
            if(running.value||pending!=null||!available(context)||!CompanionOutsidePolicy.validApps(apps))return false
            pending=Permit(apps.toSet(),now+CompanionOutsidePolicy.SESSION_MILLIS,now+10_000L)
            return try{context.startForegroundService(Intent(context,CompanionOutsideService::class.java));true}
            catch(_:Exception){pending=null;false}
        }
        @Synchronized fun stop(context:Context){pending=null;context.stopService(Intent(context,CompanionOutsideService::class.java))}
    }
}
