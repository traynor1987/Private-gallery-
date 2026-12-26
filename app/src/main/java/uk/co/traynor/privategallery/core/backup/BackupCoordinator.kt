package uk.co.traynor.privategallery.core.backup

import android.content.Context
import java.io.*
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.hidden.HiddenRepository
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.guardianInboxClock
import uk.co.traynor.privategallery.launcher.NovaLauncherStore
import uk.co.traynor.privategallery.intelligence.LauncherConversationMemory
import uk.co.traynor.privategallery.intelligence.ConversationMemoryCodec
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.desktop.DesktopSettings
import uk.co.traynor.privategallery.core.vault.*

/** Reports actual phase entry only; never expresses a percentage or a successful outcome. */
internal enum class BackupExportStage {
 PREPARING, ENCRYPTING, HASHING, WRITING, VERIFYING, RECORDING
}

internal class BackupCoordinator(private val context:Context,val access:EvidenceAccess,private val ownsAccess:Boolean=true):AutoCloseable {
 private val closed=AtomicBoolean()
 val space=SpaceContext(context,access)
 private val stageRoot=newStage(context)
 private val secrets=java.util.concurrent.ConcurrentHashMap.newKeySet<CharArray>()
 val owner get()=space.spaceId
 fun current()= !closed.get()&&access.current()
 private fun checkCurrent(){check(current()){ "Backup interrupted; unlock this Space again" }}
 private fun <T> credential(secret:CharArray,action:(CharArray)->T):T {
  secrets.add(secret)
  try{checkCurrent();return action(secret)}finally{secrets.remove(secret);secret.fill('\u0000')}
 }
 private fun <T> primary(action:(AndroidVaultRepository)->T):T=access.leases.acquire().use {lease->
  checkCurrent();val repo=AndroidVaultRepository(context,lease.key(),{commit->lease.commit{checkCurrent();commit()}},{current()&&lease.current()})
  action(repo).also{checkCurrent()}
 }
 private fun hidden()=HiddenRepository(context,checkNotNull(access.hiddenSession),publishIfAllowed={commit->checkCurrent();commit();checkCurrent()})
 private fun snapshot()=if(access.owner==EvidenceCatalog.Owner.PRIMARY)primary{it.backupSnapshot()}else hidden().backupSnapshot()
 private fun media(item:VaultItem,out:OutputStream) {
  val consume:(VaultItem,InputStream)->Unit={actual,input->
   require(actual.id==item.id&&actual.mimeType==item.mimeType&&actual.vaultOnly==item.vaultOnly)
   BackupMedia.verify(item,actual.plaintextSize,actual.plaintextSha256);copy(input,out,PortableArchive.MAX_ITEM)
  }
  if(access.owner==EvidenceCatalog.Owner.PRIMARY)primary{repo->repo.withBackupSource(item.id,{!current()},consume)}
  else hidden().withBackupSource(item.id,{!current()},consume)
 }
 data class Receipt(val bytes:Long,val sha256:String,val items:Int)
 class RestorePlan internal constructor(internal val archive:File,internal val secret:CharArray,val media:Int,val bytes:Long,val settings:Int,val names:List<String>,val created:Long,val apps:Int,val collections:Int,val includesHealth:Boolean,val includesLauncher:Boolean = false,val launcherWidgets:List<PortableLauncherWorkspace.WidgetPlacement> = emptyList(),val includesDesktop:Boolean = false,val includesNovaMemory:Boolean = false,val novaMemoryReceipts:Int = 0,val novaMemoryAdvisories:Int = 0,val includesNovaConversation:Boolean = false,val novaConversationTurns:Int = 0):AutoCloseable {
  private val ended=AtomicBoolean()
  internal fun requireOpen(){check(!ended.get())}
  override fun close(){if(ended.compareAndSet(false,true)){secret.fill('\u0000');archive.delete()}}
 }
 private val plans=java.util.concurrent.ConcurrentHashMap.newKeySet<RestorePlan>()
 private val retirement=access.onRetire{close()}
 fun export(provider:BackupProvider,secret:CharArray,includeHealth:Boolean=false,onStage:(BackupExportStage)->Unit={}):Receipt=
  exportWithProgress(provider,secret,includeHealth,onProgress={},onStage=onStage)
 fun exportWithProgress(provider:BackupProvider,secret:CharArray,includeHealth:Boolean=false,onProgress:(BackupProgress)->Unit,onStage:(BackupExportStage)->Unit={}):Receipt=
  exportWithProgress(provider,secret,includeHealth,includeNovaMemory=false,onProgress=onProgress,onStage=onStage)
 fun exportWithProgress(provider:BackupProvider,secret:CharArray,includeHealth:Boolean=false,includeNovaMemory:Boolean,onProgress:(BackupProgress)->Unit,onStage:(BackupExportStage)->Unit={}):Receipt=
  exportWithProgress(provider,secret,includeHealth,includeNovaMemory,false,onProgress,onStage)
 fun exportWithProgress(provider:BackupProvider,secret:CharArray,includeHealth:Boolean=false,includeNovaMemory:Boolean,includeNovaConversation:Boolean,onProgress:(BackupProgress)->Unit,onStage:(BackupExportStage)->Unit={}):Receipt=credential(secret){key->
  require((!includeNovaMemory && !includeNovaConversation) || owner=="primary")
  fun publish(progress:BackupProgress){checkCurrent();onProgress(progress);checkCurrent()}
  fun stage(value:BackupExportStage){checkCurrent();onStage(value);publish(BackupProgress(BackupWorkStage.valueOf(value.name)));checkCurrent()}
  checkCurrent();record("Unverified","Backup started",0)
  val archive=File(stageRoot,"backup-${UUID.randomUUID()}.enc")
  var values:Map<String,ByteArray> = emptyMap()
  val metadata=mutableListOf<ByteArray>()
  try {
   stage(BackupExportStage.PREPARING)
   values=space.backupValues(includeHealth);space.validateBackupValues(values)
   val state=snapshot();require(state.items.all{it.state in setOf(VaultItemState.COMPLETE,VaultItemState.TRASHED)}){"Finish pending media operations before backup"};val items=state.items.filter{it.state in setOf(VaultItemState.COMPLETE,VaultItemState.TRASHED)};require(items.size<=10000)
   val launcher=if(owner=="primary")NovaLauncherStore(context).read().takeIf { it.configured }?.let(PortableLauncherWorkspace::encode) else null
   launcher?.let { metadata+=it }
   val desktop=if(owner=="primary")desktopStore().read()?.let { saved -> DesktopSettings.decode(saved).encode().encodeToByteArray() } else null
   desktop?.let { metadata+=it;require(it.size<=MAX_DESKTOP_LAYOUT_BYTES) }
   val novaMemory=if(includeNovaMemory) GuardianCaptureStore(context).backupNovaMessageMemory(GuardianCapture.retention(context),guardianInboxClock(context),::current) else null
   novaMemory?.let { metadata+=it }
   val novaConversation=if(includeNovaConversation) LauncherConversationMemory(context,::current).exportPortable() else null
   novaConversation?.let { metadata+=it }
   val sections=values.keys + listOfNotNull(
    BackupPolicy.LAUNCHER_LAYOUT_ENTRY.takeIf { launcher!=null }, BackupPolicy.DESKTOP_LAYOUT_ENTRY.takeIf { desktop!=null },
    BackupPolicy.NOVA_MEMORY_ENTRY.takeIf { novaMemory!=null },
    BackupPolicy.NOVA_CONVERSATION_ENTRY.takeIf { novaConversation!=null },
   )
   val expandedConversation=novaConversation?.let{ConversationMemoryCodec.decode(it,null).exchanges.size>ConversationMemoryCodec.LEGACY_LIMIT}==true
   val reader=BackupPolicy.readerFor(sections,owner,expandedConversation)
   val manifest=JSONObject().put("schema",BackupPolicy.manifestSchema(reader)).put("minReader",reader).put("maxReader",reader).put("owner",owner).put("minNovaVersion",BackupPolicy.minimumVersion(reader)).put("maxNovaVersion",BackupPolicy.maximumVersion(reader)).put("created",System.currentTimeMillis()).put("excluded",BackupPolicy.unsupported).toString().encodeToByteArray()
   val collections=BackupMedia.collections(state);metadata+=manifest;metadata+=collections;require(collections.size<=8*1024*1024){"Collection metadata exceeds portable archive limit"};BackupMedia.merge(VaultIndexSnapshot(emptyList()),emptyList(),items.associate{it.id to it.id},collections)
   fun entry(category:String,body:ByteArray,name:String?=null):PortableArchive.Entry {val json=JSONObject().put("category",category);if(name!=null)json.put("name",name);return PortableArchive.Entry(json.toString().encodeToByteArray().also{metadata+=it}){it.write(body)}}
   val entries=mutableListOf(entry("manifest",manifest))
   var mediaDone=0
   items.forEach{item->val descriptor=BackupMedia.metadata(item);BackupMedia.item(descriptor);entries+=PortableArchive.Entry(descriptor.toString().encodeToByteArray().also{metadata+=it}){out->media(item,out);publish(BackupProgress(BackupWorkStage.ENCRYPTING,filesDone=++mediaDone,totalFiles=items.size))}}
   entries+=entry("collections",collections)
   values.forEach{(name,bytes)->entries+=entry("settings",bytes,name)}
   launcher?.let{entries+=entry(BackupPolicy.LAUNCHER_LAYOUT_ENTRY,it)}
   desktop?.let{entries+=entry(BackupPolicy.DESKTOP_LAYOUT_ENTRY,it)}
   novaMemory?.let{entries+=entry(BackupPolicy.NOVA_MEMORY_ENTRY,it)}
   novaConversation?.let{entries+=entry(BackupPolicy.NOVA_CONVERSATION_ENTRY,it)}
   val catalogue=BackupApps(context,access).snapshot();metadata+=catalogue;entries+=entry("apps",catalogue)
   stage(BackupExportStage.ENCRYPTING)
   publish(BackupProgress(BackupWorkStage.ENCRYPTING,filesDone=0,totalFiles=items.size))
   FileOutputStream(archive).use{out->PortableArchive.write(out,key.copyOf(),entries,::current);out.fd.sync()}
   stage(BackupExportStage.HASHING)
   val archiveBytes=archive.length();require(archiveBytes>0)
   fun meter(stage:BackupWorkStage)=BackupByteMeter{done->publish(BackupProgress(stage,done,archiveBytes))}
   publish(BackupProgress(BackupWorkStage.HASHING,0,archiveBytes))
   val hashing=meter(BackupWorkStage.HASHING)
   checkCurrent();val expected=hash(archive,hashing);hashing.flush()
   stage(BackupExportStage.WRITING)
   publish(BackupProgress(BackupWorkStage.WRITING,0,archiveBytes))
   val writing=meter(BackupWorkStage.WRITING)
   provider.write().use{out->FileInputStream(archive).use{input->copy(input,out,PortableArchive.MAX_TOTAL+64L*1024*1024,writing)}};writing.flush()
   // The actual provider bytes must authenticate AND match the complete local artifact.
   stage(BackupExportStage.VERIFYING)
   val digest=MessageDigest.getInstance("SHA-256")
   publish(BackupProgress(BackupWorkStage.VERIFYING,0,archiveBytes))
   val verifying=meter(BackupWorkStage.VERIFYING)
   provider.read().use {raw->java.security.DigestInputStream(BackupMeteredInput(raw,verifying),digest).use{input->PortableArchive.read(input,key.copyOf(),::current){_,_->}}};verifying.flush()
   require(MessageDigest.isEqual(expected,digest.digest())){"Destination differs from verified archive"};checkCurrent()
   stage(BackupExportStage.RECORDING)
   val receipt=Receipt(archive.length(),expected.joinToString(""){"%02x".format(it)},items.size)
   record("Verified",provider.label,receipt.bytes);if(owner=="primary")BackupSchedule.completed(context);receipt
  }catch(failure:Throwable){if(current())runCatching{record("Failed","Destination not verified; keep your originals",0)};throw failure}
  finally{values.values.forEach{it.fill(0)};metadata.forEach{it.fill(0)};archive.delete()}
 }
 fun preview(provider:BackupProvider,secret:CharArray,onProgress:(BackupProgress)->Unit={}):RestorePlan=credential(secret){key->
  fun publish(progress:BackupProgress){checkCurrent();onProgress(progress);checkCurrent()}
  checkCurrent();val file=File(stageRoot,"restore-${UUID.randomUUID()}.enc")
  try {
   publish(BackupProgress(BackupWorkStage.READING_ARCHIVE,0))
   val reading=BackupByteMeter{done->publish(BackupProgress(BackupWorkStage.READING_ARCHIVE,done))}
   provider.read().use{input->FileOutputStream(file).use{out->copy(input,out,PortableArchive.MAX_TOTAL+64L*1024*1024,reading);out.fd.sync()}};reading.flush()
   var manifestSeen=false;var minimumReader=1;var collectionSeen=false;var count=0;var bytes=0L;var created=0L;var apps=0;var appsSeen=false;var collectionCount=0;var launcherSeen=false;var desktopSeen=false;var novaMemorySeen=false;var novaMemoryReceipts=0;var novaMemoryAdvisories=0;var novaConversationSeen=false;var novaConversationTurns=0;var launcherWidgets=emptyList<PortableLauncherWorkspace.WidgetPlacement>()
   val names=mutableListOf<String>();val ids=hashSetOf<String>();val values=linkedMapOf<String,ByteArray>()
   try {
    val bytesToAuthenticate=file.length();require(bytesToAuthenticate>0)
    publish(BackupProgress(BackupWorkStage.AUTHENTICATING_ARCHIVE,0,bytesToAuthenticate))
    val authenticating=BackupByteMeter{done->publish(BackupProgress(BackupWorkStage.AUTHENTICATING_ARCHIVE,done,bytesToAuthenticate))}
    FileInputStream(file).use{raw->PortableArchive.read(BackupMeteredInput(raw,authenticating),key.copyOf(),::current){meta,payload->
     val json=JSONObject(meta.decodeToString());val category=json.getString("category")
     if(!manifestSeen){require(category=="manifest");val manifest=JSONObject(readBounded(payload,65536).decodeToString());minimumReader=manifest.getInt("minReader");require(minimumReader in 1..BackupPolicy.MAX_CURRENT_READER&&manifest.getInt("schema")==BackupPolicy.manifestSchema(minimumReader)&&manifest.getInt("maxReader")>=minimumReader);BackupPolicy.requireOwner(manifest.getString("owner"),owner);require(manifest.getString("minNovaVersion")==BackupPolicy.minimumVersion(minimumReader)&&manifest.getString("maxNovaVersion")==BackupPolicy.maximumVersion(minimumReader));created=manifest.getLong("created");manifestSeen=true}
     else when(category){
      "media"->{val item=BackupMedia.item(json);require(ids.add(item.id)&&++count<=10000);bytes=Math.addExact(bytes,item.plaintextSize);if(names.size<12)names+=item.displayName;val digest=MessageDigest.getInstance("SHA-256");var length=0L;val buffer=ByteArray(65536);try{while(true){val read=payload.read(buffer);if(read<0)break;length+=read;digest.update(buffer,0,read)}}finally{buffer.fill(0)};BackupMedia.verify(item,length,digest.digest())}
      "collections"->{require(!collectionSeen);collectionSeen=true;val data=readBounded(payload,8*1024*1024);try{BackupMedia.requireOwnerCollections(data,owner);collectionCount=BackupMedia.merge(VaultIndexSnapshot(emptyList()),emptyList(),ids.associateWith{it},data).collections.size}finally{data.fill(0)}}
      "apps"->{require(!appsSeen);appsSeen=true;val data=readBounded(payload,384*1024);try{apps=BackupApps(context,access).validate(data).apps.size}finally{data.fill(0)}}
      "settings"->{val name=json.getString("name");require(!values.containsKey(name)&&values.size<16);values[name]=readBounded(payload,8*1024*1024)}
      BackupPolicy.LAUNCHER_LAYOUT_ENTRY->{
       require(owner=="primary"&&!launcherSeen)
       val bytes=readBounded(payload,PortableLauncherWorkspace.MAX_BYTES)
       try{PortableLauncherWorkspace.decode(bytes).use { launcherWidgets=it.widgets };launcherSeen=true}finally{bytes.fill(0)}
      }
      BackupPolicy.DESKTOP_LAYOUT_ENTRY->{
       require(owner=="primary"&&!desktopSeen)
       val data=readBounded(payload,MAX_DESKTOP_LAYOUT_BYTES)
       try{DesktopSettings.decode(data.decodeToString(throwOnInvalidSequence=true));desktopSeen=true}finally{data.fill(0)}
      }
      BackupPolicy.NOVA_MEMORY_ENTRY->{
       require(owner=="primary"&&!novaMemorySeen)
       val data=readBounded(payload,PortableNovaMessageMemory.MAX_BYTES)
       try{val memory=PortableNovaMessageMemory.decode(data);novaMemoryReceipts=memory.receipts.size;novaMemoryAdvisories=memory.advisories.size;novaMemorySeen=true}finally{data.fill(0)}
      }
      BackupPolicy.NOVA_CONVERSATION_ENTRY->{
       require(owner=="primary"&&!novaConversationSeen)
       val data=readBounded(payload,LauncherConversationMemory.PORTABLE_MAX_BYTES)
       try{novaConversationTurns=ConversationMemoryCodec.decode(data,null).exchanges.size;novaConversationSeen=true}finally{data.fill(0)}
      }
      else->error("Unsupported archive category")
     }
    }}
    authenticating.flush()
    val sections=values.keys+listOfNotNull(
     BackupPolicy.LAUNCHER_LAYOUT_ENTRY.takeIf{launcherSeen}, BackupPolicy.DESKTOP_LAYOUT_ENTRY.takeIf{desktopSeen},
     BackupPolicy.NOVA_MEMORY_ENTRY.takeIf{novaMemorySeen},
     BackupPolicy.NOVA_CONVERSATION_ENTRY.takeIf{novaConversationSeen},
    )
    require(manifestSeen&&collectionSeen&&minimumReader>=BackupPolicy.readerFor(sections,owner,novaConversationTurns>ConversationMemoryCodec.LEGACY_LIMIT));space.validateBackupValues(values);checkCurrent()
    RestorePlan(file,key.copyOf(),count,bytes,values.size,names,created,apps,collectionCount,BackupPolicy.HEALTH_ENTRY in values,launcherSeen,launcherWidgets,desktopSeen,novaMemorySeen,novaMemoryReceipts,novaMemoryAdvisories,novaConversationSeen,novaConversationTurns).also{plan->plans.add(plan);try{checkCurrent()}catch(failure:Throwable){plans.remove(plan);plan.close();throw failure}}
   }finally{values.values.forEach{it.fill(0)}}
  }catch(failure:Throwable){file.delete();throw failure}
 }
 data class FullRestoreResult(val mediaCopies:Int,val appDefinitions:Int,val settingsRestored:Boolean,val launcherRestored:Boolean,val novaMemory:NovaMemoryRestoreResult?=null,val novaConversationTurns:Int?=null)

