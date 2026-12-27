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
import uk.co.traynor.privategallery.core.companion.CompanionOutsideService
import uk.co.traynor.privategallery.core.companion.CompanionOutsidePolicy
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryGuardian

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
    var ready by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    var reviewed by remember{mutableStateOf<CompanionOutsidePolicy.StartSelection?>(null)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var attached by remember{mutableStateOf(true)}
    DisposableEffect(lifecycle){
        attached=true
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_PAUSE||event==Lifecycle.Event.ON_STOP)reviewed=null
        }
        lifecycle.addObserver(observer)
        onDispose{attached=false;reviewed=null;lifecycle.removeObserver(observer)}
    }
    fun canReviewNow()=attached&&enabled&&available&&ready&&!active&&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)&&CompanionOutsideService.available(context)
    LaunchedEffect(reviewed,enabled,available,ready,active,selected,minutes){
        val current=reviewed
        if(current!=null&&(!canReviewNow()||current.apps()!=selected||current.minutes()!=minutes))reviewed=null
    }
    LaunchedEffect(enabled,available){
        while(true){ready=enabled&&available&&CompanionOutsideService.available(context);delay(1_000)}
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
        Text("Choose media apps for a temporary 15, 30 or 60 minute session. Uses Android usage access to identify the foreground app, never reads the screen. Pause suspends foreground queries; resume requires explicit approval and does not extend the session. Stops at lock, Sanctuary, Driving/Desktop Mode, permission loss or expiry.",style=MaterialTheme.typography.bodySmall)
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
            listOf("YouTube" to "com.google.android.youtube","YouTube Music" to "com.google.android.apps.youtube.music").forEach{(label,pkg)->
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
                    .toggleable(value=pkg in selected, enabled=enabled&&available, role=Role.Checkbox, onValueChange={ yes ->
                        selected=if(yes)selected+pkg else selected-pkg
                    }), verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(checked=pkg in selected,enabled=enabled&&available,onCheckedChange=null)
                    Text(label)
                }
            }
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
            OutlinedButton(enabled=ready&&enabled&&available&&selected.isNotEmpty()&&reviewed==null,onClick={
                if(canReviewNow())reviewed=CompanionOutsidePolicy.reviewSelection(selected,minutes)
            },modifier=Modifier.testTag("companion-outside-review-start")){Text("Review floating session · $minutes min")}
            reviewed?.let{review->
                CompanionOutsideStartReview(review,
                    allowed={reviewed===review&&canReviewNow()&&review.apps()==selected&&review.minutes()==minutes},
                    onDismiss={reviewed=null},
                    onConfirm={
                        if(reviewed===review&&canReviewNow()&&review.apps()==selected&&review.minutes()==minutes){
                            reviewed=null
                            failed=!CompanionOutsideService.startReviewed(context,review,selected,minutes)
                            if(!failed)selected=emptySet()
                        }
                    })
            }
            if(failed)Text("Session unavailable. Check permissions and try again.",color=MaterialTheme.colorScheme.error)
        }
    }
}

/** Displays only known media-app labels and exact duration; no grant until the owner confirms. */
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
    val labels=listOf("YouTube" to "com.google.android.youtube","YouTube Music" to "com.google.android.apps.youtube.music")
        .filter{it.second in reviewed.apps()}.joinToString(", "){it.first}
    // Inline review preserves the Home activity's normal foreground and authority checks.
    Card(Modifier.fillMaxWidth().testTag("companion-outside-start-review")){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Confirm floating session",style=MaterialTheme.typography.titleSmall)
            Text("Apps: $labels",modifier=Modifier.testTag("companion-start-reviewed-apps"))
            Text("Duration: ${reviewed.minutes()} minutes",modifier=Modifier.testTag("companion-start-reviewed-duration"))
            Text("Only these media apps. The floating shortcut stops at lock, Driving/Desktop Mode, Sanctuary, permission loss or expiry. It does not read the screen or grant a private session.",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                TextButton(onClick={if(attached&&liveReview===reviewed)liveDismiss()}){Text("Cancel")}
                OutlinedButton(enabled=attached&&allowed(),
                    onClick={if(attached&&liveReview===reviewed&&liveAllowed())liveConfirm()},
                    modifier=Modifier.testTag("companion-outside-confirm-start")){Text("Start floating session")}
            }
        }
    }
}
