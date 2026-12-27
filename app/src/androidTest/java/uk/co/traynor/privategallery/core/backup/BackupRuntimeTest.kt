package uk.co.traynor.privategallery.core.backup

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import java.io.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenRepository
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.vault.*
import uk.co.traynor.privategallery.launcher.*
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.desktop.DesktopSettings
import uk.co.traynor.privategallery.home2.PrivateWorkspaceAppearance
import uk.co.traynor.privategallery.home2.PrivateWorkspacePreference
import uk.co.traynor.privategallery.home2.PrivateWorkspaceLayout
import uk.co.traynor.privategallery.home2.PrivateWorkspaceTone
import uk.co.traynor.privategallery.home2.NovaClipboardLibrary
import uk.co.traynor.privategallery.home2.NovaSnippet
import uk.co.traynor.privategallery.home2.SnippetRetention

/** API37 synthetic fixtures only; never touches the owner's vault or credentials. */
class BackupRuntimeTest {
 private val base=ApplicationProvider.getApplicationContext<Context>()
 private fun scoped(root:File)=object:ContextWrapper(base){
  override fun getApplicationContext():Context=this
  override fun getFilesDir()=File(root,"files").apply{mkdirs()}
  override fun getNoBackupFilesDir()=File(root,"no-backup").apply{mkdirs()}
 }
 private class LocalFile(private val file:File):BackupProvider {
  override val label="Test destination"
  override fun read()=FileInputStream(file)
  override fun write()=FileOutputStream(file)
 }
 /** A deterministic, genuinely valid and poorly compressible PNG, not arbitrary bytes masquerading as text. */
 private fun measuredBinaryOriginal(minimumBytes:Int):ByteArray {
  val side=512
  val random=kotlin.random.Random(107)
  val pixels=IntArray(side*side){0xff000000.toInt() or random.nextInt(1 shl 24)}
  val bitmap=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
  return try{
   bitmap.setPixels(pixels,0,side,0,0,side,side)
   ByteArrayOutputStream().use{out->
    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out))
    out.toByteArray().also{assertTrue("Fixture must cover measured multi-chunk IO",it.size>=minimumBytes)}
   }
  }finally{pixels.fill(0);bitmap.recycle()}
 }
 private class Fixture(val context:Context,val isHidden:Boolean,val key:ByteArray):AutoCloseable {
  val live=AtomicBoolean(true)
  val session=HiddenSession{100L}.also{check(it.complete(it.beginAuthentication(),key.copyOf()))}
  val access=if(isHidden)EvidenceAccess.hidden(context,session){live.get()}else EvidenceAccess.primary(context,key,{key},{live.get()},{key.copyOf()},Any())
  val backup=BackupCoordinator(context,access)
  val primary=AndroidVaultRepository(context,key)
  val hidden=HiddenRepository(context,session)
  fun insert(bytes:ByteArray,name:String="same-name.txt",mime:String="text/plain"):VaultItem=if(isHidden)hidden.importMedia(name,mime,ByteArrayInputStream(bytes),true)else (primary.importVerified(VaultImportSource(name,mime,{ByteArrayInputStream(bytes)},createDistinctCopy=true))as ImportResult.Imported).item
  fun items()=if(isHidden)hidden.items()else primary.items()
  fun read(id:String)=if(isHidden)hidden.withTransferSource(id,{false}){_,stream->stream.readBytes()}else primary.withHiddenCopySource(id,{false}){_,stream->stream.readBytes()}
  fun addCollection(id:String){if(isHidden){val c=hidden.createCollection("Backed up collection");hidden.addItemsToCollection(c.id,listOf(id))}else{val c=primary.createCollection("Backed up collection");primary.addItemsToCollection(c.id,listOf(id))}}
  fun metadataFile()=if(isHidden)File(context.noBackupFilesDir,"hidden-media-v1/metadata-00000000-0000-0000-0000-000000000000.enc")else File(context.filesDir,"vault/vault-index.enc")
  override fun close(){backup.close();session.lock();key.fill(0)}
 }
 /** Synthetic, disconnected memory only. No real message, credential, provider or live consent. */
 @Test fun readerSixMergesNovaDedupHistoryThroughAuthenticatedPortableBackupWithoutCreatingMessages() {
  val root=File(base.cacheDir,"backup-nova-memory-${UUID.randomUUID()}").apply{mkdirs()}
  val key="synthetic Build 108 memory recovery phrase".toCharArray()
  val completed=uk.co.traynor.privategallery.core.brain.AutomaticMessageReceipt(
   UUID.randomUUID().toString(),setOf("a".repeat(64)),UUID.randomUUID().toString(),12L,true)
  val unknown=uk.co.traynor.privategallery.core.brain.AutomaticMessageReceipt(
   UUID.randomUUID().toString(),setOf("b".repeat(64)),UUID.randomUUID().toString(),13L,false)
  val memory=PortableNovaMessageMemory(listOf(completed,unknown),listOf(PortableNovaAdvisory(
   completed.sourceKeys.single(),completed,uk.co.traynor.privategallery.core.brain.AssistantProvider.OPENAI_GATEWAY,
   uk.co.traynor.privategallery.core.brain.CloudLesson("LOW_RISK",emptyList(),"LOW","Fictional bread request",null),
   setOf("SHOPPING"))))
  val memoryBytes=memory.encode()
  val manifest=org.json.JSONObject().put("schema",BackupPolicy.manifestSchema(6)).put("minReader",6)
   .put("maxReader",6).put("owner","primary").put("minNovaVersion",BackupPolicy.minimumVersion(6))
   .put("maxNovaVersion",BackupPolicy.maximumVersion(6)).put("created",System.currentTimeMillis())
   .toString().encodeToByteArray()
  val collections=BackupMedia.collections(VaultIndexSnapshot(emptyList()))
  fun entry(name:String, bytes:ByteArray)=PortableArchive.Entry(org.json.JSONObject().put("category",name).toString().encodeToByteArray()){it.write(bytes)}
  try {
   val file=File(root,"nova-memory.enc")
   FileOutputStream(file).use{out->PortableArchive.write(out,key.copyOf(),listOf(entry("manifest",manifest),
    entry("collections",collections),entry(BackupPolicy.NOVA_MEMORY_ENTRY,memoryBytes)),{true})}
   val provider=LocalFile(file)
   assertFalse(file.readBytes().decodeToString().contains("Fictional bread request"))
   Fixture(scoped(File(root,"hidden")),true,ByteArray(32){35}).use{hidden->
    assertThrows(Exception::class.java){hidden.backup.preview(provider,key.copyOf())}
    assertThrows(Exception::class.java){hidden.backup.exportWithProgress(LocalFile(File(root,"forbidden.enc")),key.copyOf(),
     includeNovaMemory=true,onProgress={})}
   }
   Fixture(scoped(File(root,"target")),false,ByteArray(32){36}).use{target->
    target.backup.preview(provider,key.copyOf()).use{plan->
     assertTrue(plan.includesNovaMemory);assertEquals(2,plan.novaMemoryReceipts);assertEquals(1,plan.novaMemoryAdvisories)
     val result=target.backup.restoreNovaMemory(plan)
     assertEquals(NovaMemoryRestoreResult(2,0,1),result)
     assertEquals(NovaMemoryRestoreResult(0,0,1),target.backup.restoreNovaMemory(plan))
    }
    val store=uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore(target.context)
    assertNull(store.readMessageAnalysisScope())
    val exported=LocalFile(File(root,"roundtrip.enc"))
    target.backup.exportWithProgress(exported,key.copyOf(),includeNovaMemory=true,onProgress={})
    target.backup.preview(exported,key.copyOf()).use{plan->
     assertTrue(plan.includesNovaMemory);assertEquals(2,plan.novaMemoryReceipts);assertEquals(0,plan.novaMemoryAdvisories)
    }
    val default=LocalFile(File(root,"default.enc"))
    target.backup.export(default,key.copyOf())
    target.backup.preview(default,key.copyOf()).use{assertFalse(it.includesNovaMemory)}
   }
  }finally {
   key.fill('\u0000');memoryBytes.fill(0);manifest.fill(0);collections.fill(0);root.deleteRecursively()
  }
 }
 /** Synthetic owner-entered dialogue only; default backups exclude it and no live
  * provider grant is restored. A second restore cannot replace the existing chat. */
 @Test fun readerSevenRestoresOptInNovaConversationWithoutReplacingOrCrossingSpaces() = verifyNovaConversation(7,1)
 @Test fun readerEightRestoresAllExpandedTurnsWithoutReplacingOrCrossingSpaces() = verifyNovaConversation(8,32)
 private fun verifyNovaConversation(reader:Int,turns:Int) {
  val root=File(base.cacheDir,"backup-nova-conversation-${UUID.randomUUID()}").apply{mkdirs()}
  val key="synthetic Build 109 conversation recovery phrase".toCharArray()
  val transcript=uk.co.traynor.privategallery.intelligence.ConversationMemoryCodec.fresh(List(turns){index->
   uk.co.traynor.privategallery.intelligence.IntelligenceExchange("Fictional greeting $index","Fictional Nova reply $index")})
  val data=uk.co.traynor.privategallery.intelligence.ConversationMemoryCodec.encode(transcript)
  fun manifestFor(version:Int)=org.json.JSONObject().put("schema",BackupPolicy.manifestSchema(version)).put("minReader",version)
   .put("maxReader",version).put("owner","primary").put("minNovaVersion",BackupPolicy.minimumVersion(version))
   .put("maxNovaVersion",BackupPolicy.maximumVersion(version)).put("created",System.currentTimeMillis())
   .toString().encodeToByteArray()
  val manifest=manifestFor(reader)
  val collections=BackupMedia.collections(VaultIndexSnapshot(emptyList()))
  fun entry(name:String, bytes:ByteArray)=PortableArchive.Entry(org.json.JSONObject().put("category",name).toString().encodeToByteArray()){it.write(bytes)}
  try {
   val file=File(root,"conversation.enc")
   FileOutputStream(file).use{out->PortableArchive.write(out,key.copyOf(),listOf(entry("manifest",manifest),
    entry("collections",collections),entry(BackupPolicy.NOVA_CONVERSATION_ENTRY,data)),{true})}
   val provider=LocalFile(file)
   assertFalse(file.readBytes().decodeToString().contains("Fictional Nova reply"))
   Fixture(scoped(File(root,"hidden")),true,ByteArray(32){37}).use{hidden->
    assertThrows(Exception::class.java){hidden.backup.preview(provider,key.copyOf())}
    assertThrows(Exception::class.java){hidden.backup.exportWithProgress(LocalFile(File(root,"forbidden.enc")),key.copyOf(),
     includeNovaMemory=false,includeNovaConversation=true,onProgress={})}
   }
   Fixture(scoped(File(root,"primary")),false,ByteArray(32){38}).use{target->
    if(reader==8){
     val legacy=manifestFor(7)
     val mislabeled=File(root,"mislabeled.enc")
     try{
      FileOutputStream(mislabeled).use{out->PortableArchive.write(out,key.copyOf(),listOf(entry("manifest",legacy),
       entry("collections",collections),entry(BackupPolicy.NOVA_CONVERSATION_ENTRY,data)),{true})}
      assertThrows(Exception::class.java){target.backup.preview(LocalFile(mislabeled),key.copyOf())}
     }finally{legacy.fill(0)}
    }
    target.backup.preview(provider,key.copyOf()).use{plan->
     assertTrue(plan.includesNovaConversation);assertEquals(turns,plan.novaConversationTurns)
     assertEquals(turns,target.backup.restoreNovaConversation(plan))
     assertThrows(Exception::class.java){target.backup.restoreNovaConversation(plan)}
    }
    val memory=uk.co.traynor.privategallery.intelligence.LauncherConversationMemory(target.context,target.backup::current)
    val restored=checkNotNull(memory.load())
    assertNotEquals(transcript.id,restored.id)
    assertEquals(transcript.exchanges,restored.exchanges)
    assertTrue(restored.exchanges.all{it.providerChoice==null})
    val exported=LocalFile(File(root,"roundtrip.enc"))
    target.backup.exportWithProgress(exported,key.copyOf(),includeNovaMemory=false,includeNovaConversation=true,onProgress={})
    target.backup.preview(exported,key.copyOf()).use{plan->assertTrue(plan.includesNovaConversation);assertEquals(turns,plan.novaConversationTurns)}
    val default=LocalFile(File(root,"default.enc"))
    target.backup.export(default,key.copyOf())
    target.backup.preview(default,key.copyOf()).use{assertFalse(it.includesNovaConversation)}
   }
  }finally{
   key.fill('\u0000');data.fill(0);manifest.fill(0);collections.fill(0);root.deleteRecursively()
  }
 }
 @Test fun readerFiveRestoresDesktopOnlyToAuthenticatedPrimary() {
  val root=File(base.cacheDir,"backup-desktop-${UUID.randomUUID()}").apply{mkdirs()}
  val before=DesktopSettings()
  val after=before.update(before.current.copy(splitPercent=64,pins=listOf("example.tools/.Main"),
   coverCells=mapOf("example.tools/.Main" to 9),expandedCells=mapOf("example.tools/.Main" to 32)))
  val key="synthetic desktop backup test phrase".toCharArray()
  try {
   Fixture(scoped(File(root,"source")),false,ByteArray(32){31}).use{source->
    Fixture(scoped(File(root,"target")),false,ByteArray(32){32}).use{target->
     val provider=LocalFile(File(root,"desktop.enc"))
     val destination=NovaSystemConfig(target.context,"desktop-mode")
     NovaSystemConfig(source.context,"desktop-mode").write(after.encode())
     destination.write(before.encode())
     source.backup.export(provider,key.copyOf())
     Fixture(scoped(File(root,"hidden")),true,ByteArray(32){33}).use{hidden->
      assertThrows(Exception::class.java){hidden.backup.preview(provider,key.copyOf())}
     }
     target.backup.preview(provider,key.copyOf()).use{plan->
      assertTrue(plan.includesDesktop)
      assertEquals(before,DesktopSettings.decode(destination.read()))
      target.backup.restoreDesktop(plan)
      assertEquals(after,DesktopSettings.decode(destination.read()))
     }
     assertTrue(target.backup.historySnapshot().events.any{it.operation=="Desktop restore"&&it.status=="Verified"})
    }
   }
  }finally{
   key.fill('\u0000')
   root.deleteRecursively()
  }
 }
 @Test fun readerFourRestoresFoldLayoutsAndWorkspaceModeWithoutTransferringWidgetBindings(){
  val root=File(base.cacheDir,"backup-fold-${UUID.randomUUID()}").apply{mkdirs()}
  val sourcePrefs="test-source-${UUID.randomUUID()}"
  val targetPrefs="test-target-${UUID.randomUUID()}"
  fun isolated(location:String, name:String):Context=object:ContextWrapper(scoped(File(root,location))){
   override fun getApplicationContext():Context=this
   override fun getSharedPreferences(key:String,mode:Int)=base.getSharedPreferences(if(key==LAUNCHER_LAYOUT_PREFS)name else key,mode)
  }
  val key="synthetic Build 106 recovery phrase".toCharArray()
  try {
   Fixture(isolated("source",sourcePrefs),false,ByteArray(32){65}).use{source->
    Fixture(isolated("target",targetPrefs),false,ByteArray(32){19}).use{destination->
     val cover=LauncherLayout(pages=listOf(listOf(LauncherItem.App("example.cover/.Main"))))
     val inner=LauncherLayout(pages=listOf(listOf(LauncherItem.Folder("Work",listOf("example.inner/.Main","example.notes/.Main")))))
     val widget=LauncherWidget(999,"example.widget/.Provider",true,0,LauncherCellRect(1,0,LauncherCellSpan(2,1)))
     val appearance=LauncherAppearance(christmasPalette=LauncherChristmasPalette.GOLD)
     assertTrue(NovaLauncherStore(source.context).save(NovaLauncherState(configured=true,separateDisplays=true,
      cover=cover,inner=inner,appearance=appearance,widgets=listOf(widget))))
     assertEquals(inner.pages,NovaLauncherStore(source.context).read().inner.pages)
     val legacy=PrivateWorkspaceAppearance(PrivateWorkspaceLayout.LEGACY,PrivateWorkspaceTone.DARK)
     assertTrue(PrivateWorkspacePreference(source.backup.space).save(legacy))
     source.insert("synthetic replacement media".encodeToByteArray())
     val file=File(root,"build106.enc")
     val provider=LocalFile(file)
     source.backup.export(provider,key.copyOf())
     assertFalse(file.readBytes().decodeToString().contains("example.cover"))
     assertThrows(Exception::class.java){destination.backup.preview(provider,"incorrect synthetic passphrase".toCharArray())}
     val corrupt=File(root,"corrupt.enc").apply{
      writeBytes(file.readBytes().also { bytes -> bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte() })
     }
     assertThrows(Exception::class.java){destination.backup.preview(LocalFile(corrupt),key.copyOf())}
     Fixture(scoped(File(root,"other-scope")),true,ByteArray(32){27}).use{other->
      assertThrows(Exception::class.java){other.backup.preview(provider,key.copyOf())}
     }
     val before=NovaLauncherStore(destination.context).read()
     destination.backup.preview(provider,key.copyOf()).use{damaged->
      java.io.RandomAccessFile(damaged.archive,"rw").use{copy->
       val last=copy.length()-1
       copy.seek(last)
       val original=copy.readUnsignedByte()
       copy.seek(last)
       copy.writeByte(original xor 1)
      }
      assertThrows(Exception::class.java){destination.backup.restoreLauncher(damaged)}
      assertEquals(before,NovaLauncherStore(destination.context).read())
      assertEquals("Failed",destination.backup.historySnapshot().events.first{it.operation=="Launcher restore"}.status)
     }
     destination.backup.preview(provider,key.copyOf()).use{plan->
      assertTrue(plan.includesLauncher)
      assertEquals(1,plan.launcherWidgets.size)
      assertTrue(plan.launcherWidgets.single().inner)
      assertEquals("example.widget/.Provider",plan.launcherWidgets.single().provider)
      val restored=destination.backup.restoreAll(plan)
      assertEquals(1,restored.mediaCopies)
      assertTrue(restored.settingsRestored)
      assertTrue(restored.launcherRestored)
     }
     val launcherReceipts=destination.backup.historySnapshot().events.filter{it.operation=="Launcher restore"}
     assertEquals(listOf("Verified","Failed"),launcherReceipts.map{it.status})
     val restored=NovaLauncherStore(destination.context).read()
     assertTrue(restored.configured)
     assertTrue(restored.separateDisplays)
     assertEquals(cover.pages,restored.cover.pages)
     assertEquals(inner.pages,restored.inner.pages)
     assertEquals(appearance.christmasPalette,restored.appearance.christmasPalette)
     assertTrue(restored.widgets.isEmpty())
     assertEquals(legacy,PrivateWorkspacePreference(destination.backup.space).read())
     assertEquals("synthetic replacement media",destination.read(destination.items().single().id).decodeToString())
    }
   }
  }finally{
   key.fill('\u0000')
   base.deleteSharedPreferences(sourcePrefs);base.deleteSharedPreferences(targetPrefs)
   root.deleteRecursively()
  }
 }
 @Test fun scopedRestoreRetainsEligibleClipboardAndExcludesSensitiveSnippets(){
  val root=File(base.cacheDir,"backup-clipboard-${UUID.randomUUID()}").apply{mkdirs()}
  val secret="synthetic clipboard recovery phrase".toCharArray()
  try {
   Fixture(scoped(File(root,"source")),true,ByteArray(32){51}).use{source->
    Fixture(scoped(File(root,"target")),true,ByteArray(32){69}).use{destination->
     val at=java.time.Instant.now()
     val original=NovaClipboardLibrary(source.backup.space)
     val ordinary=NovaSnippet(UUID.randomUUID().toString(),"Normal","Fictional delivery address","Work",false,false,at)
     val sensitive=NovaSnippet(UUID.randomUUID().toString(),"Sensitive","Fixture secret marker","",true,true,at)
     assertNotNull(original.save(original.read(at),SnippetRetention.MANUAL,listOf(ordinary,sensitive),at))
     val provider=LocalFile(File(root,"clipboard.enc"))
     source.backup.export(provider,secret.copyOf())
     Fixture(scoped(File(root,"different-space")),false,ByteArray(32){72}).use{primary->
      assertThrows(Exception::class.java){primary.backup.preview(provider,secret.copyOf())}
     }
     destination.backup.preview(provider,secret.copyOf()).use{plan->
      assertFalse(plan.includesLauncher)
      destination.backup.restoreSettings(plan)
     }
     assertEquals(listOf(ordinary.id),NovaClipboardLibrary(destination.backup.space).read(at).snippets.map{it.id})
     assertEquals(2,original.read(at).snippets.size)
    }
   }
  }finally{secret.fill('\u0000');root.deleteRecursively()}
 }
 @Test fun bothSpacesReencryptMediaCollectionsNotesAndPreferencesOnReplacementDevice(){
  for(hidden in listOf(false,true)){
   val root=File(base.cacheDir,"backup-roundtrip-${UUID.randomUUID()}").apply{mkdirs()}
   Fixture(scoped(File(root,"source")),hidden,ByteArray(32){11}).use{source->Fixture(scoped(File(root,"replacement")),hidden,ByteArray(32){83}).use{destination->
    try{
     val first="portable first original".encodeToByteArray();val second="portable second original".encodeToByteArray()
     val a=source.insert(first);val b=source.insert(second);source.addCollection(a.id);if(hidden)source.hidden.trash(listOf(b.id))else source.primary.moveToRecentlyDeleted(b.id)
     val owner=source.backup.owner
     val journal=org.json.JSONArray().put(org.json.JSONObject().put("id",UUID.randomUUID().toString()).put("time",1000).put("text","portable journal").put("mood","").put("journal",true)).toString()
     source.backup.space.getSharedPreferences("nova_mind_v1",0).edit().putString(owner,journal).commit()
     source.backup.space.getSharedPreferences("nova_widgets_v1",0).edit().putString("layout:$owner","[{\"id\":\"slot\",\"page\":0,\"x\":0,\"y\":0,\"w\":2,\"h\":2,\"active\":0,\"items\":[{\"id\":\"note\",\"type\":\"note\",\"config\":\"portable note\"}]}]").commit()
     destination.backup.space.getSharedPreferences("credentials",0).edit().putString("token","keep-existing").commit()
     destination.backup.space.getSharedPreferences("nova_mind_v1",0).edit().putString(owner,"[]").commit()
     val existing=destination.insert("existing destination media".encodeToByteArray(),"existing.txt")
     val provider=LocalFile(File(root,"portable.enc"));val key="long random replacement recovery key".toCharArray()
     source.backup.export(provider,key.copyOf())
     assertFalse(File(root,"portable.enc").readBytes().toString(Charsets.ISO_8859_1).contains("portable note"))
     assertThrows(Exception::class.java){destination.backup.preview(provider,"wrong recovery key".toCharArray())}
     val plan=destination.backup.preview(provider,key.copyOf())
     assertEquals(2,plan.media);assertEquals(2,destination.backup.restoreMedia(plan))
     assertEquals(3,destination.items().size);assertEquals(2,destination.items().count{it.displayName=="same-name.txt"})
     assertArrayEquals("existing destination media".encodeToByteArray(),destination.read(existing.id))
     val copies=destination.items().filter{it.id!=existing.id};assertTrue(copies.none{it.id==a.id})
     assertTrue(copies.any{destination.read(it.id).contentEquals(first)});assertTrue(copies.any{destination.read(it.id).contentEquals(second)})
     assertEquals(1,if(hidden)destination.hidden.collections().size else destination.primary.collections().size)
     destination.backup.restoreSettings(plan)
     assertEquals(journal,destination.backup.space.getSharedPreferences("nova_mind_v1",0).getString(owner,null))
     assertTrue(destination.backup.space.getSharedPreferences("nova_widgets_v1",0).getString("layout:$owner","")!!.contains("portable note"))
     assertEquals("keep-existing",destination.backup.space.getSharedPreferences("credentials",0).getString("token",null))
     assertTrue(source.backup.history().contains("Last successful backup"));assertTrue(destination.backup.history().contains("No verified backup yet"))
     plan.close();assertThrows(Exception::class.java){destination.backup.restoreMedia(plan)}
    }finally{root.deleteRecursively()}
   }}
  }
 }
 @Test fun bothSpacesRestoreDatesPinsAndConfirmedFavouriteThenAllowLocalOverrides(){
  for(hidden in listOf(false,true)) {
   val root=File(base.cacheDir,"backup-presentation-${UUID.randomUUID()}").apply{mkdirs()}
   try {Fixture(scoped(File(root,"source")),hidden,ByteArray(32){21}).use{source->Fixture(scoped(File(root,"target")),hidden,ByteArray(32){62}).use{destination->
    val item=source.insert("presentation original".encodeToByteArray());source.addCollection(item.id)
    val c=if(hidden)source.hidden.collections().single()else source.primary.collections().single()
    if(hidden){source.hidden.adjustMediaDate(item.id,3000,"Europe/London");source.hidden.pinCollection(c.id,true);source.hidden.setFavouriteCollection(c.id)}
    else{source.primary.adjustMediaDate(item.id,3000,"Europe/London");source.primary.pinCollection(c.id,true);source.primary.setFavouriteCollection(c.id)}
    val provider=LocalFile(File(root,"archive"));val key="presentation recovery key".toCharArray();source.backup.export(provider,key.copyOf())
    val plan=destination.backup.preview(provider,key.copyOf());destination.backup.restoreMedia(plan,true)
    val copy=destination.items().single();assertEquals(3000L,copy.adjustedTakenAtEpochMillis);assertEquals("Europe/London",copy.adjustedTimeZone)
    val restored=if(hidden)destination.hidden.collections().single()else destination.primary.collections().single();assertTrue(restored.isPinned);assertNotEquals(c.id,restored.id)
    assertEquals(restored.id,if(hidden)destination.hidden.favouriteCollection()?.id else destination.primary.favouriteCollection()?.id)
    if(hidden){destination.hidden.adjustMediaDate(copy.id,null,null);destination.hidden.pinCollection(restored.id,false)}else{destination.primary.adjustMediaDate(copy.id,null,null);destination.primary.pinCollection(restored.id,false)}
    assertNull(destination.items().single().adjustedTakenAtEpochMillis);assertFalse(if(hidden)destination.hidden.collections().single().isPinned else destination.primary.collections().single().isPinned)
    // Reopening real encrypted repositories preserves the import and the newer override.
    assertNull(if(hidden)HiddenRepository(destination.context,destination.session).items().single().adjustedTakenAtEpochMillis else AndroidVaultRepository(destination.context,destination.key).items().single().adjustedTakenAtEpochMillis)
   }}}finally{root.deleteRecursively()}
  }
 }
 @Test fun foreignAndRetiredPlansCannotCrossAuthorities(){
  val root=File(base.cacheDir,"backup-authority-${UUID.randomUUID()}").apply{mkdirs()}
  try{Fixture(scoped(File(root,"source")),false,ByteArray(32){3}).use{source->Fixture(scoped(File(root,"other")),true,ByteArray(32){8}).use{other->
   source.insert("source original".encodeToByteArray());val provider=LocalFile(File(root,"archive"));val key="authority-bound recovery key".toCharArray();source.backup.export(provider,key.copyOf());val plan=source.backup.preview(provider,key.copyOf())
   assertThrows(Exception::class.java){other.backup.preview(provider,key.copyOf())}
   assertThrows(Exception::class.java){other.backup.restoreMedia(plan)};assertThrows(Exception::class.java){other.backup.restoreSettings(plan)};assertTrue(other.items().isEmpty())
   source.live.set(false);assertThrows(Exception::class.java){source.backup.restoreMedia(plan)}
  }}}finally{root.deleteRecursively()}
 }
 @Test fun interruptedAndOutOfStorageBatchKeepsExistingIndexInBothSpaces(){
  for(hidden in listOf(false,true)){
   val root=File(base.cacheDir,"backup-rollback-${UUID.randomUUID()}").apply{mkdirs()}
   try{Fixture(scoped(root),hidden,ByteArray(32){19}).use{destination->
    val original=destination.insert("preserved original".encodeToByteArray());val before=destination.metadataFile().readBytes()
    for(failure in listOf("interrupted","full")){
     val bytes="new staged media".encodeToByteArray();val item=original.copy(id=UUID.randomUUID().toString(),plaintextSize=bytes.size.toLong(),plaintextSha256=java.security.MessageDigest.getInstance("SHA-256").digest(bytes))
     val producer=BackupMediaProducer{accept->accept(item,ByteArrayInputStream(bytes));throw IOException(if(failure=="full")"No space left on device"else "Interrupted before commit")}
     assertThrows(Exception::class.java){if(hidden)destination.hidden.restorePortable(producer)else destination.primary.restorePortable(producer)}
     assertArrayEquals(before,destination.metadataFile().readBytes());assertEquals(listOf(original.id),destination.items().map{it.id});assertArrayEquals("preserved original".encodeToByteArray(),destination.read(original.id))
    }
   }}finally{root.deleteRecursively()}
  }
 }
 @Test fun exportReportsStagesInOrderAndDoesNotPublishSuccessUntilVerified(){
  val root=File(base.cacheDir,"backup-progress-${UUID.randomUUID()}").apply{mkdirs()}
  val secret="synthetic stage recovery key".toCharArray()
  try{Fixture(scoped(root),false,ByteArray(32){19}).use{source->
   source.insert("original".encodeToByteArray());val stages=mutableListOf<BackupExportStage>()
   val receipt=source.backup.export(LocalFile(File(root,"archive")),secret,onStage={stage->
    assertFalse(source.backup.history().contains("Last successful backup"))
    stages+=stage
   })
   assertEquals(BackupExportStage.entries,stages)
   assertTrue(source.backup.history().contains("Last successful backup"));assertTrue(receipt.bytes>0)
   assertTrue(secret.all{it=='\u0000'})
  }}finally{secret.fill('\u0000');root.deleteRecursively()}
 }
 @Test fun measuredPopulatedFullRestorePreservesOriginalsAndReportsOnlyRealWork(){
  for(hidden in listOf(false,true)){
   val root=File(base.cacheDir,"backup-measured-full-${UUID.randomUUID()}").apply{mkdirs()}
   val key="synthetic full restore recovery phrase".toCharArray()
   try{Fixture(scoped(File(root,"source")),hidden,ByteArray(32){17}).use{source->Fixture(scoped(File(root,"replacement")),hidden,ByteArray(32){27}).use{destination->
    val payload=measuredBinaryOriginal(600_000)
    val first=source.insert(payload,"measured-original.png","image/png");source.addCollection(first.id)
    val existing=destination.insert("original".encodeToByteArray(),"existing.txt")
    val owner=source.backup.owner
    val journal=org.json.JSONArray().put(org.json.JSONObject().put("id",UUID.randomUUID().toString()).put("time",1000).put("text","measured synthetic journal").put("mood","").put("journal",true)).toString()
    source.backup.space.getSharedPreferences("nova_mind_v1",0).edit().putString(owner,journal).commit()
    destination.backup.space.getSharedPreferences("credentials",0).edit().putString("token","preserve").commit()
    val file=File(root,"archive");val provider=LocalFile(file)
    val updates=mutableListOf<BackupProgress>()
    val receipt=source.backup.exportWithProgress(provider,key.copyOf(),onProgress={progress->
     assertFalse(source.backup.history().contains("Last successful backup"))
     updates+=progress
    })
    assertEquals(file.length(),receipt.bytes);assertEquals(1,receipt.items)
    assertEquals(listOf(0,1),updates.filter{it.stage==BackupWorkStage.ENCRYPTING}.mapNotNull{it.filesDone})
    for(stage in listOf(BackupWorkStage.HASHING,BackupWorkStage.WRITING,BackupWorkStage.VERIFYING)){
     val measured=updates.filter{it.stage==stage}.mapNotNull{it.bytesDone}
     assertEquals(0L,measured.first());assertEquals(receipt.bytes,measured.last())
     assertEquals(measured.sorted(),measured);assertTrue(measured.size>=3)
    }
    assertTrue(source.backup.history().contains("Last successful backup"))
    assertThrows(Exception::class.java){destination.backup.preview(provider,"wrong synthetic recovery phrase".toCharArray())}
    val preview=mutableListOf<BackupProgress>()
    destination.backup.preview(provider,key.copyOf(),onProgress={preview+=it}).use{plan->
     val reading=preview.filter{it.stage==BackupWorkStage.READING_ARCHIVE}
     assertTrue(reading.all{it.totalBytes==null});assertEquals(receipt.bytes,reading.last().bytesDone)
     val authenticating=preview.filter{it.stage==BackupWorkStage.AUTHENTICATING_ARCHIVE}
     assertEquals(receipt.bytes,authenticating.last().bytesDone);assertEquals(receipt.bytes,authenticating.last().totalBytes)
     val sections=mutableListOf<BackupWorkStage>()
     val result=destination.backup.restoreAll(plan,onProgress={sections+=it.stage})
     assertEquals(1,result.mediaCopies);assertTrue(result.settingsRestored)
     assertTrue(sections.contains(BackupWorkStage.RESTORING_SETTINGS));assertEquals(BackupWorkStage.RESTORING_MEDIA,sections.last())
    }
    assertArrayEquals("original".encodeToByteArray(),destination.read(existing.id))
    val restored=destination.items().single{it.id!=existing.id};assertNotEquals(first.id,restored.id);assertArrayEquals(payload,destination.read(restored.id))
    assertEquals(1,if(hidden)destination.hidden.collections().size else destination.primary.collections().size)
    assertEquals(journal,destination.backup.space.getSharedPreferences("nova_mind_v1",0).getString(owner,null))
    assertEquals("preserve",destination.backup.space.getSharedPreferences("credentials",0).getString("token",null))
   }}}finally{key.fill('\u0000');root.deleteRecursively()}
  }
 }
 @Test fun retirementDuringMeasuredDestinationWriteNeverPublishesVerification(){
  val root=File(base.cacheDir,"backup-measured-cancel-${UUID.randomUUID()}").apply{mkdirs()}
  val recovery="synthetic cancellation recovery phrase".toCharArray()
  try{Fixture(scoped(root),false,ByteArray(32){39}).use{source->
   val payload=measuredBinaryOriginal(700_000)
   val original=source.insert(payload,"measured-original.png","image/png")
   assertArrayEquals(payload,source.read(original.id))
   val file=File(root,"archive");val updates=mutableListOf<BackupProgress>()
   assertThrows(Exception::class.java){
    source.backup.exportWithProgress(LocalFile(file),recovery,onProgress={progress->
     updates+=progress
     if(progress.stage==BackupWorkStage.WRITING&&(progress.bytesDone?:0)>0)source.live.set(false)
    })
   }
   assertTrue(updates.any{it.stage==BackupWorkStage.WRITING&&(it.bytesDone?:0)>0})
   assertFalse(updates.any{it.stage==BackupWorkStage.VERIFYING||it.stage==BackupWorkStage.RECORDING})
   assertTrue(recovery.all{it=='\u0000'})
   assertEquals(listOf(original.id),source.items().map{it.id})
  }}finally{recovery.fill('\u0000');root.deleteRecursively()}
 }
 @Test fun exportStageVerificationFailureNeverReachesRecording(){
  val root=File(base.cacheDir,"backup-progress-failure-${UUID.randomUUID()}").apply{mkdirs()}
  try{Fixture(scoped(root),false,ByteArray(32){20}).use{source->
   source.insert("original".encodeToByteArray());val stages=mutableListOf<BackupExportStage>()
   val file=File(root,"archive")
   val provider=object:BackupProvider{
    override val label="Untrusted provider"
    override fun write()=FileOutputStream(file)
    override fun read():InputStream=throw IOException("Synthetic destination read failure")
   }
   assertThrows(IOException::class.java){source.backup.export(provider,"synthetic failure key".toCharArray(),onStage={stages+=it})}
   assertEquals(BackupExportStage.entries.dropLast(1),stages)
   assertFalse(source.backup.history().contains("Last successful backup"))
   assertEquals(1,source.items().size)
  }}finally{root.deleteRecursively()}
 }
 @Test fun exportRetiredAccessStopsBeforeDestinationWrite(){
  val root=File(base.cacheDir,"backup-progress-retired-${UUID.randomUUID()}").apply{mkdirs()}
  val secret="synthetic retired recovery key".toCharArray()
  try{Fixture(scoped(root),false,ByteArray(32){22}).use{source->
   source.insert("original".encodeToByteArray());val stages=mutableListOf<BackupExportStage>()
   val file=File(root,"archive")
   assertThrows(Exception::class.java){source.backup.export(LocalFile(file),secret,onStage={stage->
    stages+=stage
    if(stage==BackupExportStage.WRITING)source.live.set(false)
   })}
   assertEquals(BackupExportStage.entries.take(4),stages)
   assertFalse(file.exists())
   assertTrue(secret.all{it=='\u0000'})
   assertEquals(1,source.items().size)
  }}finally{secret.fill('\u0000');root.deleteRecursively()}
 }
 @Test fun providerTamperingNeverRecordsVerifiedDestination(){
  val root=File(base.cacheDir,"backup-provider-${UUID.randomUUID()}").apply{mkdirs()}
  try{Fixture(scoped(root),false,ByteArray(32){6}).use{source->
   source.insert("original".encodeToByteArray());val file=File(root,"tampered")
   val provider=object:BackupProvider{override val label="Untrusted provider";override fun write()=FileOutputStream(file);override fun read():InputStream{val bytes=file.readBytes();bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte();return ByteArrayInputStream(bytes)}}
   assertThrows(Exception::class.java){source.backup.export(provider,"provider test recovery key".toCharArray())}
   assertFalse(source.backup.history().contains("Last successful backup"));assertTrue(source.backup.history().contains("Failed"));assertEquals(1,source.items().size)
  }}finally{root.deleteRecursively()}
 }
 @Test fun largeMultiChunkMediaRoundtripUsesBoundedStreamsInBothSpaces(){
  val size=17L*1024*1024+31
  fun generated()=object:InputStream(){var position=0L
   override fun read():Int=if(position==size)-1 else ((position++%251).toInt())
   override fun read(buffer:ByteArray,offset:Int,length:Int):Int {if(length==0)return 0;if(position==size)return -1;val count=minOf(length.toLong(),size-position).toInt();repeat(count){buffer[offset+it]=((position+it)%251).toByte()};position+=count;return count}
  }
  fun hash(input:InputStream):ByteArray {val digest=java.security.MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536);var total=0L;input.use{while(true){val count=it.read(buffer);if(count<0)break;digest.update(buffer,0,count);total+=count}};assertEquals(size,total);buffer.fill(0);return digest.digest()}
  val expected=hash(generated())
  for(hidden in listOf(false,true)){
   val root=File(base.cacheDir,"backup-large-${UUID.randomUUID()}").apply{mkdirs()}
   try{Fixture(scoped(File(root,"source")),hidden,ByteArray(32){43}).use{source->Fixture(scoped(File(root,"replacement")),hidden,ByteArray(32){72}).use{destination->
    val descriptor=VaultItem(UUID.randomUUID().toString(),"video/mp4","large-synthetic-payload.mp4",1,size,expected,ByteArray(12),VaultItemState.COMPLETE)
    val producer=BackupMediaProducer{accept->generated().use{accept(descriptor,it)};null}
    if(hidden)source.hidden.restorePortable(producer)else source.primary.restorePortable(producer)
    val provider=LocalFile(File(root,"archive"));val key="large replacement-device recovery key".toCharArray()
    source.backup.export(provider,key.copyOf());val plan=destination.backup.preview(provider,key.copyOf());assertEquals(1,destination.backup.restoreMedia(plan));val restored=destination.items().single()
    val actual=if(hidden)destination.hidden.withTransferSource(restored.id,{false}){_,input->hash(input)}else destination.primary.withHiddenCopySource(restored.id,{false}){_,input->hash(input)}
    assertArrayEquals(expected,actual);assertEquals(size,restored.plaintextSize)
   }}}finally{root.deleteRecursively()}
  }
 }
 @Test fun savedAppDefinitionsStripCredentialQueriesPreserveExistingIdsAndMapHomeShortcuts(){
  for(hidden in listOf(false,true)){
   val root=File(base.cacheDir,"backup-apps-${UUID.randomUUID()}").apply{mkdirs()}
   try{Fixture(scoped(File(root,"source")),hidden,ByteArray(32){13}).use{source->Fixture(scoped(File(root,"replacement")),hidden,ByteArray(32){27}).use{destination->
    fun store(f:Fixture,action:(uk.co.traynor.privategallery.core.privateapps.PrivateAppStore)->Unit){f.access.leases.acquire().use{lease->
     val store=if(hidden)uk.co.traynor.privategallery.core.privateapps.HiddenPrivateAppStore(f.context.noBackupFilesDir,f.session,f.session.authority(),false,{f.access.current()},{commit->lease.commit{commit.run()}})
     else uk.co.traynor.privategallery.core.privateapps.PrimaryPrivateAppStore(File(f.context.filesDir,"private-apps"),lease.key(),{f.access.current()},{commit->lease.commit{commit()}})
     action(store)
    }}
    val sourceId=UUID.randomUUID().toString();val existingId=UUID.randomUUID().toString()
    store(source){it.update{catalog->catalog.upsert(uk.co.traynor.privategallery.core.privateapps.PrivateAppCatalog.App(sourceId,"Portable app","https://example.org/app?token=DO_NOT_EXPORT#private","","browser","",false,true,true))}}
    store(destination){it.update{catalog->catalog.upsert(uk.co.traynor.privategallery.core.privateapps.PrivateAppCatalog.App(existingId,"Existing app","https://example.net/","","browser","",true,true,true))}}
    val data=BackupApps(source.context,source.access).snapshot();assertFalse(data.toString(Charsets.ISO_8859_1).contains("DO_NOT_EXPORT"))
    val target=BackupApps(destination.context,destination.access);assertEquals(1,target.restore(data));assertEquals(0,target.restore(data))
    store(destination){assertTrue(it.read().apps.any{app->app.id()==existingId&&app.requireAuthentication()});assertEquals(2,it.read().apps.size)}
    val binding=target.homeBinding(data);val mapped=checkNotNull(binding.first["web:$sourceId"]);assertNotEquals("web:$sourceId",mapped);assertTrue(binding.second.toString().contains(mapped))
    val profile=org.json.JSONObject().put("installed",org.json.JSONArray()).put("pages",org.json.JSONArray().put(org.json.JSONArray().put("web:$sourceId"))).put("dock",org.json.JSONArray().put("web:$sourceId")).put("folders",org.json.JSONArray()).put("wallpaper",org.json.JSONObject().put("builtin","Aurora"))
    val state=org.json.JSONObject().put("schema",1).put("current",source.backup.owner).put("theme","dark").put(source.backup.owner,profile)
    source.backup.space.getSharedPreferences("nova_preview_v1",0).edit().putString("state",state.toString()).commit()
    val values=source.backup.space.backupValues();try{destination.backup.space.restoreBackupValues(values,binding.first,binding.second)}finally{values.values.forEach{it.fill(0)}}
    val restored=destination.backup.space.getSharedPreferences("nova_preview_v1",0).getString("state","")!!
    assertTrue(restored.contains(mapped));assertFalse(restored.contains("web:$sourceId"));data.fill(0)
   }}}finally{root.deleteRecursively()}
  }
 }
}