 /** Each section retains its own verification, commit and history entry. Media is added last. */
 fun restoreAll(plan:RestorePlan,restoreFavourite:Boolean=false,onProgress:(BackupProgress)->Unit={}):FullRestoreResult {
  require(plans.contains(plan)){"Restore preview belongs to a different or retired operation"}
  plan.requireOpen();checkCurrent()
  fun stage(stage:BackupWorkStage){checkCurrent();onProgress(BackupProgress(stage));checkCurrent()}
  val apps=if(plan.apps>0){stage(BackupWorkStage.RESTORING_APPS);restoreApps(plan)}else 0
  if(plan.settings>0){stage(BackupWorkStage.RESTORING_SETTINGS);restoreSettings(plan)}
  if(plan.includesLauncher){stage(BackupWorkStage.RESTORING_LAUNCHER);restoreLauncher(plan)}
  if(plan.includesDesktop){stage(BackupWorkStage.RESTORING_DESKTOP);restoreDesktop(plan)}
  val novaMemory=if(plan.includesNovaMemory){stage(BackupWorkStage.RESTORING_NOVA_MEMORY);restoreNovaMemory(plan)}else null
  val novaConversation=if(plan.includesNovaConversation){stage(BackupWorkStage.RESTORING_NOVA_MEMORY);restoreNovaConversation(plan)}else null
  val media=if(plan.media>0||plan.collections>0){stage(BackupWorkStage.RESTORING_MEDIA);restoreMedia(plan,restoreFavourite)}else 0
  return FullRestoreResult(media,apps,plan.settings>0,plan.includesLauncher,novaMemory,novaConversation)
 }
 /** Media and settings are separate explicit restore actions, each with its own atomic commit. */
 fun restoreMedia(plan:RestorePlan,restoreFavourite:Boolean=false):Int {
  require(plans.contains(plan)){"Restore preview belongs to a different or retired operation"};plan.requireOpen();checkCurrent()
  record("Unverified","Restore in progress",plan.bytes,"Media restore")
  val producer=BackupMediaProducer {accept->
   var collections:ByteArray?=null
   try {FileInputStream(plan.archive).use{input->PortableArchive.read(input,plan.secret.copyOf(),::current){meta,payload->
    val json=JSONObject(meta.decodeToString());when(json.getString("category")){"media"->accept(BackupMedia.item(json),payload);"collections"->collections=readBounded(payload,8*1024*1024)}
   }};collections}catch(failure:Throwable){collections?.fill(0);throw failure}
  }
  try {
   val count=if(access.owner==EvidenceCatalog.Owner.PRIMARY)primary{it.restorePortable(producer,restoreFavourite)}else hidden().restorePortable(producer,restoreFavourite)
   checkCurrent();record("Verified","Restored $count media copies and collections",plan.bytes,"Media restore");return count
  }catch(failure:Throwable){if(current())runCatching{record("Failed","Existing media preserved; new copy publication may need review",0,"Media restore")};throw failure}
 }
 fun restoreSettings(plan:RestorePlan){
  require(plans.contains(plan)){"Restore preview belongs to a different or retired operation"};plan.requireOpen();checkCurrent();val values=linkedMapOf<String,ByteArray>()
  record("Unverified","Settings restore in progress",0,"Settings restore")
  var apps:ByteArray?=null
  try {
   FileInputStream(plan.archive).use{input->PortableArchive.read(input,plan.secret.copyOf(),::current){meta,payload->val json=JSONObject(meta.decodeToString());when(json.getString("category")){"settings"->values[json.getString("name")]=readBounded(payload,8*1024*1024);"apps"->apps=readBounded(payload,384*1024)}}}
   val binding=apps?.let{BackupApps(context,access).homeBinding(it)}
   space.restoreBackupValues(values,binding?.first?:emptyMap(),binding?.second?:org.json.JSONArray());checkCurrent();record("Verified","Restored supported settings; unlock to reload",0,"Settings restore")
  }catch(failure:Throwable){if(current())runCatching{record("Failed","Settings restore did not verify; reopen to inspect",0,"Settings restore")};throw failure}
  finally{apps?.fill(0);values.values.forEach{it.fill(0)}}
 }
 fun restoreLauncher(plan:RestorePlan) {
  require(owner=="primary"&&plan.includesLauncher&&plans.contains(plan))
  plan.requireOpen();checkCurrent()
  record("Unverified","Launcher layout restore in progress",0,"Launcher restore")
  var layout:ByteArray?=null
  try {
   FileInputStream(plan.archive).use{input->PortableArchive.read(input,plan.secret.copyOf(),::current){meta,payload->
    if(JSONObject(meta.decodeToString()).getString("category")==BackupPolicy.LAUNCHER_LAYOUT_ENTRY) {
     check(layout==null)
     layout=readBounded(payload,PortableLauncherWorkspace.MAX_BYTES)
    }
   }}
   val bytes=checkNotNull(layout)
   PortableLauncherWorkspace.decode(bytes).use { workspace ->
    space.commitAuthorizedWrite {
     checkCurrent()
     check(NovaLauncherStore(context).restoreLayout(workspace.layout,useRestoredWorkspace=true))
    }
   }
   record("Verified","Restored cover and inner launcher layouts",0,"Launcher restore")
  }catch(failure:Throwable){
   if(current())runCatching{record("Failed","Launcher restore did not verify; reopen Home to inspect the current layout",0,"Launcher restore")}
   throw failure
  }finally{layout?.fill(0)}
 }
 fun restoreDesktop(plan: RestorePlan) {
  require(owner == "primary" && plan.includesDesktop && plans.contains(plan))
  plan.requireOpen()
  checkCurrent()
  record("Unverified", "Desktop layout restore in progress", 0, "Desktop restore")
  var data: ByteArray? = null
  try {
   FileInputStream(plan.archive).use { input ->
    PortableArchive.read(input, plan.secret.copyOf(), ::current) { meta, payload ->
     if (JSONObject(meta.decodeToString()).getString("category") == BackupPolicy.DESKTOP_LAYOUT_ENTRY) {
      check(data == null)
      data = readBounded(payload, MAX_DESKTOP_LAYOUT_BYTES)
     }
    }
   }
   val desktop = DesktopSettings.decode(checkNotNull(data).decodeToString(throwOnInvalidSequence = true))
   val store = desktopStore()
   space.commitAuthorizedWrite {
    checkCurrent()
    store.write(desktop.encode())
    check(DesktopSettings.decode(store.read()) == desktop) { "Desktop layout verification failed" }
   }
   record("Verified", "Restored Desktop layouts and pinned apps", 0, "Desktop restore")
  } catch (failure: Throwable) {
   if (current()) runCatching { record("Failed", "Desktop layout restore did not verify", 0, "Desktop restore") }
   throw failure
  } finally {
   data?.fill(0)
  }
 }

