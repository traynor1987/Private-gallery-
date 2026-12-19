package uk.co.traynor.privategallery.home2

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.NativeAppsBridge
import uk.co.traynor.privategallery.core.home2.SpaceContext

/** Existing preview components, backed exclusively by a captured real Space authority. */
@Composable internal fun IntegratedHome(access:EvidenceAccess,visible:Boolean,onLaunch:(String)->Unit,onLock:()->Unit,onPanic:()->Unit,onSwitch:(()->Unit)?,apps:NativeAppsBridge?,nativeThemeFallback:String?=null,onThemeCommitted:(String)->Unit={},onThemeConnection:(PreviewData?)->Unit={},wallpaperOwnerFactory:(()->uk.co.traynor.privategallery.core.home2.WallpaperOwner?)?=null,externalRecentsRequest:Int=0,onRecentsConsumed:()->Unit={},activityFilesTicket:NovaFilesPickerTicket?=null,activityFilesLaunch:((android.content.Intent)->Unit)?=null,coreAppRequest:uk.co.traynor.privategallery.core.home2.NovaCoreApp?=null,onCoreAppRequestConsumed:()->Unit={},onImportPrimaryFile:((android.net.Uri,(String)->Unit)->Unit)?=null,verifyNotebookPin:((CharArray)->Boolean)?=null,onCloseStandaloneCoreApp:(()->Unit)?=null,
 initialWorkspaceTab:WorkspaceTab=WorkspaceTab.SPACE,onWorkspaceChrome:(PrivateWorkspaceAppearance,WorkspaceTab)->Unit={_,_->},
 customiseHome:Boolean=false,onCustomiseHomeConsumed:()->Unit={},initialReminderDraft:Boolean=false) {
 val base=LocalContext.current
 val context=remember(access){SpaceContext(base,access)}
 val coreNavigation=remember(access){PrivateCoreNavigation()}
 val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current
 var live by remember(access){mutableStateOf(true)}
 var message by remember(access){mutableStateOf<String?>(null)}
 val models=remember(access){runCatching {
  val previous=runCatching{uk.co.traynor.privategallery.core.home.HomePreferencesStore(access,true).read()}.getOrNull()
  val names=mapOf("GALLERY" to "photos","VAULT" to "vault","BROWSER" to "browser-v1","PRIVATE_APPS" to "private-apps","EVIDENCE_LOCKER" to "evidence","CAMERA" to "camera","COLLECTIONS" to "collections","RECENTLY_DELETED" to "trash","SETTINGS" to "native-settings","FAVOURITES" to "favourites")
  // Preserve existing real Home ordering when a prior owner layout exists. No Preview import.
  val hasPrior=java.io.File(access.root,"home1710/preferences.enc").isFile
  val legacyOrder=if(hasPrior)previous?.layout?.visible()?.mapNotNull{names[it.name]}else null
  val data=PreviewData(context,apps,onSwitch,legacyOrder,nativeThemeFallback){theme->if(context.current())onThemeCommitted(theme)}
  val widgets=WidgetData(context)
  val mind=MindData(context)
  val history=NovaSearchHistory(context)
  HomeModels(data,widgets,mind,history)
 }}
 val data=models.getOrNull()?.data
 DisposableEffect(access,data){
  if(data!=null&&context.current()){onThemeConnection(data);onThemeCommitted(data.state.theme)}
  onDispose{onThemeConnection(null)}
 }
 val application=base.applicationContext as Application
 val audio=remember(access){MindAudio(application){context.current()&&lifecycle.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)}}
 val video=remember(access){NovaVideoModel(application)}
 val pool=remember(access){PreviewBrowserModel(apps,onLaunch){context.current()}.also{it.currentProfile=context.spaceId}}
 DisposableEffect(access){
  val retire=access.onRetire{android.os.Handler(android.os.Looper.getMainLooper()).post{live=false;coreNavigation.clear();audio.release();video.close();pool.clear();context.close()}}
  onDispose{retire.close();audio.release();video.close();pool.clear();context.close()}
 }
 var backupOwner by remember{mutableStateOf<uk.co.traynor.privategallery.core.home2.WallpaperOwner?>(null)}
 AutomaticBackupHost(access,visible&&backupOwner==null)
 backupOwner?.let{owner->BackupHost(owner,visible,onClose={backupOwner=null},onSettingsRestored=onLock)}
 var wallpaperOwner by remember{mutableStateOf<uk.co.traynor.privategallery.core.home2.WallpaperOwner?>(null)}
 wallpaperOwner?.let{owner->WallpaperEditorHost(owner,visible,onClose={wallpaperOwner=null;if(context.current())models.getOrNull()?.data?.refreshWallpaper()})}
 LaunchedEffect(visible){if(visible&&context.current())models.getOrNull()?.data?.let{it.refreshInstalled();it.refreshWallpaper()}}
 DisposableEffect(lifecycle){val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_PAUSE||event==androidx.lifecycle.Lifecycle.Event.ON_STOP){audio.pause();video.pause()}};lifecycle.lifecycle.addObserver(observer);onDispose{lifecycle.lifecycle.removeObserver(observer)}}
 val filesPicker = if (access.owner == uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.PRIMARY)
  rememberNovaFilesPicker(context,visible&&live,activityFilesTicket,activityFilesLaunch) else null
 NovaHomeStatusBarPolicy(visible&&live&&context.current())
 if(!visible||!live||!context.current())return
 val value=models.getOrElse{
  Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)){Text("Home could not open. Existing encrypted data has been preserved.");TextButton(onClick=onLock){Text("Lock Space")}}
  return
 }
 CompositionLocalProvider(LocalContext provides context){
  val renderHome: @Composable (Profile?) -> Unit = { sharedLayout ->
   NovaPreview(value.data,pool,value.mind,audio,value.widgets,value.history,video,
   onBackup={if(context.current())backupOwner=if(wallpaperOwnerFactory!=null)wallpaperOwnerFactory.invoke()else uk.co.traynor.privategallery.core.home2.WallpaperOwner(access.owner,{context.current()},{access},false)},
   onPickImage={if(context.current())wallpaperOwner=if(wallpaperOwnerFactory!=null)wallpaperOwnerFactory.invoke()else uk.co.traynor.privategallery.core.home2.WallpaperOwner(access.owner,{context.current()},{access},false)},
   onOpen={},filesDir=context.filesDir,onNative={id->if(context.current()){if(HiddenFavouritePhotoAction.fromRoute(id)==null)value.data.shell.touchInternal(context.spaceId,id);onLaunch(id)}},onLock=onLock,onPanic=onPanic,externalRecentsRequest=externalRecentsRequest,onRecentsConsumed=onRecentsConsumed,workspaceProjection=sharedLayout,filesPicker=filesPicker,coreAppRequest=coreAppRequest,onCoreAppRequestConsumed=onCoreAppRequestConsumed,onImportPrimaryFile=onImportPrimaryFile,verifyNotebookPin=verifyNotebookPin,onCloseStandaloneCoreApp=onCloseStandaloneCoreApp,workspaceSpace=context,initialWorkspaceTab=initialWorkspaceTab,onWorkspaceChrome=onWorkspaceChrome,customiseHome=customiseHome,onCustomiseHomeConsumed=onCustomiseHomeConsumed,coreNavigation=coreNavigation,initialReminderDraft=initialReminderDraft)
  }
  if(access.owner==uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.PRIMARY){
   BoxWithConstraints(Modifier.fillMaxSize()) {
    val sharedLayout=primaryWorkspaceLayout(base,access,visible,value.data,value.widgets,
     maxWidth >= uk.co.traynor.privategallery.launcher.LauncherExpandedWidth.dp)
    renderHome(sharedLayout)
   }
  }else HiddenWorkspacePrivacy(context) { renderHome(null) }
  message?.let{PanicHomeAlertDialog(onDismissRequest={message=null},title={Text("NovaOS")},text={Text(it)},confirmButton={TextButton(onClick={message=null}){Text("OK")}})}
 }
}
private data class HomeModels(val data:PreviewData,val widgets:WidgetData,val mind:MindData,val history:NovaSearchHistory)
