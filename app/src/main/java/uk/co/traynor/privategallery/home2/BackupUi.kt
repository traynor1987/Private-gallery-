package uk.co.traynor.privategallery.home2

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import uk.co.traynor.privategallery.core.backup.*
import uk.co.traynor.privategallery.core.crypto.RecoveryKey
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog
import uk.co.traynor.privategallery.core.home2.WallpaperOwner

private class BackupPickerTicket(val restore:Boolean,val tree:Boolean=false){var delivered=false;var uri:Uri?=null}
private data class BackupNotice(val message: String, val failed: Boolean = false)

/** Pending SAF requests retain only a ticket and URI. Fresh same-auth authority is acquired on resume. */
@Composable internal fun BackupHost(owner:WallpaperOwner,visible:Boolean,onClose:()->Unit,onSettingsRestored:()->Unit={}){
 val context=LocalContext.current
 val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
 val scope=rememberCoroutineScope{Dispatchers.Main.immediate}
 var resumed by remember(owner){mutableStateOf(lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))}
 var active by remember(owner){mutableStateOf<BackupCoordinator?>(null)}
 var pending by remember(owner){mutableStateOf<BackupPickerTicket?>(null)}
 var delivered by remember(owner){mutableStateOf<BackupPickerTicket?>(null)}
 var selected by remember(owner){mutableStateOf<Uri?>(null)}
 var automaticTree by remember(owner){mutableStateOf<Uri?>(null)}
 var automaticArmed by remember(owner){mutableStateOf(false)}
 var automaticUnavailable by remember(owner){mutableStateOf(false)}
 var automaticDays by remember(owner){mutableIntStateOf(1)}
 var preferredClock by remember(owner){mutableStateOf(false)}
 var preferredTime by remember(owner){mutableStateOf("09:00")}
 var restoring by remember(owner){mutableStateOf(false)}
 var recovery by remember(owner){mutableStateOf("")}
 var saved by remember(owner){mutableStateOf(false)}
 var includeHealth by remember(owner){mutableStateOf(false)}
 var includeNovaMemory by remember(owner){mutableStateOf(false)}
 var includeNovaConversation by remember(owner){mutableStateOf(false)}
 var plan by remember(owner){mutableStateOf<BackupCoordinator.RestorePlan?>(null)}
 var restoreFavourite by remember(plan){mutableStateOf(false)}
 var confirmLauncher by remember(owner){mutableStateOf(false)}
 var confirmDesktop by remember(owner){mutableStateOf(false)}
 var confirmNovaMemory by remember(plan){mutableStateOf(false)}
 var confirmNovaConversation by remember(plan){mutableStateOf(false)}
 var confirmFull by remember(owner){mutableStateOf(false)}
 var confirmSettings by remember(owner){mutableStateOf(false)}
 var busy by remember(owner){mutableStateOf(false)}
 var exportProgress by remember(owner){mutableStateOf<MutableStateFlow<BackupProgress?>?>(null)}
 var exportStage by remember(owner){mutableStateOf<BackupProgress?>(null)}
 var notice by remember(owner){mutableStateOf<BackupNotice?>(null)}
 var history by remember(owner){mutableStateOf<BackupCoordinator.HistorySnapshot?>(null)}
 var storage by remember(owner){mutableStateOf<Long?>(null)}
 var job by remember(owner){mutableStateOf<Job?>(null)}
 var charging by remember(owner){mutableStateOf(true)}
 var wifi by remember(owner){mutableStateOf(true)}
 var schedule by remember(owner){mutableStateOf("")}
 val closeCallback by rememberUpdatedState(onClose)
 fun clearProgress(){exportProgress=null;exportStage=null}
 fun retire(){clearProgress();job?.cancel();job=null;plan?.close();plan=null;active?.close();active=null;recovery="";selected=null;automaticTree=null;saved=false;includeHealth=false;includeNovaMemory=false;includeNovaConversation=false;notice=null;history=null;storage=null;busy=false}
 fun dismiss(){retire();pending=null;delivered=null;owner.close();closeCallback()}
 fun operation(secret:CharArray?=null,refreshStorage:Boolean=false,afterSuccess:(()->Unit)?=null,progress:MutableStateFlow<BackupProgress?>?=null,block:suspend (BackupCoordinator)->String){
  val captured=active?:return;if(busy)return;busy=true;notice=null;clearProgress();exportProgress=progress
  job=scope.launch {
   try{
    val (message,snapshot,updatedStorage)=withContext(Dispatchers.IO){
     val message=block(captured)
     Triple(message,captured.historySnapshot(),if(refreshStorage)runCatching{captured.storageBytes()}.getOrNull()else null)
    }
    ensureActive()
    var completed=false
    captured.access.publishIfCurrent{if(active===captured){notice=BackupNotice(message);history=snapshot;if(refreshStorage)storage=updatedStorage;clearProgress();busy=false;completed=true}}
    if(completed)afterSuccess?.invoke()
   }
   catch(cancelled:CancellationException){throw cancelled}
   catch(_:Exception){
    val failedHistory=withContext(Dispatchers.IO){runCatching{captured.historySnapshot()}.getOrNull()}
    if(active===captured&&captured.current())captured.access.publishIfCurrent{
     notice=BackupNotice("The operation failed or was interrupted. Existing media is preserved. The destination document may be incomplete.",failed=true)
     history=failedHistory;clearProgress();busy=false
    }
   }
  }
  job?.invokeOnCompletion{secret?.fill('\u0000')}
 }
 // Only the currently active operation and its coordinator may publish progress.
 LaunchedEffect(active,exportProgress){
  val captured=active?:return@LaunchedEffect
  val progress=exportProgress?:return@LaunchedEffect
  progress.collect{stage->
   // A worker can emit StateFlow progress; Compose test dispatchers may resume collection there.
   // Enter Main before touching the owner-bound UI or its publication fence.
   withContext(Dispatchers.Main.immediate){
    if(active===captured&&exportProgress===progress&&busy)captured.access.publishIfCurrent{
     if(active===captured&&exportProgress===progress&&busy)exportStage=stage
    }
   }
  }
 }
 val create=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->pending?.takeIf{!it.delivered&&!it.restore&&!it.tree}?.let{it.delivered=true;it.uri=uri;delivered=it}}
 val open=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->pending?.takeIf{!it.delivered&&it.restore&&!it.tree}?.let{it.delivered=true;it.uri=uri;delivered=it}}
 val tree=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->pending?.takeIf{!it.delivered&&it.tree}?.let{it.delivered=true;it.uri=uri;delivered=it}}
 DisposableEffect(owner,lifecycle){
  val observer=androidx.lifecycle.LifecycleEventObserver{_,event->
   if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME)resumed=true
   if(event==androidx.lifecycle.Lifecycle.Event.ON_PAUSE||event==androidx.lifecycle.Lifecycle.Event.ON_STOP){resumed=false;if(pending!=null)retire()else dismiss()}
  };lifecycle.addObserver(observer)
  onDispose{lifecycle.removeObserver(observer);retire();owner.close()}
 }
 DisposableEffect(active){
  val captured=active
  val retirement=captured?.access?.onRetire{android.os.Handler(android.os.Looper.getMainLooper()).post{if(active===captured){if(pending!=null)retire()else dismiss()}}}
  onDispose{retirement?.close()}
 }
 LaunchedEffect(owner){while(isActive){delay(250);if(!owner.current()){dismiss();break}}}
 LaunchedEffect(owner,visible,resumed,delivered){
  if(!visible||!resumed||!owner.current())return@LaunchedEffect
  if(pending!=null&&delivered==null)return@LaunchedEffect
  if(active!=null&&delivered==null)return@LaunchedEffect
  retire();val coordinator=runCatching{owner.openBackup(context)}.getOrNull()?:run{dismiss();return@LaunchedEffect};active=coordinator
  if(coordinator.owner=="primary"){
   val preferences=context.getSharedPreferences("nova-backup-due",0)
   if(delivered==null){
    charging=preferences.getBoolean("charging",true);wifi=preferences.getBoolean("wifi",true)
    automaticDays=preferences.getInt("days",1).takeIf{it==1||it==7}?:1
   }
   automaticUnavailable=false
   automaticArmed=runCatching{AutomaticBackupSettings.read(coordinator.space)?.use{config->
    automaticUnavailable=runCatching{config.preferredMinute!=BackupSchedule.preferredMinute(context)}.getOrDefault(true)
    if(delivered==null){
     preferredClock=config.preferredMinute!=null
     preferredTime=config.preferredMinute?.let{java.time.LocalTime.of(it/60,it%60).toString()}?:"09:00"
    }
    true
   }?:run{
    if(delivered==null){preferredClock=false;preferredTime="09:00"}
    false
   }}.getOrElse{automaticUnavailable=true;false}
   schedule=BackupSchedule.status(context)
  }
  val ticket=delivered;pending=null;delivered=null
  if(ticket?.uri!=null){
   if(ticket.tree)automaticTree=ticket.uri else {selected=ticket.uri;restoring=ticket.restore}
   if(!ticket.restore){val key=RecoveryKey.generate();try{recovery=key.concatToString()}finally{key.fill('\u0000')}}
  }
 }
 LaunchedEffect(active){
  val coordinator=active?:return@LaunchedEffect
  val currentJob=job
  val snapshot=try {
   withContext(Dispatchers.IO){coordinator.historySnapshot() to coordinator.storageBytes()}
  }catch(cancelled:CancellationException){throw cancelled}catch(_:Exception){null}
  withContext(Dispatchers.Main.immediate){
   if(active===coordinator&&job===currentJob)coordinator.access.publishIfCurrent{
    if(snapshot==null)notice=BackupNotice("Encrypted storage could not be read. Existing data is preserved.",failed=true)
    else {history=snapshot.first;storage=snapshot.second}
   }
  }
 }
 if(!visible||!resumed||active==null)return
 val coordinator=active!!
 PanicHomeDialog(
  onDismissRequest={dismiss()},
  properties=DialogProperties(usePlatformDefaultWidth=false,securePolicy=SecureFlagPolicy.SecureOn),
 ){
  BackupDashboardTheme{
  Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
   Column(Modifier.fillMaxSize().safeDrawingPadding().testTag("nova-backup"),horizontalAlignment=Alignment.CenterHorizontally){
    BackupTopBar(busy,onClose={dismiss()})
    if(busy){
     val progress=exportStage
     val fraction=progress?.fraction
     if(fraction==null)LinearProgressIndicator(Modifier.fillMaxWidth().testTag("backup-progress"))
     else LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth().testTag("backup-progress"))
     Text(progress?.let{if(it.stage.ordinal<BackupExportStage.entries.size)"Step ${it.stage.ordinal+1} of ${BackupExportStage.entries.size} · ${backupStageLabel(it.stage)}" else backupStageLabel(it.stage)}?:"Working securely…",
      Modifier.padding(6.dp).testTag("backup-progress-stage"),style=MaterialTheme.typography.labelMedium)
     if(progress!=null){
      val bytes=progress.bytesDone
      val total=progress.totalBytes
      if(bytes!=null) Text(if(total==null)"$bytes bytes read" else "$bytes / $total bytes · ${(bytes*100/total)}% of this step",
       Modifier.testTag("backup-progress-bytes"),style=MaterialTheme.typography.bodySmall)
      if(progress.filesDone!=null) Text("${progress.filesDone} / ${progress.totalFiles} media payloads processed",Modifier.testTag("backup-progress-files"),style=MaterialTheme.typography.bodySmall)
     }
     Text("Cancel stops further work. Check history before retrying an interrupted restore.",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(4.dp))
    }
    Column(
     Modifier.widthIn(max=840.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(top=8.dp,bottom=20.dp),
     verticalArrangement=Arrangement.spacedBy(14.dp),
    ){
     BackupOverview(
      history,busy,
      onCreate={plan?.close();plan=null;pending=BackupPickerTicket(false);create.launch("nova-backup.novabak")},
      onRestore={plan?.close();plan=null;pending=BackupPickerTicket(true);open.launch(arrayOf("application/octet-stream","*/*"))},
     )
     notice?.let{BackupOperationNotice(it.message,it.failed)}
     if(selected!=null&&plan==null&&(restoring||recovery.isNotEmpty())){
      BackupSection(if(restoring)"Unlock archive"else "Protect your recovery key"){
       if(restoring){
        Text("Enter the recovery key saved when you created this archive.",style=MaterialTheme.typography.bodyMedium)
        OutlinedTextField(recovery,{recovery=it.take(1024)},label={Text("Recovery key")},visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!busy,modifier=Modifier.fillMaxWidth())
        Button(enabled=!busy&&recovery.isNotBlank(),onClick={
         val secret=recovery.toCharArray();recovery="";val uri=selected!!
         val progress=MutableStateFlow<BackupProgress?>(null)
         operation(secret,progress=progress){captured->
          val candidate=captured.preview(SafBackupProvider(context,uri,captured.access),secret,onProgress={progress.value=it})
          withContext(Dispatchers.Main.immediate){
           if(active===captured&&captured.access.publishIfCurrent{plan=candidate})Unit else candidate.close()
          }
          "Archive authenticated. Review the restore choices below."
         }
        }){Text("Validate and preview")}
       }else{
        Text("Save this recovery key outside this device. It is required on a replacement device and cannot be recovered by NovaOS.")
        SelectionContainer{Text(recovery,style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.secondary)}
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(saved,{saved=it},enabled=!busy);Text("I saved the recovery key")}
        if (coordinator.owner == "primary") {
         Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(includeHealth, { includeHealth = it }, enabled = !busy, modifier = Modifier.testTag("backup-include-health"))
          Text("Include my manual Health log in this encrypted backup")
         }
         Text("The selected destination may sync the encrypted archive. Restoring its Health log requires NovaOS 2.4.0 or a compatible newer version.")
         Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(includeNovaMemory,{ includeNovaMemory=it },enabled=!busy,modifier=Modifier.testTag("backup-include-nova-memory"))
          Text("Include saved Nova message analyses and dedup history")
         }
         Text("Optional encrypted Nova Space memory. Includes eligible saved summaries, tags and receipt history, not raw messages, credentials or live consent. Requires NovaOS 2.6.5 or compatible newer reader. Automatic backups exclude this section.")
         Row(verticalAlignment = Alignment.CenterVertically) {
          Checkbox(includeNovaConversation,{ includeNovaConversation=it },enabled=!busy,modifier=Modifier.testTag("backup-include-nova-conversation"))
          Text("Include remembered Nova launcher chat")
         }
         Text("Separately includes the saved owner-entered questions and Nova replies, if enabled, not private Space chat or cloud permissions. Encrypted with this archive; requires NovaOS 2.6.6 or newer. Automatic backups exclude it.")
        }
        Button(enabled=!busy&&saved&&recovery.isNotBlank(),onClick={
         val secret=recovery.toCharArray();recovery="";val uri=selected!!
         val withHealth = coordinator.owner == "primary" && includeHealth
         val withNovaMemory = coordinator.owner == "primary" && includeNovaMemory
         val withNovaConversation = coordinator.owner == "primary" && includeNovaConversation
         includeHealth = false
         includeNovaMemory = false
         includeNovaConversation = false
         val progress=MutableStateFlow<BackupProgress?>(null)
         operation(secret,progress=progress){captured->
          val receipt=captured.exportWithProgress(SafBackupProvider(context,uri,captured.access),secret,includeHealth=withHealth,includeNovaMemory=withNovaMemory,includeNovaConversation=withNovaConversation,
           onProgress={progress.value=it})
          "Destination verified · ${receipt.items} media items · ${backupSizeDisplay(receipt.bytes)}\nSHA-256 ${receipt.sha256}"
         }
        }){Text("Encrypt and verify destination")}
       }
      }
     }
     plan?.let{candidate->
      BackupSection("Restore preview"){
       BackupDetail("Media in this archive",backupSizeDisplay(candidate.bytes))
       BackupDetail("Created",backupDate(candidate.created))
       Text("${candidate.media} media items · ${candidate.collections} collections · ${candidate.settings} settings records · ${candidate.apps} saved apps")
       if (candidate.includesHealth) Text("Replacing supported settings will also replace the manual Health log in this Space.")
       if(candidate.includesNovaMemory) {
        Text("Nova memory · ${candidate.novaMemoryAdvisories} saved advisories · ${candidate.novaMemoryReceipts} dedup receipts",modifier=Modifier.testTag("backup-nova-memory-preview"))
        Text("Only exact readable captures already on this device can reconnect to a saved advisory. Missing, protected, or changed captures are skipped. Restoring Nova memory turns automatic cloud analysis off until you grant consent again.")
       }
       if(candidate.includesNovaConversation) {
        Text("Nova launcher chat · ${candidate.novaConversationTurns} saved turns",modifier=Modifier.testTag("backup-nova-conversation-preview"))
        Text("Restore into an empty launcher chat only. Restored dialogue is available on the unlocked launcher with memory enabled; no previous provider binding or permission is restored.")
       }
       Text(
        "Media and collections are added as new copies with fresh identifiers, including duplicate filenames. Existing items are preserved. Backed-up Recently Deleted items return as active copies, preventing expiry from deleting recovered data.",
        style=MaterialTheme.typography.bodyMedium,
       )
       Text(
        "Restore saved app definitions before settings to reconnect their Home shortcuts. Missing shortcuts are omitted. URL queries and fragments are excluded, so saved entrypoints may differ.",
        style=MaterialTheme.typography.bodyMedium,
       )
       Text(
        "Settings replacement is confirmed separately. Existing favourites, gallery sort and retention are preserved. Repeating a media restore creates another copy.",
        style=MaterialTheme.typography.bodyMedium,
       )
       if(candidate.names.isNotEmpty()){
        var namesExpanded by remember(candidate){mutableStateOf(false)}
        TextButton(onClick={namesExpanded=!namesExpanded}){Text(if(namesExpanded)"Hide archive items"else "Show archive items")}
        if(namesExpanded)candidate.names.forEach{Text(it,style=MaterialTheme.typography.bodySmall)}
       }
       Row(verticalAlignment=Alignment.CenterVertically){
        Checkbox(restoreFavourite,{restoreFavourite=it},enabled=!busy)
        Text("Use the archived favourite collection only if this Space has none")
       }
       if(candidate.media>0||candidate.collections>0||candidate.apps>0||candidate.settings>0||candidate.includesLauncher||candidate.includesDesktop||candidate.includesNovaMemory||candidate.includesNovaConversation) {
        Button(enabled=!busy,onClick={confirmFull=true}){Text("Restore everything in this archive…")}
       }
       OutlinedButton(enabled=!busy&&(candidate.media>0||candidate.collections>0),onClick={
        operation(refreshStorage=true){captured->"Restored ${captured.restoreMedia(candidate,restoreFavourite)} media copies and their collections. Existing originals preserved."}
       }){Text("Add media and collections")}
       OutlinedButton(enabled=!busy&&candidate.apps>0,onClick={
        operation{captured->"Added ${captured.restoreApps(candidate)} app definitions with fresh identifiers. Sign in again when you open them; existing apps were preserved."}
       }){Text("Add saved app definitions")}
       OutlinedButton(enabled=!busy&&candidate.settings>0,onClick={confirmSettings=true}){Text("Replace supported settings…")}
       if(candidate.includesNovaMemory) {
        OutlinedButton(enabled=!busy,onClick={confirmNovaMemory=true},modifier=Modifier.testTag("backup-restore-nova-memory")){Text("Restore saved Nova memory…")}
       }
       if(candidate.includesNovaConversation) {
        OutlinedButton(enabled=!busy,onClick={confirmNovaConversation=true},modifier=Modifier.testTag("backup-restore-nova-conversation")){Text("Restore remembered Nova chat…")}
       }
       if(candidate.includesDesktop) {
        OutlinedButton(enabled=!busy,onClick={confirmDesktop=true}){Text("Restore Desktop layouts…")}
       }
       if(candidate.includesLauncher) {
        OutlinedButton(enabled=!busy,onClick={confirmLauncher=true}){Text("Restore Nova Home layouts…")}
        if(candidate.launcherWidgets.isNotEmpty()) {
         var placementsExpanded by remember(candidate){mutableStateOf(false)}
         TextButton(onClick={placementsExpanded=!placementsExpanded}) {
          Text(if(placementsExpanded)"Hide saved widget placements" else "Show saved widget placements")
         }
         if(placementsExpanded) candidate.launcherWidgets.forEach { widget ->
          val display=if(widget.inner)"Inner" else "Cover"
          Text("$display · page ${widget.page+1} · ${widget.provider}"+
           (widget.dimensions?.let{" · $it"}?: ""), style=MaterialTheme.typography.bodySmall)
         }
        }
       }
      }
     }
     BackupOverviewDetails(history,storage)
     if(coordinator.owner=="primary"&&!uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION){
      BackupSection("Automatic local backup"){
       Text(if(automaticUnavailable)"Unavailable · blocked"else if(automaticArmed)"Enabled"else "Off",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
       Text(
        if(automaticUnavailable)"The schedule could not be validated. Automatic backup is blocked while validation fails. Reconfigure or turn off before trying again."
        else if(automaticArmed)"$schedule\nA due backup runs when Home is foreground, this Space is unlocked and the chosen conditions are met. Lock, Panic or background cancels active work. No archive is created while locked."
        else "Choose a folder and save its recovery key to enable scheduled backups. The folder and key are kept encrypted in this Space and excluded from portable backups.",
        style=MaterialTheme.typography.bodyMedium,
       )
       Row(verticalAlignment=Alignment.CenterVertically){Checkbox(charging,{charging=it},enabled=!busy,modifier=Modifier.testTag("backup-charging"));Text("Only while charging")}
       Row(verticalAlignment=Alignment.CenterVertically){Checkbox(wifi,{wifi=it},enabled=!busy,modifier=Modifier.testTag("backup-wifi"));Text("Only on Wi-Fi")}
       Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        listOf("Daily" to 1,"Weekly" to 7).forEach{(label,days)->FilterChip(automaticDays==days,{automaticDays=days},label={Text(label)},enabled=!busy)}
       }
       Row(verticalAlignment=Alignment.CenterVertically){
        Checkbox(preferredClock,{preferredClock=it},enabled=!busy,modifier=Modifier.testTag("backup-preferred-clock"));Text("Preferred local start time")
       }
       val minute=if(preferredClock)AutomaticBackupPolicy.parsePreferredMinute(preferredTime)else null
       val validTime=!preferredClock||minute!=null
       if(preferredClock){
        CoreWorkspaceTimeField(preferredTime,"Time (HH:mm)",!busy,{preferredTime=it},
         invalid=!validTime,errorText="Choose a valid 24-hour time.")
        Text("After the backup becomes due, wait until this local clock time, then use the next eligible unlocked foreground session. This is not an exact alarm.",
         style=MaterialTheme.typography.bodySmall)
       }else Text("Any time when due and otherwise eligible.",style=MaterialTheme.typography.bodySmall)
       OutlinedButton(enabled=!busy,onClick={plan?.close();plan=null;pending=BackupPickerTicket(false,true);tree.launch(null)}){Text("Choose automatic backup folder")}
       if(automaticTree!=null){
        Text("Save this recovery key outside this device. It protects future automatic backups in the selected folder.")
        SelectionContainer{Text(recovery,style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.secondary)}
        Row(verticalAlignment=Alignment.CenterVertically){
         Checkbox(saved,{saved=it},enabled=!busy,modifier=Modifier.testTag("automatic-key-saved"));Text("I saved the automatic backup recovery key")
        }
        Button(enabled=!busy&&saved&&recovery.isNotBlank()&&validTime,onClick={
         val secret=recovery.toCharArray();recovery="";val destination=automaticTree!!;val days=automaticDays;val charge=charging;val network=wifi;val clock=minute
         operation(secret){captured->
          AutomaticBackupSettings.arm(context,captured.space,destination,secret,days,charge,network,clock)
          withContext(Dispatchers.Main.immediate){captured.access.publishIfCurrent{automaticTree=null;saved=false;automaticArmed=true;automaticUnavailable=false;schedule=BackupSchedule.status(context)}}
          "Automatic backups enabled. Keep the recovery key safe; future files are verified after writing."
         }
        }){Text("Enable automatic backup")}
       }
       if(automaticArmed){
        OutlinedButton(enabled=!busy&&validTime,onClick={
         val days=automaticDays;val charge=charging;val network=wifi;val clock=minute
         operation{captured->
          checkNotNull(AutomaticBackupSettings.read(captured.space)).use{config->AutomaticBackupSettings.arm(context,captured.space,config.tree,config.recovery.copyOf(),days,charge,network,clock)}
          withContext(Dispatchers.Main.immediate){captured.access.publishIfCurrent{automaticUnavailable=false;schedule=BackupSchedule.status(context)}}
          "Automatic schedule updated."
         }
        }){Text("Save schedule restrictions")}
       }
       if(automaticArmed||automaticUnavailable){
        TextButton(enabled=!busy,onClick={
         operation{captured->
          AutomaticBackupSettings.disable(context,captured.space)
          withContext(Dispatchers.Main.immediate){captured.access.publishIfCurrent{automaticArmed=false;automaticUnavailable=false;preferredClock=false;preferredTime="09:00";schedule=BackupSchedule.status(context)}}
          "Automatic backups disabled."
         }
        }){Text("Turn automatic backup off")}
       }
      }
     }
     BackupAdvancedDetails(coordinator.owner,history?.events.orEmpty())
    }
   }
  }
  if(confirmFull)PanicHomeAlertDialog(
   onDismissRequest={confirmFull=false},
   title={Text("Restore everything in this archive?")},
   text={Text("Each included section is applied in order. Settings and Home or Desktop layouts replace the included values. Media is added as new copies at the end. If Nova memory is included, verified receipt history is merged and matching saved advisories attach without restoring live cloud consent. Automatic cloud analysis is turned off. Included launcher chat is restored only into an empty launcher conversation, without previous provider permissions. If the restore stops, check the history and resume unfinished sections individually.")},
   confirmButton={TextButton(onClick={
    confirmFull=false
    val candidate=plan?:return@TextButton
    val progress=MutableStateFlow<BackupProgress?>(null)
    operation(refreshStorage=true,afterSuccess=if(candidate.settings>0)({dismiss();onSettingsRestored()})else null,progress=progress){captured->
     val result=captured.restoreAll(candidate,restoreFavourite,onProgress={progress.value=it})
     val remindersReady=!result.settingsRestored||captured.owner!="primary"||runCatching {
      NovaReminders.syncTasks(captured.space,NovaTaskLibrary(captured.space).read().tasks)
      NovaReminders.syncCalendar(captured.space,NovaCalendarLibrary(captured.space).read().events)
     }.isSuccess
     val summary="Restore verified. Added ${result.mediaCopies} media copies and ${result.appDefinitions} saved app definitions." + (result.novaMemory?.let { " Nova memory: ${it.attachedAdvisories} matched, ${it.skippedAdvisories} skipped, ${it.addedReceipts} dedup receipts added. Cloud consent off." } ?: "") + (result.novaConversationTurns?.let { " Nova launcher chat: $it restored turns." } ?: "")
     if(remindersReady)summary else "$summary Reopen Tasks and Calendar to restore their device reminders."
    }
   }){Text("Restore archive")}},
   dismissButton={TextButton(onClick={confirmFull=false}){Text("Cancel")}},
  )
  if(confirmNovaMemory)PanicHomeAlertDialog(
   onDismissRequest={confirmNovaMemory=false},
   title={Text("Restore saved Nova memory?")},
   text={Text("Merge dedup receipt history and attach saved AI advisories to exact matching readable messages only. Existing results and protected messages are untouched. Current automatic consent and queued work are revoked; grant fresh consent to analyse new messages. No message is sent during restore.")},
   confirmButton={TextButton(onClick={
    confirmNovaMemory=false
    val candidate=plan?:return@TextButton
    operation{captured->
     val result=captured.restoreNovaMemory(candidate)
     "Nova memory verified. ${result.addedReceipts} receipts added, ${result.attachedAdvisories} advisories matched, ${result.skippedAdvisories} skipped. Cloud consent off."
    }
   }){Text("Restore Nova memory")}},
   dismissButton={TextButton(onClick={confirmNovaMemory=false}){Text("Cancel")}},
  )
  if(confirmNovaConversation)PanicHomeAlertDialog(
   onDismissRequest={confirmNovaConversation=false},
   title={Text("Restore remembered Nova chat?")},
   text={Text("Restore saved questions and replies into an empty launcher conversation. They will be available while the device is unlocked. Existing nonempty chat is not overwritten; prior provider bindings and cloud consent are not restored. Nothing is sent to a provider.")},
   confirmButton={TextButton(onClick={
    confirmNovaConversation=false
    val candidate=plan?:return@TextButton
    operation{captured-> "Restored ${captured.restoreNovaConversation(candidate)} launcher chat turns. No previous cloud binding restored." }
   }){Text("Restore launcher chat")}},
   dismissButton={TextButton(onClick={confirmNovaConversation=false}){Text("Cancel")}},
  )
  if(confirmDesktop)PanicHomeAlertDialog(
   onDismissRequest={confirmDesktop=false},
   title={Text("Replace Desktop layouts?")},
   text={Text("Restore Desktop presets, split panes, pins and shortcut positions from this archive. App access still follows your current permissions and protections.")},
   confirmButton={TextButton(onClick={
    confirmDesktop=false
    val candidate=plan?:return@TextButton
    operation{captured->captured.restoreDesktop(candidate);"Desktop layouts restored. Reopen Desktop to see them."}
   }){Text("Restore Desktop layouts")}},
   dismissButton={TextButton(onClick={confirmDesktop=false}){Text("Cancel")}},
  )
  if(confirmLauncher)PanicHomeAlertDialog(
   onDismissRequest={confirmLauncher=false},
   title={Text("Replace Nova Home layouts?")},
   text={Text("Restore the cover and inner layouts, folders and portable appearance. Installed apps and current widget bindings keep their Android permissions. Add or rebind missing widgets from Widget Centre.")},
   confirmButton={TextButton(onClick={
    confirmLauncher=false
    val candidate=plan?:return@TextButton
    operation{captured->
     captured.restoreLauncher(candidate)
     "Nova Home layouts restored. Open Home to see both displays."
    }
   }){Text("Restore layouts")}},
   dismissButton={TextButton(onClick={confirmLauncher=false}){Text("Cancel")}},
  )
  if(confirmSettings)PanicHomeAlertDialog(
   onDismissRequest={confirmSettings=false},
   title={Text("Replace supported settings?")},
   text={
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
     Text("The archive replaces the included Home, wallpaper, navigation, notes and app data in this Space.")
     Text("Depending on the archive, this includes Notes, Tasks, Calendar and eligible Clipboard items. Android folder grants and external files stay on this device.")
     Text("Media and authentication settings are preserved. This Space locks after the restore so each screen reloads the restored settings.")
    }
   },
   confirmButton={
    TextButton(onClick={
     confirmSettings=false
     val candidate=plan?:return@TextButton
     operation(afterSuccess={dismiss();onSettingsRestored()}){captured->
      captured.restoreSettings(candidate)
      val remindersRestored = captured.owner != "primary" || runCatching {
       NovaReminders.syncTasks(captured.space, NovaTaskLibrary(captured.space).read().tasks)
       NovaReminders.syncCalendar(captured.space, NovaCalendarLibrary(captured.space).read().events)
      }.isSuccess
      if (remindersRestored) "Supported settings restored."
      else "Settings restored. Reopen Tasks and Calendar to restore Android reminders."
     }
    }){Text("Replace settings")}
   },
   dismissButton={TextButton(onClick={confirmSettings=false}){Text("Cancel")}},
  )
  }
 }
}

private fun backupStageLabel(stage:BackupWorkStage)=when(stage){
 BackupWorkStage.PREPARING->"Preparing backup"
 BackupWorkStage.ENCRYPTING->"Encrypting archive"
 BackupWorkStage.HASHING->"Checking encrypted archive"
 BackupWorkStage.WRITING->"Writing encrypted destination"
 BackupWorkStage.VERIFYING->"Authenticating destination"
 BackupWorkStage.RECORDING->"Saving verification receipt"
 BackupWorkStage.READING_ARCHIVE->"Reading selected encrypted archive"
 BackupWorkStage.AUTHENTICATING_ARCHIVE->"Authenticating archive and preview"
 BackupWorkStage.RESTORING_APPS->"Restoring saved app definitions"
 BackupWorkStage.RESTORING_SETTINGS->"Replacing supported settings"
 BackupWorkStage.RESTORING_LAUNCHER->"Restoring Nova Home layouts"
 BackupWorkStage.RESTORING_DESKTOP->"Restoring Desktop layouts"
 BackupWorkStage.RESTORING_NOVA_MEMORY->"Restoring saved Nova memory"
 BackupWorkStage.RESTORING_MEDIA->"Adding media and collections"
}