 /** Explicit authenticated restore. Portable memory contains no live cloud authority. */
 fun restoreNovaMemory(plan:RestorePlan):NovaMemoryRestoreResult {
  require(owner=="primary"&&plan.includesNovaMemory&&plans.contains(plan))
  plan.requireOpen();checkCurrent()
  record("Unverified","Nova memory restore in progress",0,"Nova memory restore")
  var bytes:ByteArray?=null
  try {
   FileInputStream(plan.archive).use{input->PortableArchive.read(input,plan.secret.copyOf(),::current){meta,payload->
    if(JSONObject(meta.decodeToString()).getString("category")==BackupPolicy.NOVA_MEMORY_ENTRY){
     check(bytes==null);bytes=readBounded(payload,PortableNovaMessageMemory.MAX_BYTES)
    }
   }}
   val memory=PortableNovaMessageMemory.decode(checkNotNull(bytes))
   var result:NovaMemoryRestoreResult?=null
   space.commitAuthorizedWrite {
    checkCurrent()
    result=GuardianCaptureStore(context).restoreNovaMessageMemory(memory,GuardianCapture.retention(context),guardianInboxClock(context),::current)
   }
   checkCurrent()
   val restored=checkNotNull(result)
   record("Verified","Merged ${restored.addedReceipts} dedup receipts; attached ${restored.attachedAdvisories} matching advisories; skipped ${restored.skippedAdvisories}; cloud consent off",0,"Nova memory restore")
   return restored
  }catch(failure:Throwable){
   if(current())runCatching{record("Failed","Nova memory restore interrupted; imported dedup history may remain; check before retry",0,"Nova memory restore")}
   throw failure
  }finally{bytes?.fill(0)}
 }

