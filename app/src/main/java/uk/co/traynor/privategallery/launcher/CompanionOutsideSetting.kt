package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.NovaCompactRow
import uk.co.traynor.privategallery.ui.NovaCompactDivider
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.companion.CompanionOutsideService
import uk.co.traynor.privategallery.core.companion.CompanionOutsidePolicy
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryGuardian

/** Only exact known safe catalogue entries are inspected. Unrecognised apps
 * are never queried, displayed, or admitted by an owner-entered package string. */
internal fun companionOutsideAppUnavailableReason(context:Context,pkg:String):String? {
    if(pkg !in CompanionOutsidePolicy.SUPPORTED)return "Not supported for floating sessions"
    return try {
        @Suppress("DEPRECATION")
        val app=context.packageManager.getApplicationInfo(pkg,0)
        when {
            !app.enabled -> "Disabled in Android"
            context.packageManager.getLaunchIntentForPackage(pkg)==null -> "No launchable activity in this profile"
            else -> null
        }
    }catch(_:PackageManager.NameNotFoundException){
        "Not installed or unavailable in this Android profile"
    }catch(_:Exception){
        "Android could not verify this app"
    }
}

@Composable internal fun CompanionOutsideSetting(enabled:Boolean,available:Boolean){
    if(uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION){
        if(enabled)Text("Outside-app Companion is disabled in Test Edition. Home-only tools remain available.",style=MaterialTheme.typography.bodySmall)
        return
    }
    val context=LocalContext.current
    val active by CompanionOutsideService.active.collectAsState()
    val session by CompanionOutsideService.session.collectAsState()
    var remaining by remember{mutableIntStateOf(0)}
    var minutes by remember(enabled){mutableIntStateOf(60)}
    var selected by remember(enabled){mutableStateOf(emptySet<String>())}
    var catalogueQuery by remember{mutableStateOf("")}
    fun appAvailability()=CompanionOutsidePolicy.CATALOGUE.associate {
        it.packageName() to companionOutsideAppUnavailableReason(context,it.packageName())
    }
    var appStatuses by remember(context){mutableStateOf(CompanionOutsidePolicy.CATALOGUE.associate {
        it.packageName() to ("Checking availability…" as String?)
    })}
    var refreshCatalogue by remember(context){mutableIntStateOf(0)}
    var ready by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    var reviewed by remember{mutableStateOf<CompanionOutsidePolicy.StartSelection?>(null)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var attached by remember{mutableStateOf(true)}
    DisposableEffect(lifecycle){
        attached=true
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_PAUSE||event==Lifecycle.Event.ON_STOP)reviewed=null
            if(event==Lifecycle.Event.ON_RESUME)refreshCatalogue++
        }
        lifecycle.addObserver(observer)
        onDispose{attached=false;reviewed=null;lifecycle.removeObserver(observer)}
    }
    fun canReviewNow()=attached&&enabled&&available&&ready&&!active&&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)&&CompanionOutsideService.available(context)&&
        CompanionOutsidePolicy.validApps(selected)&&selected.all{appStatuses.containsKey(it)&&appStatuses[it]==null}
    // Recheck the exact chosen packages at the explicit Review/Confirm clicks,
    // not from a repeated composition or the live 1-second permission refresh.
    fun selectedInstalled()=selected.all{companionOutsideAppUnavailableReason(context,it)==null}
    LaunchedEffect(reviewed,enabled,available,ready,active,selected,minutes,appStatuses){
        val current=reviewed
        if(current!=null&&(!canReviewNow()||current.apps()!=selected||current.minutes()!=minutes))reviewed=null
    }
    LaunchedEffect(enabled,available){
        while(true){
            ready=enabled&&available&&CompanionOutsideService.available(context)
            delay(1_000)
        }
    }
    // Refresh the small catalogue only on entry/resume, explicit refresh or
    // session completion. Avoid repeated PackageManager calls on the UI thread.
    LaunchedEffect(context,enabled,active,refreshCatalogue){
        if(enabled&&!active){
            val verified=withContext(Dispatchers.IO){appAvailability()}
            appStatuses=verified
            val remainingSelected=selected.filterTo(mutableSetOf()){
                verified.containsKey(it)&&verified[it]==null
            }
            if(remainingSelected!=selected){
                selected=remainingSelected
                reviewed=null
            }
        }
    }
    LaunchedEffect(session){
        val current=session
        while(current!=null){
            remaining=CompanionOutsidePolicy.remainingMinutes(current.expires,SystemClock.elapsedRealtime())
            if(remaining==0)break
            delay(1_000)
        }
        if(current==null)remaining=0
    }
    if(!enabled&&!active)return
    Column(Modifier.padding(12.dp), verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text("Floating Companion outside Home",style=MaterialTheme.typography.titleMedium)
        Text("Choose installed, supported apps for a temporary 15, 30 or 60 minute session. Uses Android usage access to identify the foreground package, never reads the screen. Stops at lock, Sanctuary, Driving/Desktop Mode, permission loss or expiry.",style=MaterialTheme.typography.bodySmall)
        if(active){
            val current=session
            Text(if(current?.paused==true)"Outside-app session paused" else "Outside-app session running")
            if(current!=null&&remaining>0){
                Text("About $remaining minute(s) remaining")
                OutlinedButton(enabled=enabled&&available&&ready,onClick={
                    failed=!CompanionOutsideService.requestPause(context,current,!current.paused)
                }){Text(if(current.paused)"Resume floating Companion" else "Pause floating Companion")}
                if(current.paused)Text("Paused until you resume or the session expires.",style=MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick={CompanionOutsideService.stop(context)}){Text("Stop floating Companion")}
            if(failed)Text("Session changed or unavailable. Check permissions and try again.",color=MaterialTheme.colorScheme.error)
        }else{
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("Approved apps · ${selected.size} selected",style=MaterialTheme.typography.titleSmall,
                    modifier=Modifier.weight(1f))
                TextButton(enabled=enabled&&available,onClick={refreshCatalogue++}){Text("Refresh")}
            }
            OutlinedTextField(
                value=catalogueQuery,onValueChange={catalogueQuery=it.take(60)},singleLine=true,
                label={Text("Find supported apps")},modifier=Modifier.fillMaxWidth().testTag("companion-app-search"),
                enabled=enabled&&available
            )
            val matching=CompanionOutsidePolicy.CATALOGUE.filter { app ->
                val q=catalogueQuery.trim()
                q.isEmpty()||app.label().contains(q,ignoreCase=true)||app.category().contains(q,ignoreCase=true)
            }
            if(matching.isEmpty()){
                Text("No supported apps match your search.",style=MaterialTheme.typography.bodySmall)
            }else matching.sortedBy{appStatuses[it.packageName()]!=null}.forEach{app->
                val pkg=app.packageName()
                val reason=appStatuses[pkg]
                val selectable=enabled&&available&&reason==null
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
                    .testTag("companion-app-$pkg")
                    .toggleable(value=pkg in selected,enabled=selectable,role=Role.Checkbox,onValueChange={yes->
                        if(selectable){
                            selected=if(yes)selected+pkg else selected-pkg
                            reviewed=null
                        }
                    }),verticalAlignment=Alignment.CenterVertically){
                    Checkbox(checked=pkg in selected,enabled=selectable,onCheckedChange=null)
                    Column(Modifier.weight(1f)){
                        Text(app.label())
                        Text(reason?:app.category(),style=MaterialTheme.typography.bodySmall,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text("Messaging, browser, banking, system and unknown apps are unavailable to protect sensitive screens. Unsupported app packages cannot be added manually.",style=MaterialTheme.typography.bodySmall)
            if(!ready&&enabled&&available){
                Text("Requires Nova as Home, Android usage access, overlay access and notifications.",style=MaterialTheme.typography.bodySmall)
                TextButton(onClick={SanctuaryGuardian.openUsageSettings(context)}){Text("Usage access")}
                TextButton(onClick={SanctuaryGuardian.openOverlaySettings(context)}){Text("Overlay access")}
                TextButton(onClick={runCatching{context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))}}){Text("Notification settings")}
            }
            var durationOpen by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxWidth()) {
                NovaCompactRow("Session duration", "$minutes minutes", enabled=enabled&&available,
                    onClick={ durationOpen=true }, trailing={ Icon(Icons.Default.ArrowDropDown,null) })
                DropdownMenu(expanded=durationOpen&&enabled&&available,onDismissRequest={durationOpen=false}) {
                    listOf(15,30,60).forEach { duration ->
                        DropdownMenuItem(text={Text("$duration minutes")},
                            leadingIcon={RadioButton(selected=minutes==duration,onClick=null)},
                            enabled=enabled&&available,
                            onClick={durationOpen=false; if(enabled&&available)minutes=duration})
                    }
                }
            }
            OutlinedButton(enabled=ready&&enabled&&available&&CompanionOutsidePolicy.validApps(selected)&&
                selected.all{appStatuses[it]==null}&&reviewed==null,onClick={
                if(canReviewNow()){
                    if(selectedInstalled())reviewed=CompanionOutsidePolicy.reviewSelection(selected,minutes)
                    else {failed=true;refreshCatalogue++}
                }
            },modifier=Modifier.testTag("companion-outside-review-start")){Text("Review floating session · $minutes min")}
            reviewed?.let{review->
                CompanionOutsideStartReview(review,
                    allowed={reviewed===review&&canReviewNow()&&review.apps()==selected&&review.minutes()==minutes},
                    onDismiss={reviewed=null},
                    onConfirm={
                        if(reviewed===review&&canReviewNow()&&review.apps()==selected&&review.minutes()==minutes){
                            reviewed=null
                            if(selectedInstalled()){
                                failed=!CompanionOutsideService.startReviewed(context,review,selected,minutes)
                                if(!failed)selected=emptySet()
                            }else{failed=true;refreshCatalogue++}
                        }
                    })
            }
            if(failed)Text("Session unavailable. Check permissions and try again.",color=MaterialTheme.colorScheme.error)
        }
    }
}

