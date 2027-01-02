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
import android.widget.Toast
import android.widget.TextView
import android.view.View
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

/** User-started, non-sticky, timed or explicitly reviewed Always-on floating assistant. Only owner-entered
 * text is accepted inline; separately authorised safe previews are transient. Cloud sends require exact review and reminders require Primary authentication. */
class CompanionOutsideService : Service() {
    internal data class SessionStatus(val token:String,val expires:Long,val revision:Long,val paused:Boolean,
        val alwaysOn:Boolean=false,val suspended:Boolean=false)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var monitor:Job?=null
    @Volatile private var permit:Permit?=null
    @Volatile private var window:LinearLayout?=null
    @Volatile private var signalLease:CompanionIncomingSignalPolicy.Lease?=null
    @Volatile private var signalMarker:CompanionIncomingSignalPolicy.Candidate?=null
    private var signalButton:Button?=null
    private var signalDismissButton:Button?=null
    private var signalSanctuaryButton:Button?=null
    private var signalCard:LinearLayout?=null
    private var signalReminderAvailable=false
    @Volatile private var compactSignal: LinearLayout? = null
    private var compactBody: TextView? = null
    private var compactAction: Button? = null
    private var compactDismiss: Button? = null
    private var compactSanctuary: Button? = null
    private var compactTitle: TextView? = null
    private var orbDrawable:CompanionOverlayOrb?=null
    private var orbButton:Button?=null
    private data class ForegroundObservation(val app:String?,val at:Long)
    @Volatile private var foregroundObservation=ForegroundObservation(null,-1L)
    private val foreground get()=foregroundObservation.app
    private fun clearForeground(){foregroundObservation=ForegroundObservation(null,-1L)}
    private var receiverRegistered=false
    // Shared display geometry is independent of the explicitly reviewed device-only Always-on grant.
    private var dockX=1f
    private var dockY=.85f
    private var chatPanel:CompanionChatPanel?=null
    private var voiceTicket:CompanionVoiceHandoff.Ticket?=null
    // Only retained for explicit minimize/reopen within this admitted surface.
    private var minimizedDialogue = emptyList<uk.co.traynor.privategallery.intelligence.IntelligenceExchange>()
    private val screenOff=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent){
            val current=session.value
            if(current?.alwaysOn==true)suspendSession(current,true) else endSession()
        }
    }
    override fun onCreate(){
        super.onCreate()
        CompanionSurfaceOwnership.bindOutside(this){cancelVoiceHandoff();hide()}
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action==STOP){
            val current=session.value
            if(current!=null&&CompanionOutsidePolicy.matchesPauseCommand(current.token,current.expires,current.revision,
                    intent.getStringExtra(TOKEN),intent.getLongExtra(EXPIRES,-1L),intent.getLongExtra(REVISION,-1L))){
                revokeAndEnd()
            }else if(monitor?.isActive!=true)endSession()
            return START_NOT_STICKY
        }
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
        if(grant==null||!CompanionOutsidePolicy.canRun(grantState(this,grant,grant.initialPaused))){endSession();return START_NOT_STICKY}
        permit=grant
        loadPosition()
        val initial=SessionStatus(grant.token,grant.expires,0L,grant.initialPaused,grant.alwaysId!=null)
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
                    val live=grantState(this@CompanionOutsideService,grant,current.paused)
                    if(!CompanionOutsidePolicy.canRun(live)){
                        if(!CompanionOutsidePolicy.canMaintainAlways(live)){
                            if(grant.alwaysId!=null)postSafetyNotice(this@CompanionOutsideService)
                            break
                        }
                        observer.suspendTracking()
                        suspendSession(current,true)
                        delay(350)
                        continue
                    }
                    if(current.suspended){
                        // Resume only after all current gates pass; require a fresh
                        // foreground observation before any outside content returns.
                        observer.suspendTracking()
                        suspendSession(current,false)
                        delay(350)
                        continue
                    }
                    if(lastRevision!=current.revision){
                        // Resume requires fresh foreground evidence; never reuse pre-pause history.
                        observer.suspendTracking()
                        lastRevision=current.revision
                        clearForeground();cancelVoiceHandoff();hide()
                    }
                    if(current.paused){
                        // Keep only the existing session lifetime checks; no usage query during pause.
                        delay(350)
                        continue
                    }
                    val app=withContext(Dispatchers.IO){observer.foreground()}
                    if(session.value!=current)continue
                    val after=grantState(this@CompanionOutsideService,grant,current.paused)
                    if(!CompanionOutsidePolicy.canRun(after)){
                        if(!CompanionOutsidePolicy.canMaintainAlways(after)){
                            if(grant.alwaysId!=null)postSafetyNotice(this@CompanionOutsideService)
                            break
                        }
                        observer.suspendTracking()
                        suspendSession(current,true)
                        continue
                    }
                    val previous=foregroundObservation
                    val changed=app!=previous.app
                    // A carried marker is only valid across continuously admitted,
                    // freshly observed approved foreground apps in this service grant.
                    val priorAdmitted=CompanionOutsidePolicy.canAct(after,grant.apps,previous.app,previous.at)
                    foregroundObservation=ForegroundObservation(app,SystemClock.elapsedRealtime())
                    if(continueVoiceHandoff(app)){
                        delay(350)
                        continue
                    }
                    if(CompanionOutsidePolicy.canShow(after,grant.apps,app)&&CompanionSurfaceOwnership.canShowOutside()){
                        if(changed){
                            val retain=priorAdmitted && CompanionIncomingSignal.retainUnpresented(this@CompanionOutsideService,signalLease)
                            // Never carry chat or previously actioned/presented popup
                            // across a foreground app change. Only still-unpresented
                            // exact markers retain their original deadline.
                            hide(keepSignal=retain,keepDialogue=false)
                            loadPosition()
                        }
                        // Capture admission is independent of WindowManager attachment:
                        // while our existing reviewed grant is live on this exact
                        // approved foreground, a new exact capture may arrive during
                        // view reconstruction. Rendering and actions still require
                        // the actual attached secure window.
                        if(!CompanionIncomingSignal.current(signalLease))
                            signalLease=CompanionIncomingSignal.arm(this@CompanionOutsideService,::signalAdmissionAllowed)
                        if(window==null){loadPosition();show(false)}
                        if(window==null){
                            CompanionIncomingSignal.close(signalLease);signalLease=null
                        }else refreshIncomingSignal()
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
        if(status.token!=current.token||status.expires!=current.expires||status.suspended)return false
        val observation=foregroundObservation
        return CompanionSurfaceOwnership.canShowOutside()&&
            CompanionOutsidePolicy.canAct(grantState(this,current,status.paused),current.apps,observation.app,observation.at)&&
            permit===current&&session.value==status&&foregroundObservation===observation&&CompanionSurfaceOwnership.canShowOutside()
    }
    private fun changePause(expected:SessionStatus,paused:Boolean){
        val current=permit?:return
        if(session.value!=expected||expected.suspended||current.token!=expected.token||current.expires!=expected.expires)return
        val live=grantState(this,current,expected.paused)
        if(!CompanionOutsidePolicy.canChangePause(live,paused)){
            if(!CompanionOutsidePolicy.canRun(live)&&!CompanionOutsidePolicy.canMaintainAlways(live)){endSession()}
            return
        }
        cancelVoiceHandoff()
        hide()
        clearForeground()
        if(current.alwaysId!=null){
            val saved=CompanionAlwaysGrant.current(this)
            if(saved==null||saved.id!=current.alwaysId||saved.apps!=current.apps){endSession();return}
            if(CompanionAlwaysGrant.pause(this,saved,paused)==null){
                postSafetyNotice(this)
                endSession()
                return
            }
        }
        val updated=expected.copy(revision=expected.revision+1L,paused=paused)
        sessionState.value=updated
        // The existing visible foreground notification follows the same exact session state.
        // If we cannot publish its current controls, stop rather than leave a stale grant running.
        try{
            checkNotNull(getSystemService(NotificationManager::class.java)).notify(ID,notification(updated))
        }catch(_:Exception){endSession()}
    }
    private fun suspendSession(expected:SessionStatus,suspended:Boolean){
        if(session.value!=expected)return
        cancelVoiceHandoff();hide();clearForeground()
        if(expected.suspended==suspended)return
        val updated=expected.copy(suspended=suspended,revision=expected.revision+1L)
        sessionState.value=updated
        try{checkNotNull(getSystemService(NotificationManager::class.java)).notify(ID,notification(updated))}
        catch(_:Exception){endSession()}
    }
    private fun revokeAndEnd(){
        if(permit?.alwaysId!=null){
            if(!CompanionAlwaysGrant.revoke(this))postSafetyNotice(this)
            else clearSafetyNotice(this)
        }
        endSession()
    }
    private fun endSession(){
        // A queued command must not revive a session after stop or a failed notice update.
        cancelVoiceHandoff()
        permit=null;sessionState.value=null;clearForeground()
        hide();stopSelf()
    }
    private fun signalAdmissionAllowed()=permitted()
    private fun signalSurfaceAllowed()=window?.let { it.isAttachedToWindow && it.visibility == View.VISIBLE }==true&&permitted()

    /** The foreground Activity receives no outside-app privileges. It may only
     * produce a local transcript while this exact original service grant lives. */
    private fun voiceAuthority(expected:SessionStatus,origin:String):Boolean{
        val current=permit?:return false
        if(session.value!=expected||expected.paused||expected.suspended||current.token!=expected.token||
            current.expires!=expected.expires||!current.apps.contains(origin))return false
        return CompanionSurfaceOwnership.canShowOutside()&&CompanionOutsidePolicy.validApps(current.apps)&&
            CompanionOutsidePolicy.canRun(grantState(this,current,false))
    }
    private fun openVoice(){
        val expected=session.value?:return
        val origin=foreground?:return
        val panel=chatPanel?:return
        if(voiceTicket!=null||window==null||!permitted())return
        val draft=panel.draftForVoice()?:return
        val ticket=companionOutsideVoiceHandoff.issue(origin,if(expected.alwaysOn)SystemClock.elapsedRealtime()+60_000L else expected.expires,draft){
            voiceAuthority(expected,origin)
        }?:return
        voiceTicket=ticket
        // Start from the real visible overlay on an explicit tap. Remove it
        // immediately afterwards, before the protected foreground UI records.
        val started=runCatching{
            startActivity(CompanionOutsideVoiceActivity.intent(this,ticket))
        }.isSuccess
        if(!started){
            cancelVoiceHandoff()
            Toast.makeText(this,"Could not open private voice input. Typing is available.",Toast.LENGTH_SHORT).show()
            return
        }
        CompanionIncomingSignal.close(signalLease);signalLease=null
        hide(keepSignal=true)
    }
    private fun cancelVoiceHandoff(){
        voiceTicket?.let(companionOutsideVoiceHandoff::invalidate)
        voiceTicket=null
    }
    /** While the one-shot Activity is in use, expose no outside bubble, and
     * do not re-open a draft until Activity onStop + fresh exact origin evidence. */
    private fun continueVoiceHandoff(app:String?):Boolean{
        val ticket=voiceTicket?:return false
        val phase=companionOutsideVoiceHandoff.phase(ticket)
        val wrongReturnApp=(phase==CompanionVoiceHandoff.Phase.WAITING||phase==CompanionVoiceHandoff.Phase.READY||
            phase==CompanionVoiceHandoff.Phase.RETURNING)&&app!=null&&app!=ticket.origin&&app!=packageName
        if(phase==null||wrongReturnApp){
            cancelVoiceHandoff()
            hide()
            return false
        }
        if(phase==CompanionVoiceHandoff.Phase.READY&&app==ticket.origin&&permitted()){
            val result=companionOutsideVoiceHandoff.take(ticket,ticket.origin)
            voiceTicket=null
            if(result==null){hide();return false}
            loadPosition()
            show(true,result.draft)
            if(window==null)hide()
            return true
        }
        if(window!=null)hide(keepSignal=true)
        return true
    }

    private fun clearIncomingPresentation() {
        signalMarker=null
        removeCompactSignal()
        signalButton?.apply {
            text = ""
            contentDescription = ""
            isEnabled = false
        }
        signalCard?.visibility = View.GONE
        signalSanctuaryButton?.visibility = View.GONE
        signalDismissButton?.visibility = View.GONE
        signalReminderAvailable = false
        orbDrawable?.attention(CompanionIncomingAnalysis.NONE)
        orbButton?.contentDescription = "Open or move Nova Companion"
    }
    private suspend fun refreshIncomingSignal(){
        if(!signalAdmissionAllowed()||!CompanionIncomingSignal.allowed(this)){
            CompanionIncomingSignal.close(signalLease);signalLease=null
            clearIncomingPresentation()
            return
        }
        if(!signalSurfaceAllowed()){
            clearIncomingPresentation()
            return
        }
        if(!CompanionIncomingSignal.current(signalLease))
            signalLease=CompanionIncomingSignal.arm(this,::signalAdmissionAllowed)
        val expected = signalLease
        fun stillAdmitted() = expected != null && signalLease === expected &&
            CompanionIncomingSignal.current(expected) && signalSurfaceAllowed() && CompanionIncomingSignal.allowed(this)
        val incoming=CompanionIncomingSignal.check(this,expected,::stillAdmitted)
        if(!stillAdmitted()) { clearIncomingPresentation(); return }
        val rendered=if(incoming.reviewable) CompanionIncomingSignal.actionMarker(this,expected,::stillAdmitted) else null
        val reminder=incoming.practicalReady(incoming==CompanionIncomingAnalysis.LOWER&&
            CompanionIncomingSignal.reminderAvailable(this,expected,::stillAdmitted))
        if(!stillAdmitted()) { clearIncomingPresentation(); return }
        val alertCount = if (incoming.visible())
            CompanionIncomingSignal.unreadAlerts(this,expected,::stillAdmitted) else 0
        val details = if (incoming.warning || ((incoming == CompanionIncomingAnalysis.LOWER || incoming == CompanionIncomingAnalysis.EXCLUDED) && CompanionIncomingSignal.normalPreviews(this)))
            CompanionIncomingSignal.popupDetails(this,expected,incoming,::stillAdmitted) else CompanionPopupDetails.EMPTY
        if(!stillAdmitted() || (incoming.reviewable &&
            (rendered==null || CompanionIncomingSignal.actionMarker(this,expected,::stillAdmitted)!==rendered))) {
            clearIncomingPresentation(); return
        }
        signalMarker=rendered
        // Recheck live preview consent after the last suspended verification; a
        // previous preference snapshot cannot authorise rendering ongoing text.
        val previewEnabled = CompanionIncomingSignal.normalPreviews(this)
        signalReminderAvailable=reminder
        // Generic lower concern receipt cards need no text-preview permission.
        // That preference separately controls the contents and links below.
        val genericLower = incoming == CompanionIncomingAnalysis.LOWER && CompanionIncomingSignal.pendingReceiptsOptedIn(this)
        val cardVisible = incoming.popupVisible(previewEnabled || genericLower,reminder)
        signalCard?.visibility=if(cardVisible) View.VISIBLE else View.GONE
        if (chatPanel == null && cardVisible) showCompactSignal(incoming,reminder,details)
        else removeCompactSignal()
        signalButton?.apply {
            text=if (incoming.reviewable) details.body(incoming,previewEnabled,reminder)+"\n"+details.action(incoming,previewEnabled,reminder)
                else incoming.label
            contentDescription=text
            isEnabled=incoming.reviewable||reminder
            setTextColor(when(incoming){
                CompanionIncomingAnalysis.HARMFUL -> Color.rgb(255,104,104)
                CompanionIncomingAnalysis.CAUTION -> Color.rgb(255,200,92)
                else -> Color.WHITE
            })
        }
        signalSanctuaryButton?.visibility=if(incoming.warning)View.VISIBLE else View.GONE
        signalDismissButton?.visibility=if(incoming.reviewable)View.VISIBLE else View.GONE
        orbDrawable?.attention(incoming,reminder,cardVisible,alertCount)
        orbButton?.contentDescription=when(incoming){
            CompanionIncomingAnalysis.HARMFUL -> "Nova Companion · Potentially harmful message. Open to review"
            CompanionIncomingAnalysis.CAUTION -> "Nova Companion · Potentially upsetting message. Open to review"
            else -> if(reminder)"Open or move Nova Companion · Possible reminder" else if(cardVisible) "Open Nova Companion · New message" else "Open or move Nova Companion"
        } + if (cardVisible && alertCount > 1) " · $alertCount current unread message alerts" else ""
    }

    /** Separate, secure, non-focusable card: preserve the saved draggable orb bounds.
     * The card never steals the foreground app or opens a chat on its own. */
    private fun showCompactSignal(status: CompanionIncomingAnalysis, practical: Boolean, details: CompanionPopupDetails) {
        if (!signalSurfaceAllowed() || !CompanionIncomingSignal.allowed(this)) { removeCompactSignal(); return }
        val wm = getSystemService(WindowManager::class.java) ?: return
        val (width,height) = usableArea(wm)
        if (width < dp(240) || height < dp(280)) { removeCompactSignal(); return }
        if (compactSignal == null) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12),dp(10),dp(12),dp(10))
                background = GradientDrawable().apply {
                    setColor(Color.rgb(16,40,62)); cornerRadius = dp(20).toFloat()
                    setStroke(dp(1),Color.rgb(114,216,236))
                }
            }
            val title = TextView(this).apply { text = "Nova Companion · Private message"; textSize = 14f; setTextColor(Color.WHITE) }
            val body = TextView(this).apply { textSize = 15f; setTextColor(Color.WHITE); maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END }
            val action = Button(this).apply {
                isAllCaps = false
                setOnClickListener {
                    if(compactSignal!==card || !card.isAttachedToWindow || !signalSurfaceAllowed()) return@setOnClickListener
                    val expected = signalLease
                    val rendered=signalMarker ?: return@setOnClickListener
                    val reminder = signalReminderAvailable
                    fun stillRendered() = compactSignal===card&&card.isAttachedToWindow&&signalMarker===rendered&&signalSurfaceAllowed()
                    scope.launch {
                        if (reminder && !CompanionIncomingSignal.reminderAvailable(this@CompanionOutsideService,expected,::stillRendered)) return@launch
                        val token = CompanionIncomingSignal.reviewToken(this@CompanionOutsideService,expected,rendered,::stillRendered)
                        if (token != null && stillRendered()) {
                            val opened = if (reminder) {
                                uk.co.traynor.privategallery.home2.openCompanionIncomingReminder(
                                    this@CompanionOutsideService,token,::stillRendered).also { if (it) hide() }
                            } else openPrivate { GuardianInboxActivity.companionNotificationReviewIntent(this@CompanionOutsideService,token) }
                            if (!opened) CompanionIncomingSignal.discardReview(token)
                        } else CompanionIncomingSignal.discardReview(token)
                        if(stillRendered())removeCompactSignal()
                    }
                }
            }
            val dismiss = Button(this).apply {
                text = "Dismiss"; isAllCaps = false
                setOnClickListener {
                    if(compactSignal!==card || !card.isAttachedToWindow || !signalSurfaceAllowed()) return@setOnClickListener
                    val expected = signalLease
                    val rendered=signalMarker ?: return@setOnClickListener
                    fun stillRendered() = compactSignal===card&&card.isAttachedToWindow&&signalMarker===rendered&&signalSurfaceAllowed()
                    scope.launch {
                        if (CompanionIncomingSignal.dismiss(this@CompanionOutsideService,expected,rendered,::stillRendered)&&stillRendered())
                            removeCompactSignal()
                    }
                }
            }
            val sanctuary = Button(this).apply {
                text = "Review Sanctuary"; isAllCaps = false
                visibility = View.GONE
                setOnClickListener {
                    if(compactSignal!==card || !card.isAttachedToWindow || !signalSurfaceAllowed()) return@setOnClickListener
                    val expected = signalLease
                    val rendered=signalMarker ?: return@setOnClickListener
                    fun stillRendered() = compactSignal===card&&card.isAttachedToWindow&&signalMarker===rendered&&signalSurfaceAllowed()
                    scope.launch {
                        val token = CompanionIncomingSignal.sanctuaryReviewToken(
                            this@CompanionOutsideService, expected, rendered, ::stillRendered)
                        if (token != null && stillRendered()) {
                            val opened = uk.co.traynor.privategallery.home2.openCompanionIncomingSanctuary(
                                this@CompanionOutsideService, token, ::stillRendered)
                            if (opened) hide() else CompanionIncomingSignal.discardSanctuaryReview(token)
                        } else CompanionIncomingSignal.discardSanctuaryReview(token)
                        if(stillRendered())removeCompactSignal()
                    }
                }
            }
            card.addView(title); card.addView(body); card.addView(action); card.addView(sanctuary); card.addView(dismiss)
            val params = WindowManager.LayoutParams(minOf(width-dp(24),dp(360)),WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(84)
                setFitInsetsTypes(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            }
            if (runCatching { wm.addView(card,params) }.isFailure) return
            compactSignal = card; compactTitle = title; compactBody = body; compactAction = action
            compactDismiss = dismiss; compactSanctuary = sanctuary
        }
        compactTitle?.setTextColor(when(status) {
            CompanionIncomingAnalysis.HARMFUL -> Color.rgb(255,104,104)
            CompanionIncomingAnalysis.CAUTION -> Color.rgb(255,200,92)
            else -> Color.rgb(114,224,204)
        })
        val previewsAllowed = CompanionIncomingSignal.normalPreviews(this)
        compactBody?.text = details.body(status,previewsAllowed,practical)
        compactSanctuary?.visibility = if (details.offerSanctuary(status)) View.VISIBLE else View.GONE
        // Pending is an honest attention state, never a reviewed actionable marker.
        compactDismiss?.visibility = if (status.reviewable) View.VISIBLE else View.GONE
        compactAction?.apply {
            visibility = if (status.reviewable) View.VISIBLE else View.GONE
            isEnabled = status.reviewable
            text = details.action(status,previewsAllowed,practical)
            backgroundTintList = android.content.res.ColorStateList.valueOf(when(status) {
                CompanionIncomingAnalysis.HARMFUL -> Color.rgb(173,55,49)
                CompanionIncomingAnalysis.CAUTION -> Color.rgb(127,76,22)
                else -> Color.rgb(15,116,146)
            })
            setTextColor(Color.WHITE)
        }
    }
    private fun removeCompactSignal() {
        val card = compactSignal ?: return
        compactBody?.text = ""; card.visibility = View.GONE
        compactSignal = null; compactBody = null; compactAction = null; compactDismiss = null
        compactTitle = null; compactSanctuary = null
        runCatching { getSystemService(WindowManager::class.java)?.removeViewImmediate(card) }
    }

    private fun loadPosition(){
        val saved=runCatching { CompanionPlacementStore.load(this) }
            .getOrElse { CompanionPlacementStore.Position(1f,.85f) }
        dockX=saved.x;dockY=saved.y
    }

    // Window coordinates are relative to the system-inset fitted area. Never let a drag
    // extend into controls outside the available window; recompute after rotation/folding.
    private fun usableArea(wm:WindowManager):Pair<Int,Int> = runCatching {
        val metrics=wm.currentWindowMetrics
        val inset=metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        (metrics.bounds.width()-inset.left-inset.right).coerceAtLeast(0) to
            (metrics.bounds.height()-inset.top-inset.bottom).coerceAtLeast(0)
    }.getOrElse { 0 to 0 }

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
                            val snapped=runCatching { CompanionPlacementStore.save(this,dockX,dockY) }
                                .getOrElse { CompanionPlacementStore.Position(CompanionOverlayPosition.snapHorizontal(dockX),dockY) }
                            dockX=snapped.x;dockY=snapped.y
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
    private fun show(open:Boolean,voiceDraft:String?=null){
        if(!permitted())return
        val wm=getSystemService(WindowManager::class.java)?:return
        val (availableWidth,availableHeight)=usableArea(wm)
        if(availableWidth<dp(76)||availableHeight<dp(76))return
        val panelWidth=CompanionOverlayPosition.panelWidth(availableWidth,dp(12),dp(CompanionPresentation.maxPanelWidth))
        val panelHeight=CompanionOverlayPosition.panelHeight(availableHeight,dp(8),dp(660))
        if(open&&(panelWidth<dp(240)||panelHeight<dp(180)))return
        val content=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            isFocusableInTouchMode=open
            background=if(open)CompanionPresentation.panelBackground(resources.displayMetrics.density) else null
            if(open){
                val inset=dp(CompanionPresentation.panelPadding)
                setPadding(inset,inset,inset,inset)
                clipToOutline=true
            }
        }
        var dragHandle:Button?=null
        var drawable:CompanionOverlayOrb?=null
        var marker:Button?=null
        var sanctuaryMarker:Button?=null
        var dismissMarker:Button?=null
        var markerCard:LinearLayout?=null
        if(open){
            val current=permit?:return
            val status=session.value?:return
            val observation=foregroundObservation
            val label=CompanionOutsidePolicy.foregroundContextLabel(
                grantState(this,current,status.paused),current.apps,observation.app,observation.at)?:return
            marker=Button(this).apply {
                text="Review captured notification privately"
                isAllCaps=false
                contentDescription="Review captured notification"
                setTextColor(Color.WHITE)
                background=GradientDrawable().apply{
                    setColor(Color.rgb(28,49,70));cornerRadius=dp(15).toFloat()
                    setStroke(dp(1),Color.rgb(64,100,130))
                }
                setOnClickListener{
                    if(window!==content||!signalSurfaceAllowed())return@setOnClickListener
                    val expected=signalLease
                    val rendered=signalMarker?:return@setOnClickListener
                    val practical=signalReminderAvailable
                    fun stillRendered()=window===content&&signalMarker===rendered&&signalSurfaceAllowed()
                    scope.launch {
                        if(practical&&!CompanionIncomingSignal.reminderAvailable(this@CompanionOutsideService,expected,::stillRendered))return@launch
                        val token=CompanionIncomingSignal.reviewToken(this@CompanionOutsideService,expected,rendered,::stillRendered)
                        if(token!=null&&stillRendered()){
                            val opened=if(practical){
                                val launched=uk.co.traynor.privategallery.home2.openCompanionIncomingReminder(
                                    this@CompanionOutsideService,token,::stillRendered)
                                if(launched)hide()
                                launched
                            }else openPrivate{GuardianInboxActivity.companionNotificationReviewIntent(this@CompanionOutsideService,token)}
                            if(!opened)CompanionIncomingSignal.discardReview(token)
                        }else{
                            CompanionIncomingSignal.discardReview(token)
                            if(stillRendered())signalCard?.visibility=View.GONE
                        }
                    }
                }
            }
            sanctuaryMarker=Button(this).apply {
                text="Start Sanctuary…"
                isAllCaps=false
                visibility=View.GONE
                contentDescription="Review a short Sanctuary cooldown privately"
                setTextColor(Color.rgb(114,224,204))
                setOnClickListener{
                    if(window!==content||!signalSurfaceAllowed())return@setOnClickListener
                    val expected=signalLease
                    val rendered=signalMarker?:return@setOnClickListener
                    fun stillRendered()=window===content&&signalMarker===rendered&&signalSurfaceAllowed()
                    scope.launch {
                        val token=CompanionIncomingSignal.sanctuaryReviewToken(
                            this@CompanionOutsideService,expected,rendered,::stillRendered)
                        if(token!=null&&stillRendered()){
                            val opened=uk.co.traynor.privategallery.home2.openCompanionIncomingSanctuary(
                                this@CompanionOutsideService,token,::stillRendered)
                            if(opened)hide() else CompanionIncomingSignal.discardSanctuaryReview(token)
                        }else CompanionIncomingSignal.discardSanctuaryReview(token)
                    }
                }
            }
            markerCard=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                visibility=View.GONE
                addView(marker,LinearLayout.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT))
                addView(sanctuaryMarker,LinearLayout.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT))
                dismissMarker=Button(this@CompanionOutsideService).apply {
                    text="Dismiss"
                    visibility=View.GONE
                    isAllCaps=false
                    contentDescription="Dismiss this private attention marker"
                    setTextColor(Color.rgb(114,224,204))
                    background=GradientDrawable().apply {
                        setColor(Color.TRANSPARENT);cornerRadius=dp(15).toFloat()
                    }
                    setOnClickListener{
                        if(window!==content||!signalSurfaceAllowed())return@setOnClickListener
                        val expected=signalLease
                        val rendered=signalMarker?:return@setOnClickListener
                        fun stillRendered()=window===content&&signalMarker===rendered&&signalSurfaceAllowed()
                        scope.launch {
                            if(CompanionIncomingSignal.dismiss(this@CompanionOutsideService,expected,rendered,::stillRendered)&&
                                stillRendered())signalCard?.visibility=View.GONE
                        }
                    }
                }
                addView(dismissMarker,LinearLayout.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,dp(48)))
            }
            val chat=CompanionChat(this,scope){window===content&&permitted()}
            chatPanel=CompanionChatPanel(this,content,panelWidth,
                panelHeight,chat,scope,{window===content&&permitted()},{hide()},
                onMinimize={hide(keepSignal=true);show(false)},
                onVoiceRequested={openVoice()},
                menuActions=listOf(
                    "Pause floating" to {session.value?.let{changePause(it,true)};Unit},
                    "Stop floating" to {revokeAndEnd()}
                ),
                leadingContent=markerCard,
                contextLabel="$label · Screen content not read")
        }else{
            val orb=CompanionOverlayOrb()
            drawable=orb
            dragHandle=Button(this).apply {
                text=""
                background=android.graphics.drawable.InsetDrawable(orb,dp(4))
                backgroundTintList=null
                stateListAnimator=null
                elevation=0f
                translationZ=0f
                contentDescription="Open or move Nova Companion"
                minimumHeight=0
                minimumWidth=0
                setPadding(0,0,0,0)
                setOnClickListener{
                    if(permitted()){hide(keepSignal=true);show(true)}else hide()
                }
                layoutParams=LinearLayout.LayoutParams(dp(56),dp(56))
            }
            content.addView(dragHandle)
        }
        val params=WindowManager.LayoutParams(
            if(open)panelWidth else dp(56),if(open)panelHeight else dp(56),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            (if(open)0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT).apply{
                gravity=if(open) Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL else Gravity.LEFT or Gravity.TOP
                softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                setFitInsetsTypes(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                    (if(open)WindowInsets.Type.ime() else 0))
                if(open){x=0;y=dp(8)}
            }
        if(open){
            // Platform fits this overlay to the current system-bar/cutout/IME frame;
            // when IME insets are delivered, resize the weighted conversation rather
            // than moving or scrolling the fixed composer out of reach.
            content.setOnApplyWindowInsetsListener { _,insets ->
                if(window===content&&permitted()){
                    val system=insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    val ime=insets.getInsets(WindowInsets.Type.ime())
                    val keyboard=(ime.bottom-system.bottom).coerceAtLeast(0)
                    val (_,height)=usableArea(wm)
                    val normal=CompanionOverlayPosition.panelHeight(height,dp(8),dp(660))
                    val fitted=if(keyboard>0) minOf(normal,(height-keyboard-dp(16)).coerceAtLeast(1)) else normal
                    if(fitted>0&&params.height!=fitted){
                        params.height=fitted
                        content.post {
                            if(window===content&&permitted())runCatching { wm.updateViewLayout(content,params) }.onFailure { hide() }
                        }
                    }
                }
                insets
            }
        }else{
            position(wm,content,params,dp(56),dp(56),update=false)
            content.addOnLayoutChangeListener { _,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom ->
                val w=right-left;val h=bottom-top
                if(window===content&&(w!=oldRight-oldLeft||h!=oldBottom-oldTop))
                    position(wm,content,params,w,h)
            }
            dragHandle?.let { bindBubbleDrag(it,wm,content,params) }
        }
        try{
            if(!permitted()){chatPanel?.retire();chatPanel=null;return}
            window=content
            CompanionSurfaceOwnership.outsideWindow(this,true)
            wm.addView(content,params);signalButton=marker;signalSanctuaryButton=sanctuaryMarker;signalDismissButton=dismissMarker;signalCard=markerCard;orbDrawable=drawable;orbButton=dragHandle
            if(open){content.requestFocus();chatPanel?.restore(minimizedDialogue,voiceDraft);minimizedDialogue=emptyList()}
        }catch(_:Exception){endSession()}
    }
    private fun openPrivate(intent:()->Intent):Boolean{
        if(!permitted())return false
        hide()
        // Existing entry points reauthenticate; no private data in this window.
        return runCatching{startActivity(intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.isSuccess
    }
    private fun hide(keepSignal:Boolean=false,keepDialogue:Boolean=keepSignal){
        clearIncomingPresentation()
        val snapshot=chatPanel?.retire();chatPanel=null
        if(keepDialogue){if(snapshot!=null)minimizedDialogue=snapshot}
        else minimizedDialogue=emptyList()
        if(!keepSignal){CompanionIncomingSignal.close(signalLease);signalLease=null}
        signalButton=null;signalSanctuaryButton=null;signalDismissButton=null;signalCard=null;signalReminderAvailable=false;orbDrawable?.stopPulse();orbDrawable=null;orbButton=null
        val old=window;window=null
        if(old!=null){
            // Hide immediately even if WindowManager removal errors; Home cannot
            // race a still-visible foreign window on the same UI thread.
            old.visibility=View.GONE
            runCatching{getSystemService(WindowManager::class.java)?.removeViewImmediate(old)}
        }
        CompanionSurfaceOwnership.outsideWindow(this,false)
    }
    override fun onConfigurationChanged(newConfig:android.content.res.Configuration){
        super.onConfigurationChanged(newConfig)
        // Refit the same shared bubble; do not extend session scope or permission.
        if(voiceTicket==null)hide(keepSignal=permitted()) else if(window!=null)hide(keepSignal=true)
        loadPosition()
    }
    override fun onDestroy(){
        cancelVoiceHandoff()
        permit=null;scope.cancel();hide();CompanionSurfaceOwnership.unbindOutside(this)
        if(receiverRegistered)runCatching{unregisterReceiver(screenOff)}
        sessionState.value=null
        running.value=false
        super.onDestroy()
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density).toInt()
    private fun notification(status:SessionStatus):Notification{
        val manager=checkNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"Nova Companion session",NotificationManager.IMPORTANCE_LOW).apply{
            description="Visible while outside-app Companion is enabled";lockscreenVisibility=Notification.VISIBILITY_SECRET
        })
        check(manager.getNotificationChannel(CHANNEL).importance!=NotificationManager.IMPORTANCE_NONE)
        val stop=PendingIntent.getService(this,17291,pauseActionIntent(this,status,false).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE)
        // Intent extras alone do not distinguish PendingIntent identities. Give this revision
        // its own explicit, immutable intent so a retained old control cannot be updated in place.
        val pause=PendingIntent.getService(this,17292,pauseActionIntent(this,status,!status.paused),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.mipmap.ic_launcher)
             .setContentTitle("Nova Companion").setContentText(when{
                status.suspended -> "Floating assistant suspended"
                status.paused -> "Floating assistant paused"
                status.alwaysOn -> "Always-on floating assistant running"
                else -> "Temporary floating assistant running"
            })
            .setVisibility(Notification.VISIBILITY_SECRET).setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true).addAction(Notification.Action.Builder(null,if(status.paused)"Resume" else "Pause",pause).build())
            .addAction(Notification.Action.Builder(null,"Stop",stop).build())
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE).build()
    }
    internal companion object{
        private const val CHANNEL="nova_companion_outside"
        private const val ID=17291
        private const val SAFETY_NOTICE=17293
        private const val STOP="uk.co.traynor.privategallery.COMPANION_OUTSIDE_STOP"
        private const val PAUSE="uk.co.traynor.privategallery.COMPANION_OUTSIDE_PAUSE"
        private const val RESUME="uk.co.traynor.privategallery.COMPANION_OUTSIDE_RESUME"
        private const val TOKEN="companion-session-token"
        private const val EXPIRES="companion-session-expiry"
        private const val REVISION="companion-session-revision"
        private data class Permit(val token:String,val apps:Set<String>,val expires:Long,val acceptBefore:Long,
            val alwaysId:String?=null,val initialPaused:Boolean=false)
        private var pending:Permit?=null
        private val running=MutableStateFlow(false)
        private val sessionState=MutableStateFlow<SessionStatus?>(null)
        val active=running.asStateFlow()
        internal val session=sessionState.asStateFlow()
        @Synchronized private fun takePermit():Permit?=pending.also{pending=null}?.takeIf{SystemClock.elapsedRealtime()<it.acceptBefore}
        private fun state(context:Context,expires:Long,paused:Boolean,alwaysApproved:Boolean=false):CompanionOutsidePolicy.State = runCatching {
            val now=SystemClock.elapsedRealtime()
            val optedIn=runCatching{context.getSharedPreferences("nova-companion",Context.MODE_PRIVATE).getBoolean("enabled",false)}.getOrDefault(false)
            val manager=context.getSystemService(NotificationManager::class.java)
            val keyguard=context.getSystemService(KeyguardManager::class.java)
            val driving=uk.co.traynor.privategallery.novaos2.working.WorkingState.decode(
                uk.co.traynor.privategallery.novaos2.NovaSystemConfig(context.applicationContext,"working-mode").read()?.let { org.json.JSONObject(it) }
            ).active?.driving==true
            CompanionOutsidePolicy.State(
                optedIn&&!BuildConfig.NOVAOS_TEST_EDITION,
                SanctuaryGuardian.hasUsageAccess(context)&&Settings.canDrawOverlays(context),
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED&&
                    manager?.areNotificationsEnabled()==true&&manager.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE,
                keyguard!=null&&!keyguard.isDeviceLocked&&!keyguard.isKeyguardLocked&&
                    context.getSystemService(UserManager::class.java)?.isUserUnlocked==true,
                context.getSystemService(PowerManager::class.java)?.isInteractive==true,
                normalLauncherMode(context)&&!driving&&intelligencePrivateAllowed(context)&&SanctuaryStore.get(context).current.value==null,
                SanctuaryGuardian.resolvedHomePackage(context)==context.packageName,
                expires,now,paused,alwaysApproved)
        }.getOrElse { CompanionOutsidePolicy.State(false,false,false,false,false,false,false,0L,0L,true) }
        private fun grantState(context:Context,grant:Permit,paused:Boolean):CompanionOutsidePolicy.State {
            val alwaysApproved=grant.alwaysId!=null&&CompanionAlwaysGrant.current(context)?.let{
                it.id==grant.alwaysId&&it.apps==grant.apps&&it.paused==paused
            }==true
            return state(context,grant.expires,paused,alwaysApproved)
        }
        internal fun normalLauncherMode(context:Context):Boolean =
            uk.co.traynor.privategallery.novaos2.LauncherEnvironment.current(context)==uk.co.traynor.privategallery.novaos2.LauncherEnvironment.NORMAL
        fun available(context:Context):Boolean=runCatching{
            CompanionOutsidePolicy.canRun(state(context,CompanionOutsidePolicy.expiryFor(SystemClock.elapsedRealtime(),60),false))
        }.getOrDefault(false)
        /** Review alone grants nothing. Commit checks current device/launcher state and exact selected scope. */
        @Synchronized internal fun startReviewed(context:Context,reviewed:CompanionOutsidePolicy.StartSelection,
            currentApps:Set<String>,currentMinutes:Int,reviewedSigners:Map<String,String>?=null):Boolean{
            val always=currentMinutes==CompanionOutsidePolicy.ALWAYS
            val expiry=if(always) CompanionOutsidePolicy.ALWAYS_EXPIRY else
                CompanionOutsidePolicy.expiryFor(SystemClock.elapsedRealtime(),currentMinutes)
            if(!CompanionOutsidePolicy.canConfirmStart(state(context,expiry,false,always),reviewed,currentApps,currentMinutes,true))return false
            if(!always)return start(context,currentApps,currentMinutes)
            if(running.value||!available(context))return false
            val pins=reviewedSigners?:return false
            val saved=CompanionAlwaysGrant.create(context,currentApps,pins)?:run {
                postSafetyNotice(context);return false
            }
            if(startAlways(context,saved)){clearSafetyNotice(context);return true}
            // Failed first activation is not a silent grant for later activation.
            if(!CompanionAlwaysGrant.revoke(context))postSafetyNotice(context)
            return false
        }
        @Synchronized fun start(context:Context,apps:Set<String>,minutes:Int=60):Boolean{
            val now=SystemClock.elapsedRealtime()
            val expires=CompanionOutsidePolicy.expiryFor(now,minutes)
            if(pending?.let{now>=it.acceptBefore}==true)pending=null
            if(expires<0L||running.value||pending!=null||!available(context)||!CompanionOutsidePolicy.validApps(apps)||
                CompanionAlwaysGrant.current(context)!=null)return false
            pending=Permit(java.util.UUID.randomUUID().toString(),apps.toSet(),expires,now+10_000L)
            return try{context.startForegroundService(Intent(context,CompanionOutsideService::class.java));true}
            catch(_:Exception){pending=null;false}
        }
        private fun startAlways(context:Context,saved:CompanionAlwaysGrant.Grant):Boolean {
            val now=SystemClock.elapsedRealtime()
            if(pending?.let{now>=it.acceptBefore}==true)pending=null
            if(running.value||pending!=null||CompanionAlwaysGrant.current(context)!=saved||
                !CompanionOutsidePolicy.canRun(state(context,CompanionOutsidePolicy.ALWAYS_EXPIRY,saved.paused,true)))return false
            pending=Permit(java.util.UUID.randomUUID().toString(),saved.apps,CompanionOutsidePolicy.ALWAYS_EXPIRY,
                now+10_000L,saved.id,saved.paused)
            return try{context.startForegroundService(Intent(context,CompanionOutsideService::class.java));true}
            catch(_:Exception){pending=null;false}
        }
        /** Only the admitted, focused Home surface may restore a previously reviewed
         * grant. Never start from boot, a notification or a background observer. */
        @Synchronized internal fun resumeAlwaysFromHome(context:Context):Boolean {
            val saved=CompanionAlwaysGrant.current(context)?:return false
            return startAlways(context,saved)
        }
        internal fun alwaysGrant(context:Context)=CompanionAlwaysGrant.current(context)
        internal val alwaysFailure=CompanionAlwaysGrant.failure
        private fun clearSafetyNotice(context:Context){
            runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(SAFETY_NOTICE) }
        }
        /** Failure notice must remain visible even when the foreground service stops.
         * No app list, personal information, request or chat content is included. */
        private fun postSafetyNotice(context:Context){
            val message=alwaysFailure.value?:return
            runCatching {
                val manager=checkNotNull(context.getSystemService(NotificationManager::class.java))
                manager.createNotificationChannel(NotificationChannel(CHANNEL,"Nova Companion session",NotificationManager.IMPORTANCE_LOW).apply{
                    lockscreenVisibility=Notification.VISIBILITY_SECRET
                })
                manager.notify(SAFETY_NOTICE,Notification.Builder(context,CHANNEL).setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Floating Companion stopped")
                    .setContentText(message).setStyle(Notification.BigTextStyle().bigText(message))
                    .setVisibility(Notification.VISIBILITY_SECRET).setAutoCancel(true).build())
            }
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
            if(!running.value||session.value!=expected||expected.suspended||
                !CompanionOutsidePolicy.canChangePause(state(context,expected.expires,expected.paused,
                    expected.alwaysOn&&CompanionAlwaysGrant.current(context)!=null),paused))return false
            return runCatching{
                context.startService(pauseActionIntent(context,expected,paused))!=null
            }.getOrDefault(false)
        }
        @Synchronized fun stop(context:Context):Boolean{
            pending=null;sessionState.value=null
            val revoked=CompanionAlwaysGrant.revoke(context)
            if(!revoked)postSafetyNotice(context)else clearSafetyNotice(context)
            context.stopService(Intent(context,CompanionOutsideService::class.java))
            return revoked
        }
    }
}