 /** Owner-reviewed launcher dialogue only; fresh local context and no provider binding.
  * Reject a nonempty destination rather than overwriting its existing conversation. */
 fun restoreNovaConversation(plan:RestorePlan):Int {
  require(owner=="primary"&&plan.includesNovaConversation&&plans.contains(plan))
  plan.requireOpen();checkCurrent()
  record("Unverified","Nova conversation restore in progress",0,"Nova conversation restore")
  var bytes:ByteArray?=null
  try {
   FileInputStream(plan.archive).use{input->PortableArchive.read(input,plan.secret.copyOf(),::current){meta,payload->
    if(JSONObject(meta.decodeToString()).getString("category")==BackupPolicy.NOVA_CONVERSATION_ENTRY){
     check(bytes==null);bytes=readBounded(payload,LauncherConversationMemory.PORTABLE_MAX_BYTES)
    }
   }}
   val archive=checkNotNull(bytes)
   ConversationMemoryCodec.decode(archive,null)
   var result:Int?=null
   space.commitAuthorizedWrite {
    checkCurrent()
    result=LauncherConversationMemory(context,::current).restorePortable(archive)
   }
   checkCurrent()
   val restored=checkNotNull(result)
   record("Verified","Restored $restored launcher chat turns; no provider bindings restored",0,"Nova conversation restore")
   return restored
  }catch(failure:Throwable){
   if(current())runCatching{record("Failed","Conversation restore did not verify; existing nonempty chat is not overwritten",0,"Nova conversation restore")}
   throw failure
  }finally{bytes?.fill(0)}
 }

