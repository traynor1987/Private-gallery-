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
import androidx.compose.material3.Switch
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
import uk.co.traynor.privategallery.core.companion.CompanionAlwaysGrant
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
    val storageFailure by CompanionOutsideService.alwaysFailure.collectAsState()
    var remaining by remember{mutableIntStateOf(0)}
    var grantRefresh by remember{mutableIntStateOf(0)}
    val savedGrant=remember(context,active,session,enabled,grantRefresh,storageFailure){
        CompanionOutsideService.alwaysGrant(context)
    }
    var expandUnavailable by remember{mutableStateOf(false)}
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
    var reviewedSigners by remember { mutableStateOf<Map<String,String>?>(null) }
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
    fun canReviewNow()=attached&&enabled&&available&&ready&&!active&&savedGrant==null&&storageFailure==null&&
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
        while(current!=null&&!current.alwaysOn){
            remaining=CompanionOutsidePolicy.remainingMinutes(current.expires,SystemClock.elapsedRealtime())
            if(remaining==0)break
            delay(1_000)
        }
        if(current==null||current.alwaysOn)remaining=0
    }
    if(!enabled&&!active&&savedGrant==null&&storageFailure==null)return
    Column(Modifier.padding(12.dp), verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text("Floating Companion outside Home",style=MaterialTheme.typography.titleMedium)
        Text("Choose supported apps and a timed or Always on session. Uses Android usage access only to identify the foreground package, never reads the screen. Hidden on lock and protected screens.",style=MaterialTheme.typography.bodySmall)
        storageFailure?.let { message ->
            Text(message,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall,
                modifier=Modifier.testTag("companion-always-storage-failure"))
            OutlinedButton(onClick={
                failed=!CompanionOutsideService.stop(context);grantRefresh++
            }){Text("Retry revocation")}
            TextButton(onClick={SanctuaryGuardian.openOverlaySettings(context)}){Text("Android overlay access")}
        }
        if(active){
            val current=session
            Text(when{
                current?.suspended==true -> "Outside-app session suspended"
                current?.paused==true -> "Outside-app session paused"
                else -> "Outside-app session running"
            })
            if(current?.alwaysOn==true)Text("Always on · explicitly enabled")
            if(current?.suspended==true)Text("Hidden until device and protection checks pass.",style=MaterialTheme.typography.bodySmall)
            if(current!=null&&(remaining>0||current.alwaysOn)){
                if(!current.alwaysOn)Text("About $remaining minute(s) remaining")
                OutlinedButton(enabled=enabled&&available&&ready&&!current.suspended,onClick={
                    failed=!CompanionOutsideService.requestPause(context,current,!current.paused)
                }){Text(if(current.paused)"Resume floating Companion" else "Pause floating Companion")}
                if(current.paused)Text(if(current.alwaysOn)"Paused until you resume." else "Paused until you resume or the session expires.",style=MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick={
                failed=!CompanionOutsideService.stop(context);grantRefresh++
            }){Text(if(current?.alwaysOn==true)"Revoke Always on" else "Stop floating Companion")}
            if(failed)Text("Session changed or unavailable. Check permissions and try again.",color=MaterialTheme.colorScheme.error)
        }else if(savedGrant!=null){
            Text("Always on enabled · suspended",style=MaterialTheme.typography.titleSmall)
            Text(CompanionOutsidePolicy.CATALOGUE.filter{it.packageName() in savedGrant.apps}.joinToString(", "){it.label()})
            Text("Restores only from eligible Home with all required permissions. No overlay on protected screens.",style=MaterialTheme.typography.bodySmall)
            if(!ready&&enabled&&available){
                TextButton(onClick={SanctuaryGuardian.openUsageSettings(context)}){Text("Usage access")}
                TextButton(onClick={SanctuaryGuardian.openOverlaySettings(context)}){Text("Overlay access")}
                TextButton(onClick={runCatching{context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))}}){Text("Notification settings")}
            }
            OutlinedButton(enabled=enabled&&available&&ready&&lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),onClick={
                failed=!CompanionOutsideService.resumeAlwaysFromHome(context)
            }){Text("Resume floating Companion")}
            OutlinedButton(onClick={
                failed=!CompanionOutsideService.stop(context);grantRefresh++
            }){Text("Revoke Always on")}
            if(failed)Text("Could not complete the change. Check permissions or storage and try again.",color=MaterialTheme.colorScheme.error)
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
            val installed=matching.filter { appStatuses[it.packageName()]==null }
            val unavailable=matching.filter { appStatuses[it.packageName()]!=null }
            if(matching.isEmpty())Text("No supported apps match your search.",style=MaterialTheme.typography.bodySmall)
            installed.forEach{app->
                val pkg=app.packageName()
                val selectable=enabled&&available
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
                    .testTag("companion-app-$pkg")
                    .toggleable(value=pkg in selected,enabled=selectable,role=Role.Switch,onValueChange={yes->
                        if(selectable){
                            selected=if(yes)selected+pkg else selected-pkg
                            reviewed=null
                        }
                    }),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(app.label())
                        Text(app.category(),style=MaterialTheme.typography.bodySmall,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked=pkg in selected,enabled=selectable,onCheckedChange=null)
                }
            }
            if(unavailable.isNotEmpty()){
                TextButton(onClick={expandUnavailable=!expandUnavailable}){
                    Text(if(expandUnavailable)"Hide unavailable apps (${unavailable.size})" else "Unavailable apps (${unavailable.size})")
                }
                if(expandUnavailable)unavailable.forEach{app->
                    Column(Modifier.fillMaxWidth().padding(vertical=4.dp)){
                        Text(app.label())
                        Text(appStatuses[app.packageName()] ?: "Unavailable",style=MaterialTheme.typography.bodySmall,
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
                NovaCompactRow("Session duration", companionOutsideDurationLabel(minutes), enabled=enabled&&available,
                    onClick={ durationOpen=true }, trailing={ Icon(Icons.Default.ArrowDropDown,null) })
                DropdownMenu(expanded=durationOpen&&enabled&&available,onDismissRequest={durationOpen=false}) {
                    listOf(15,30,60,CompanionOutsidePolicy.ALWAYS).forEach { duration ->
                        DropdownMenuItem(text={Text(companionOutsideDurationLabel(duration))},
                            leadingIcon={RadioButton(selected=minutes==duration,onClick=null)},
                            enabled=enabled&&available,
                            onClick={durationOpen=false; if(enabled&&available)minutes=duration})
                    }
                }
            }
            OutlinedButton(enabled=ready&&enabled&&available&&storageFailure==null&&CompanionOutsidePolicy.validApps(selected)&&
                selected.all{appStatuses[it]==null}&&reviewed==null,onClick={
                if(canReviewNow()){
                    if(selectedInstalled()){
                        reviewedSigners=if(minutes==CompanionOutsidePolicy.ALWAYS)
                            CompanionAlwaysGrant.signerSnapshot(context,selected) else null
                        if(minutes!=CompanionOutsidePolicy.ALWAYS||reviewedSigners!=null)
                            reviewed=CompanionOutsidePolicy.reviewSelection(selected,minutes)
                        else {failed=true;refreshCatalogue++}
                    } else {failed=true;refreshCatalogue++}
                }
            },modifier=Modifier.testTag("companion-outside-review-start")){Text("Review floating session · ${if(minutes==CompanionOutsidePolicy.ALWAYS)"Always on" else "$minutes min"}")}
            reviewed?.let{review->
                CompanionOutsideStartReview(review,
                    allowed={reviewed===review&&canReviewNow()&&review.apps()==selected&&review.minutes()==minutes},
                    onDismiss={reviewed=null},
                    onConfirm={
                        if(reviewed===review&&canReviewNow()&&review.apps()==selected&&review.minutes()==minutes){
                            reviewed=null
                            if(selectedInstalled()){
                                failed=!CompanionOutsideService.startReviewed(context,review,selected,minutes,reviewedSigners)
                                reviewedSigners=null
                                if(!failed){selected=emptySet();grantRefresh++}
                            }else{failed=true;refreshCatalogue++}
                        }
                    })
            }
            if(failed)Text("Session unavailable. Check permissions and try again.",color=MaterialTheme.colorScheme.error)
        }
    }
}

