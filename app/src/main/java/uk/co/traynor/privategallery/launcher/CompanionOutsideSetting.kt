package uk.co.traynor.privategallery.launcher

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import uk.co.traynor.privategallery.core.companion.CompanionOutsideService
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryGuardian

@Composable internal fun CompanionOutsideSetting(enabled:Boolean,available:Boolean){
    if(uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION){
        if(enabled)Text("Outside-app Companion is disabled in Test Edition. Home-only tools remain available.",style=MaterialTheme.typography.bodySmall)
        return
    }
    val context=LocalContext.current
    val active by CompanionOutsideService.active.collectAsState()
    var selected by remember(enabled){mutableStateOf(emptySet<String>())}
    var ready by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    LaunchedEffect(enabled,available){
        while(true){ready=enabled&&available&&CompanionOutsideService.available(context);delay(1_000)}
    }
    if(!enabled&&!active)return
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text("Floating Companion outside Home",style=MaterialTheme.typography.titleMedium)
        Text("Choose apps for one temporary hour. Uses Android usage access to identify the foreground app, never reads the screen. Stops at lock, Sanctuary, Driving/Desktop Mode, permission loss or expiry. No private content in the floating window.",style=MaterialTheme.typography.bodySmall)
        if(active){
            Text("Outside-app session running")
            OutlinedButton(onClick={CompanionOutsideService.stop(context)}){Text("Stop floating Companion")}
        }else{
            listOf("YouTube" to "com.google.android.youtube","YouTube Music" to "com.google.android.apps.youtube.music").forEach{(label,pkg)->
                Row(Modifier.fillMaxWidth()){
                    Checkbox(checked=pkg in selected,enabled=enabled&&available,onCheckedChange={yes->
                        selected=if(yes)selected+pkg else selected-pkg
                    })
                    Text(label)
                }
            }
            if(!ready&&enabled&&available){
                Text("Requires Nova as Home, Android usage access, overlay access and notifications.",style=MaterialTheme.typography.bodySmall)
                TextButton(onClick={SanctuaryGuardian.openUsageSettings(context)}){Text("Usage access")}
                TextButton(onClick={SanctuaryGuardian.openOverlaySettings(context)}){Text("Overlay access")}
                TextButton(onClick={runCatching{context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))}}){Text("Notification settings")}
            }
            OutlinedButton(enabled=ready&&selected.isNotEmpty(),onClick={
                failed=!CompanionOutsideService.start(context,selected)
                if(!failed)selected=emptySet()
            }){Text("Start floating session · 1 hour")}
            if(failed)Text("Session unavailable. Check permissions and try again.",color=MaterialTheme.colorScheme.error)
        }
    }
}