 private fun desktopStore() = NovaSystemConfig(context, "desktop-mode")

 fun restoreApps(plan:RestorePlan):Int {
  require(plans.contains(plan)){"Restore preview belongs to a different or retired operation"};plan.requireOpen();checkCurrent()
  record("Unverified","Saved apps restore in progress",0,"App definitions restore")
  var bytes:ByteArray?=null
  try {
   FileInputStream(plan.archive).use{input->PortableArchive.read(input,plan.secret.copyOf(),::current){meta,payload->if(JSONObject(meta.decodeToString()).getString("category")=="apps")bytes=readBounded(payload,384*1024)}}
   val count=BackupApps(context,access).restore(checkNotNull(bytes));checkCurrent();record("Verified","Added $count saved app definitions",0,"App definitions restore");return count
  }catch(failure:Throwable){if(current())runCatching{record("Failed","Saved apps restore did not verify",0,"App definitions restore")};throw failure}
  finally{bytes?.fill(0)}
 }
 data class HistoryEntry(val status:String,val operation:String,val destination:String,val bytes:Long,val date:Long)
 data class HistorySnapshot(val lastBackup:HistoryEntry?,val events:List<HistoryEntry>)
 fun historySnapshot():HistorySnapshot {
  checkCurrent();val preferences=space.getSharedPreferences("nova_backup_history_v1",0)
  fun entry(event:JSONObject):HistoryEntry {
   val status=event.getString("status").let{if(it=="Unverified")"Interrupted / unverified"else it}
   return HistoryEntry(status,event.getString("operation"),event.getString("destination"),event.getLong("bytes"),event.getLong("date"))
  }
  val last=preferences.getString("lastBackup",null)?.let(::JSONObject)?.let(::entry)
  val events=org.json.JSONArray(preferences.getString("events","[]"))
  return HistorySnapshot(last,List(events.length()){entry(events.getJSONObject(it))})
 }
 fun history():String {
  val snapshot=historySnapshot()
  fun line(event:HistoryEntry):String {
   return "${event.status} · ${event.operation} · ${event.destination} · ${event.bytes} bytes · ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(event.date))}"
  }
  return (snapshot.lastBackup?.let{"Last successful backup: ${line(it)}"}?:"No verified backup yet")+"\n"+snapshot.events.joinToString("\n",transform=::line)
 }
 private fun record(status:String,destination:String,bytes:Long,operation:String="Backup"){
  checkCurrent();val preferences=space.getSharedPreferences("nova_backup_history_v1",0)
  val event=JSONObject().put("status",status).put("operation",operation).put("destination",destination.take(160)).put("bytes",bytes).put("date",System.currentTimeMillis())
  val old=org.json.JSONArray(preferences.getString("events","[]"));val next=org.json.JSONArray().put(event)
  val start=if(status!="Unverified"&&old.length()>0&&old.getJSONObject(0).getString("status")=="Unverified"&&old.getJSONObject(0).getString("operation")==operation)1 else 0
  for(index in start until minOf(old.length(),start+19))next.put(old.getJSONObject(index))
  val editor=preferences.edit().putString("events",next.toString())
  if(operation=="Backup"&&status=="Verified")editor.putString("lastBackup",event.toString())
  check(editor.commit())
 }
 fun storageBytes():Long {checkCurrent();return snapshot().items.sumOf{it.plaintextSize}}
 private fun hash(file:File,meter:BackupByteMeter?=null):ByteArray {val digest=MessageDigest.getInstance("SHA-256");FileInputStream(file).use{input->java.security.DigestInputStream(input,digest).use{copy(it,OutputStream.nullOutputStream(),PortableArchive.MAX_TOTAL+64L*1024*1024,meter)}};return digest.digest()}
 private fun copy(input:InputStream,out:OutputStream,limit:Long,meter:BackupByteMeter?=null):Long {val buffer=ByteArray(65536);var count=0L;try{while(true){checkCurrent();val read=input.read(buffer);if(read<0)break;require(read>0);count=Math.addExact(count,read.toLong());require(count<=limit);out.write(buffer,0,read);meter?.add(read)};checkCurrent();return count}finally{buffer.fill(0)}}
 private fun readBounded(input:InputStream,limit:Int):ByteArray {val out=object:ByteArrayOutputStream(){fun wipe(){buf.fill(0)}};return try{copy(input,out,limit.toLong());out.toByteArray()}finally{out.wipe()}}
 override fun close(){if(closed.compareAndSet(false,true)){secrets.toTypedArray().forEach{it.fill('\u0000')};secrets.clear();plans.toTypedArray().forEach{it.close()};plans.clear();space.close();if(ownsAccess)access.close();stageRoot.deleteRecursively()}}
 companion object {
  private val cleaned=hashSetOf<String>()
  private fun newStage(context:Context):File=synchronized(cleaned){
   val root=File(context.noBackupFilesDir,"nova-backup-ciphertext")
   if(cleaned.add(root.absolutePath))root.listFiles().orEmpty().forEach{it.deleteRecursively()}
   File(root,UUID.randomUUID().toString()).apply{check(mkdirs())}
  }
 }
}

private const val MAX_DESKTOP_LAYOUT_BYTES = 8_192