private fun companionOutsideDurationLabel(minutes:Int)=
    if(minutes==CompanionOutsidePolicy.ALWAYS) "Always on" else "$minutes minutes"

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
            Text("Duration: ${companionOutsideDurationLabel(reviewed.minutes())}",modifier=Modifier.testTag("companion-start-reviewed-duration"))
            Text(if(reviewed.minutes()==CompanionOutsidePolicy.ALWAYS)
                "Always on retains approval for only these exact installed app signing identities until you revoke it. A reinstalled app or changed or unavailable signing identity ends approval. It hides and stops foreground checks during lock, Sanctuary, Driving/Desktop Mode or protected screens, and stops on permission loss. If Android ends the service, it can restore from eligible Home. It does not read the screen or grant access to private data or AI."
            else "Only these selected supported apps. The floating assistant stops at lock, Driving/Desktop Mode, Sanctuary, permission loss or expiry. It does not read the screen or grant a private session. Pausing suspends foreground checks; resuming requires confirmation and never extends the expiry.",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                TextButton(onClick={if(attached&&liveReview===reviewed)liveDismiss()}){Text("Cancel")}
                OutlinedButton(enabled=attached&&allowed(),
                    onClick={if(attached&&liveReview===reviewed&&liveAllowed())liveConfirm()},
                    modifier=Modifier.testTag("companion-outside-confirm-start")){Text("Start floating session")}
            }
        }
    }
}

