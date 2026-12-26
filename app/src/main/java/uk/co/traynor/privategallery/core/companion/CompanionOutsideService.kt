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
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.R
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryGuardian
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryUsageObserver
import uk.co.traynor.privategallery.launcher.GuardianInboxActivity
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.privateTaskReminderDraftIntent

/** User-started, non-sticky, one-hour floating assistant. Only owner-entered
 * text is accepted inline; cloud sends require exact review and reminders require Primary authentication. */
class CompanionOutsideService : Service() {
    internal data class SessionStatus(val token:String,val expires:Long,val revision:Long,val paused:Boolean)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var monitor:Job?=null
    private var permit:Permit?=null
    private var window:LinearLayout?=null
    private var signalLease:CompanionIncomingSignalPolicy.Lease?=null
    private var signalButton:Button?=null
    private var orbDrawable:CompanionOverlayOrb?=null
    private var foreground:String?=null
    private var observedAt=-1L
    private var receiverRegistered=false
    // Only display geometry is persisted. This does not restore or extend any session permit.
    private val placementPrefs by lazy { getSharedPreferences("nova-companion-placement", Context.MODE_PRIVATE) }
    private var dockX=1f
    private var dockY=.5f
    private var chatPanel:CompanionChatPanel?=null
    // Only retained for explicit minimize/reopen within this admitted surface.
    private var minimizedDialogue = emptyList<uk.co.traynor.privategallery.intelligence.IntelligenceExchange>()
    private val screenOff=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent){endSession()}
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action==STOP){endSession();return START_NOT_STICKY}
        val action=intent?.action
        if(action==PAUSE||action==RESUME){
            val current=session.value
            if(monitor?.isActive==true&&current!=null&&intent!=null&&
                CompanionOutsidePolicy.matchesPauseCommand(current.token,current.expires,current.revision,
                    intent.getStringExtra(TOKEN),intent.getLongExtra(EXPIRES,-1L),intent.getLongExtra(REVISION,-1L))){
                changePause(current,action==PAUSE)
            }else if(monitor?.isActive!=true){endSession()}
            return START_NOT_STICKY
        }
        if(monitor?.isActive==true)return START_NOT_STICKY
        val grant=takePermit()
        if(grant==null||!CompanionOutsidePolicy.canRun(state(this,grant.expires,false))){endSession();return START_NOT_STICKY}
        permit=grant
        dockX=CompanionOverlayPosition.fraction(runCatching { placementPrefs.getFloat("horizontal",if(placementPrefs.getBoolean("right",true))1f else 0f) }.getOrDefault(1f))
        dockY=CompanionOverlayPosition.fraction(runCatching { placementPrefs.getFloat("vertical",.5f) }.getOrDefault(.5f))
        val initial=SessionStatus(grant.token,grant.expires,0L,false)
        try{
            startForeground(ID,notification(initial),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            registerReceiver(screenOff,IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED)
            receiverRegistered=true
        }catch(_:Exception){endSession();return START_NOT_STICKY}
        sessionState.value=initial
        running.value=true
        monitor=scope.launch{
            val observer=SanctuaryUsageObserver(this@CompanionOutsideService)
            var lastRevision=-1L
            try{
                while(isActive){
                    val current=session.value?:break
                    val live=state(this@CompanionOutsideService,grant.expires,current.paused)
                    if(!CompanionOutsidePolicy.canRun(live))break
                    if(lastRevision!=current.revision){
                        // Resume requires fresh foreground evidence; never reuse pre-pause history.
                        observer.suspendTracking()
                        lastRevision=current.revision
                        foreground=null;observedAt=-1L;hide()
                    }
                    if(current.paused){
                        // Keep only the existing session lifetime checks; no usage query during pause.
                        delay(350)
                        continue
                    }
                    val app=withContext(Dispatchers.IO){observer.foreground()}
                    if(session.value!=current)continue
                    val after=state(this@CompanionOutsideService,grant.expires,current.paused)
                    if(!CompanionOutsidePolicy.canRun(after))break
                    val changed=app!=foreground
                    foreground=app;observedAt=SystemClock.elapsedRealtime()
                    if(CompanionOutsidePolicy.canShow(after,grant.apps,app)){
                        if(window==null||changed){hide();show(false)}
                        refreshIncomingSignal()
                    }else hide()
                    delay(350)
                }
            }finally{endSession()}
        }
        return START_NOT_STICKY
    }
    private fun permitted():Boolean{
        val current=permit?:return false
        val status=session.value?:return false
        if(status.token!=current.token||status.expires!=current.expires)return false
        return CompanionOutsidePolicy.canAct(state(this,current.expires,status.paused),current.apps,foreground,observedAt)
    }
    private fun changePause(expected:SessionStatus,paused:Boolean){
        val current=permit?:return
        if(session.value!=expected||current.token!=expected.token||current.expires!=expected.expires)return
        val live=state(this,current.expires,expected.paused)
        if(!CompanionOutsidePolicy.canChangePause(live,paused)){
            if(!CompanionOutsidePolicy.canRun(live)){endSession()}
            return
        }
        hide()
        foreground=null;observedAt=-1L
        val updated=expected.copy(revision=expected.revision+1L,paused=paused)
        sessionState.value=updated
        // The existing visible foreground notification follows the same exact session state.
        // If we cannot publish its current controls, stop rather than leave a stale grant running.
        try{
            checkNotNull(getSystemService(NotificationManager::class.java)).notify(ID,notification(updated))
        }catch(_:Exception){endSession()}
    }
    private fun endSession(){
        // A queued command must not revive a session after stop or a failed notice update.
        permit=null;sessionState.value=null;foreground=null;observedAt=-1L
        hide();stopSelf()
    }
    private fun signalSurfaceAllowed()=window!=null&&permitted()

    private suspend fun refreshIncomingSignal(){
        if(!signalSurfaceAllowed()||!CompanionIncomingSignal.allowed(this)){
            CompanionIncomingSignal.close(signalLease);signalLease=null
            signalButton?.visibility=android.view.View.GONE
            orbDrawable?.attention(CompanionIncomingAnalysis.NONE)
            return
        }
        if(!CompanionIncomingSignal.current(signalLease))
            signalLease=CompanionIncomingSignal.arm(this,::signalSurfaceAllowed)
        val incoming=CompanionIncomingSignal.check(this,signalLease,::signalSurfaceAllowed)
        // Collapsed overlay warns only for verified concern. Pending and other
        // neutral states remain visible in the open chat panel without alerting.
        val expanded = chatPanel != null
        signalButton?.apply {
            visibility=if(if(expanded)incoming.visible() else incoming.warning) android.view.View.VISIBLE else android.view.View.GONE
            text=if(expanded) incoming.label + (if(incoming.reviewable) " · Unlock to review" else "") else if(incoming==CompanionIncomingAnalysis.HARMFUL) "Review potentially harmful message" else "Review caution"
            contentDescription=text
            isEnabled=incoming.reviewable
            setTextColor(when(incoming){
                CompanionIncomingAnalysis.HARMFUL -> Color.rgb(255,104,104)
                CompanionIncomingAnalysis.CAUTION -> Color.rgb(255,200,92)
                else -> Color.WHITE
            })
        }
        orbDrawable?.attention(incoming)
    }

    // Window coordinates are relative to the system-inset fitted area. Never let a drag
    // extend into controls outside the available window; recompute after rotation/folding.
    private fun usableArea(wm:WindowManager):Pair<Int,Int> = runCatching {
        val metrics=wm.currentWindowMetrics
        val inset=metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        (metrics.bounds.width()-inset.left-inset.right).coerceAtLeast(0) to
            (metrics.bounds.height()-inset.top-inset.bottom).coerceAtLeast(0)
    }.getOrElse { resources.displayMetrics.widthPixels to resources.displayMetrics.heightPixels }

    private fun position(wm:WindowManager, content:LinearLayout, params:WindowManager.LayoutParams,
        width:Int, height:Int, freeX:Int?=null, freeY:Int?=null, update:Boolean=true) {
        if (!permitted() || update && window!==content) return
        val (availableWidth,availableHeight)=usableArea(wm)
        val margin=dp(8)
        params.x=if(freeX!=null) CompanionOverlayPosition.clamp(freeX,availableWidth,width,margin)
            else CompanionOverlayPosition.atFraction(dockX,availableWidth,width,margin)
        params.y=if(freeY!=null) CompanionOverlayPosition.clamp(freeY,availableHeight,height,margin)
            else CompanionOverlayPosition.atFraction(dockY,availableHeight,height,margin)
        if(update)runCatching { wm.updateViewLayout(content,params) }.onFailure { hide() }
    }

    private fun bindBubbleDrag(button:Button, wm:WindowManager, content:LinearLayout, params:WindowManager.LayoutParams) {
        val slop=ViewConfiguration.get(this).scaledTouchSlop
        var active=false
        var dragged=false
        var downX=0f
        var downY=0f
        var originX=0
        var originY=0
        button.setOnTouchListener { view,event ->
            if(window!==content || !permitted()) { active=false; hide(); return@setOnTouchListener true }
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    active=true;dragged=false
                    downX=event.rawX;downY=event.rawY;originX=params.x;originY=params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if(active) {
                        val dx=event.rawX-downX
                        val dy=event.rawY-downY
                        if(!dx.isFinite()||!dy.isFinite()) { active=false; return@setOnTouchListener true }
                        if(dragged||abs(dx)>slop||abs(dy)>slop) {
                            dragged=true
                            position(wm,content,params,content.width,content.height,
                                originX+dx.roundToInt(),originY+dy.roundToInt())
                        }
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    active=false
                    position(wm,content,params,content.width,content.height)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if(active && dragged) {
                        val (availableWidth,availableHeight)=usableArea(wm)
                        dockX=CompanionOverlayPosition.fractionAt(params.x,availableWidth,content.width,dp(8))
                        dockY=CompanionOverlayPosition.fractionAt(params.y,availableHeight,content.height,dp(8))
                        if(permitted() && window===content) {
                            runCatching { placementPrefs.edit().putFloat("horizontal",dockX).putFloat("vertical",dockY).apply() }
                            position(wm,content,params,content.width,content.height)
                        }
                    }else if(active)view.performClick()
                    active=false
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    active=false
                    position(wm,content,params,content.width,content.height)
                    true
                }
                else -> true
            }
        }
    }

    @android.annotation.SuppressLint("RtlHardcoded") // Physical drag coordinates, not logical layout start/end.
    private fun show(open:Boolean){
        if(!permitted())return
        val wm=getSystemService(WindowManager::class.java)?:return
        val (availableWidth,availableHeight)=usableArea(wm)
        val panelWidth=minOf(dp(320),(availableWidth-dp(16)).coerceAtLeast(dp(60)))
        val content=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            isFocusableInTouchMode=true
            background=if(open)GradientDrawable().apply {
                setColor(Color.rgb(16,38,66));cornerRadius=dp(18).toFloat()
            }else null
        }
        var actions=content
        fun action(label:String,invoke:()->Unit):Button{
            val button=Button(this).apply{
                text=label;isAllCaps=false
                setTextColor(Color.WHITE)
                background=GradientDrawable().apply{setColor(Color.rgb(16,38,66));cornerRadius=dp(18).toFloat()}
                setOnClickListener{if(permitted())invoke()else hide()}
            }
            actions.addView(button,LinearLayout.LayoutParams(if(open)panelWidth else dp(60),dp(48)))
            return button
        }
        var dragHandle:Button?=null
        var drawable:CompanionOverlayOrb?=null
        if(open){
            val current=permit?:return
            val status=session.value?:return
            val label=CompanionOutsidePolicy.foregroundContextLabel(
                state(this,current.expires,status.paused),current.apps,foreground,observedAt)?:return
            content.addView(TextView(this).apply {
                text="Nova Companion · $label\nScreen content not read."
                setTextColor(Color.WHITE)
                textSize=12f
                gravity=Gravity.CENTER
                setPadding(dp(8),dp(4),dp(8),dp(4))
                maxLines=4
            },LinearLayout.LayoutParams(panelWidth,dp(48)))
            dragHandle=action("Move / minimize"){hide(keepSignal=true);show(false)}
            val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
            content.addView(ScrollView(this).apply { addView(body) },
                LinearLayout.LayoutParams(panelWidth, minOf(dp(460),(availableHeight-dp(112)).coerceAtLeast(dp(48)))))
            actions=body
            val chat=CompanionChat(this,scope){window===content&&permitted()}
            chatPanel=CompanionChatPanel(this,body,panelWidth,
                (availableHeight-dp(340)).coerceIn(dp(80),dp(230)),chat,scope,
                {window===content&&permitted()}, {hide()})
            action("New reminder"){openPrivate{privateTaskReminderDraftIntent(this)}}
            action("Pause floating"){session.value?.let{changePause(it,true)}}
            action("Stop floating"){endSession()}
        }else {
            val orb=CompanionOverlayOrb()
            drawable=orb
            dragHandle=action("Nova"){hide(keepSignal=true);show(true)}.apply {
                text=""
                background=orb
                contentDescription="Open or move Nova Companion"
                layoutParams=LinearLayout.LayoutParams(dp(60),dp(60))
            }
        }
        val marker=action(if(open)"Unlock to review incoming message" else "Review"){
            if(!open){hide(keepSignal=true);show(true);return@action}
            val expected=signalLease
            scope.launch {
                val token=CompanionIncomingSignal.reviewToken(this@CompanionOutsideService,expected,::signalSurfaceAllowed)
                if(token!=null && signalSurfaceAllowed()){
                    val opened=openPrivate{GuardianInboxActivity.companionNotificationReviewIntent(this@CompanionOutsideService,token)}
                    if(!opened)CompanionIncomingSignal.discardReview(token)
                }else{
                    CompanionIncomingSignal.discardReview(token)
                    signalButton?.visibility=android.view.View.GONE; orbDrawable?.attention(CompanionIncomingAnalysis.NONE)
                }
            }
        }.apply{
            contentDescription="Review captured notification"
            visibility=android.view.View.GONE
        }
        if(open){actions.removeView(marker);actions.addView(marker,0)}
        val params=WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            (if(open)0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT).apply{gravity=Gravity.LEFT or Gravity.TOP;softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN}
        position(wm,content,params,if(open)panelWidth else dp(60),if(open)minOf(dp(540),availableHeight) else dp(60),update=false)
        content.addOnLayoutChangeListener { _,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom ->
            val w=right-left;val h=bottom-top
            if(window===content && (w!=oldRight-oldLeft || h!=oldBottom-oldTop))
                position(wm,content,params,w,h)
        }
        dragHandle?.let { bindBubbleDrag(it,wm,content,params) }
        try{
            window=content;wm.addView(content,params);signalButton=marker;orbDrawable=drawable;content.requestFocus()
            if(open){chatPanel?.restore(minimizedDialogue);minimizedDialogue=emptyList()}
        }catch(_:Exception){endSession()}
    }
    private fun openPrivate(intent:()->Intent):Boolean{
        if(!permitted())return false
        hide()
        // Existing entry points reauthenticate; no private data in this window.
        return runCatching{startActivity(intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.isSuccess
    }
    private fun hide(keepSignal:Boolean=false){
        val snapshot=chatPanel?.retire();chatPanel=null
        if(keepSignal){if(snapshot!=null)minimizedDialogue=snapshot}
        else minimizedDialogue=emptyList()
        if(!keepSignal){CompanionIncomingSignal.close(signalLease);signalLease=null}
        signalButton=null;orbDrawable=null
        val old=window;window=null
        if(old!=null)runCatching{getSystemService(WindowManager::class.java)?.removeViewImmediate(old)}
    }
    override fun onConfigurationChanged(newConfig:android.content.res.Configuration){super.onConfigurationChanged(newConfig);hide()}
    override fun onDestroy(){
        permit=null;scope.cancel();hide()
        if(receiverRegistered)runCatching{unregisterReceiver(screenOff)}
        sessionState.value=null
        running.value=false
        super.onDestroy()
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density).toInt()
    private fun notification(status:SessionStatus):Notification{
        val manager=checkNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"Nova Companion session",NotificationManager.IMPORTANCE_LOW).apply{
            description="Visible while the temporary outside-app shortcut runs";lockscreenVisibility=Notification.VISIBILITY_SECRET
        })
        check(manager.getNotificationChannel(CHANNEL).importance!=NotificationManager.IMPORTANCE_NONE)
        val stop=PendingIntent.getService(this,17291,Intent(this,CompanionOutsideService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // Intent extras alone do not distinguish PendingIntent identities. Give this revision
        // its own explicit, immutable intent so a retained old control cannot be updated in place.
        val pause=PendingIntent.getService(this,17292,pauseActionIntent(this,status,!status.paused),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Nova Companion").setContentText(if(status.paused)"Temporary floating shortcut paused" else "Temporary floating shortcut running")
            .setVisibility(Notification.VISIBILITY_SECRET).setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true).addAction(Notification.Action.Builder(null,if(status.paused)"Resume" else "Pause",pause).build())
            .addAction(Notification.Action.Builder(null,"Stop",stop).build())
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE).build()
    }
    internal companion object{
        private const val CHANNEL="nova_companion_outside"
        private const val ID=17291
        private const val STOP="uk.co.traynor.privategallery.COMPANION_OUTSIDE_STOP"
        private const val PAUSE="uk.co.traynor.privategallery.COMPANION_OUTSIDE_PAUSE"
        private const val RESUME="uk.co.traynor.privategallery.COMPANION_OUTSIDE_RESUME"
        private const val TOKEN="companion-session-token"
        private const val EXPIRES="companion-session-expiry"
        private const val REVISION="companion-session-revision"
        private data class Permit(val token:String,val apps:Set<String>,val expires:Long,val acceptBefore:Long)
        private var pending:Permit?=null
        private val running=MutableStateFlow(false)
        private val sessionState=MutableStateFlow<SessionStatus?>(null)
        val active=running.asStateFlow()
        internal val session=sessionState.asStateFlow()
        @Synchronized private fun takePermit():Permit?=pending.also{pending=null}?.takeIf{SystemClock.elapsedRealtime()<it.acceptBefore}
        private fun state(context:Context,expires:Long,paused:Boolean):CompanionOutsidePolicy.State = runCatching {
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
                expires,now,paused)
        }.getOrElse { CompanionOutsidePolicy.State(false,false,false,false,false,false,false,0L,0L,true) }
        internal fun normalLauncherMode(context:Context):Boolean =
            uk.co.traynor.privategallery.novaos2.LauncherEnvironment.current(context)==uk.co.traynor.privategallery.novaos2.LauncherEnvironment.NORMAL
        fun available(context:Context):Boolean=runCatching{
            CompanionOutsidePolicy.canRun(state(context,CompanionOutsidePolicy.expiryFor(SystemClock.elapsedRealtime(),60),false))
        }.getOrDefault(false)
        /** Review alone grants nothing. Commit checks current device/launcher state and exact selected scope. */
        @Synchronized internal fun startReviewed(context:Context,reviewed:CompanionOutsidePolicy.StartSelection,
            currentApps:Set<String>,currentMinutes:Int):Boolean{
            val expiry=CompanionOutsidePolicy.expiryFor(SystemClock.elapsedRealtime(),currentMinutes)
            if(!CompanionOutsidePolicy.canConfirmStart(state(context,expiry,false),reviewed,currentApps,currentMinutes,true))return false
            return start(context,currentApps,currentMinutes)
        }
        @Synchronized fun start(context:Context,apps:Set<String>,minutes:Int=60):Boolean{
            val now=SystemClock.elapsedRealtime()
            val expires=CompanionOutsidePolicy.expiryFor(now,minutes)
            if(pending?.let{now>=it.acceptBefore}==true)pending=null
            if(expires<0L||running.value||pending!=null||!available(context)||!CompanionOutsidePolicy.validApps(apps))return false
            pending=Permit(java.util.UUID.randomUUID().toString(),apps.toSet(),expires,now+10_000L)
            return try{context.startForegroundService(Intent(context,CompanionOutsideService::class.java));true}
            catch(_:Exception){pending=null;false}
        }
        /** A data-free, explicit command identity; no content, app name, or private route. */
        internal fun pauseActionIntent(context:Context,status:SessionStatus,paused:Boolean):Intent{
            return Intent(context,CompanionOutsideService::class.java).setAction(if(paused)PAUSE else RESUME)
                .setData(android.net.Uri.Builder().scheme("nova-companion-session").authority("control")
                    .appendPath(status.token).appendPath(status.expires.toString()).appendPath(status.revision.toString()).build())
                .putExtra(TOKEN,status.token).putExtra(EXPIRES,status.expires).putExtra(REVISION,status.revision)
        }
        /** Configuration UI only, with a live session token; cannot start or extend a session. */
        @Synchronized internal fun requestPause(context:Context,expected:SessionStatus,paused:Boolean):Boolean{
            if(!running.value||session.value!=expected||
                !CompanionOutsidePolicy.canChangePause(state(context,expected.expires,expected.paused),paused))return false
            return runCatching{
                context.startService(pauseActionIntent(context,expected,paused))!=null
            }.getOrDefault(false)
        }
        @Synchronized fun stop(context:Context){pending=null;sessionState.value=null;context.stopService(Intent(context,CompanionOutsideService::class.java))}
    }
}


