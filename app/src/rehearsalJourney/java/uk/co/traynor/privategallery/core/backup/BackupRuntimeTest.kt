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
 @Test fun readerSevenRestoresOptInNovaConversationWithoutReplacingOrCrossingSpaces() {
  val root=File(base.cacheDir,"backup-nova-conversation-${UUID.randomUUID()}").apply{mkdirs()}
  val key="synthetic Build 109 conversation recovery phrase".toCharArray()
  val transcript=uk.co.traynor.privategallery.intelligence.ConversationMemoryCodec.fresh(listOf(
   uk.co.traynor.privategallery.intelligence.IntelligenceExchange("Fictional greeting","Fictional Nova reply")))
  val data=uk.co.traynor.privategallery.intelligence.ConversationMemoryCodec.encode(transcript)
  val manifest=org.json.JSONObject().put("schema",BackupPolicy.manifestSchema(7)).put("minReader",7)
   .put("maxReader",7).put("owner","primary").put("minNovaVersion",BackupPolicy.minimumVersion(7))
   .put("maxNovaVersion",BackupPolicy.maximumVersion(7)).put("created",System.currentTimeMillis())
   .toString().encodeToByteArray()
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
    target.backup.preview(provider,key.copyOf()).use{plan->
     assertTrue(plan.includesNovaConversation);assertEquals(1,plan.novaConversationTurns)
     assertEquals(1,target.backup.restoreNovaConversation(plan))
     assertThrows(Exception::class.java){target.backup.restoreNovaConversation(plan)}
    }
    val memory=uk.co.traynor.privategallery.intelligence.LauncherConversationMemory(target.context,target.backup::current)
    val restored=checkNotNull(memory.load())
    assertNotEquals(transcript.id,restored.id)
    assertEquals("Fictional Nova reply",restored.exchanges.single().answer)
    assertNull(restored.exchanges.single().providerChoice)
    val exported=LocalFile(File(root,"roundtrip.enc"))
    target.backup.exportWithProgress(exported,key.copyOf(),includeNovaMemory=false,includeNovaConversation=true,onProgress={})
    target.backup.preview(exported,key.copyOf()).use{plan->assertTrue(plan.includesNovaConversation);assertEquals(1,plan.novaConversationTurns)}
    val default=LocalFile(File(root,"default.enc"))
    target.backup.export(default,key.copyOf())
    target.backup.preview(default,key.copyOf()).use{assertFalse(it.includesNovaConversation)}
   }
  }finally{
   key.fill('\u0000');data.fill(0);manifest.fill(0);collections.fill(0);root.deleteRecursively()
  }
 }
}