/** Displays only exact supported catalogue labels and duration; no grant until the owner confirms. */
@Composable internal fun CompanionOutsideStartReview(
    reviewed:CompanionOutsidePolicy.StartSelection,
    allowed:()->Boolean,
    onDismiss:()->Unit,
    onConfirm:()->Unit,
){
    val liveReview by rememberUpdatedState(reviewed)
    val liveAllowed by rememberUpdatedState(allowed)
    val liveConfirm by rememberUpdatedState(onConfirm)
    val liveDismiss by rememberUpdatedState(onDismiss)
    var attached by remember(reviewed){mutableStateOf(true)}
    DisposableEffect(reviewed){
        attached=true
        onDispose{attached=false}
    }
    val labels=CompanionOutsidePolicy.CATALOGUE.filter{it.packageName() in reviewed.apps()}.joinToString(", "){it.label()}
    // Inline review preserves the Home activity's normal foreground and authority checks.
    Card(Modifier.fillMaxWidth().testTag("companion-outside-start-review")){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Confirm floating session",style=MaterialTheme.typography.titleSmall)
            Text("Apps: $labels",modifier=Modifier.testTag("companion-start-reviewed-apps"))
            Text("Duration: ${reviewed.minutes()} minutes",modifier=Modifier.testTag("companion-start-reviewed-duration"))
            Text("Only these selected supported apps. The floating assistant stops at lock, Driving/Desktop Mode, Sanctuary, permission loss or expiry. It does not read the screen or grant a private session. Pausing suspends foreground checks; resuming requires confirmation and never extends the expiry.",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                TextButton(onClick={if(attached&&liveReview===reviewed)liveDismiss()}){Text("Cancel")}
                OutlinedButton(enabled=attached&&allowed(),
                    onClick={if(attached&&liveReview===reviewed&&liveAllowed())liveConfirm()},
                    modifier=Modifier.testTag("companion-outside-confirm-start")){Text("Start floating session")}
            }
        }
    }
}
