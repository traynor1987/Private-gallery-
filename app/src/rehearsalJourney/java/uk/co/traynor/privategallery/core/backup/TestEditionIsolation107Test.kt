package uk.co.traynor.privategallery.core.backup

import android.content.Context
import android.content.ContextWrapper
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
class TestEditionIsolation107Test {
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
  fun insert(bytes:ByteArray,name:String="same-name.txt"):VaultItem=if(isHidden)hidden.importMedia(name,"text/plain",ByteArrayInputStream(bytes),true)else (primary.importVerified(VaultImportSource(name,"text/plain",{ByteArrayInputStream(bytes)},createDistinctCopy=true))as ImportResult.Imported).item
  fun items()=if(isHidden)hidden.items()else primary.items()
  fun read(id:String)=if(isHidden)hidden.withTransferSource(id,{false}){_,stream->stream.readBytes()}else primary.withHiddenCopySource(id,{false}){_,stream->stream.readBytes()}
  fun addCollection(id:String){if(isHidden){val c=hidden.createCollection("Backed up collection");hidden.addItemsToCollection(c.id,listOf(id))}else{val c=primary.createCollection("Backed up collection");primary.addItemsToCollection(c.id,listOf(id))}}
  fun metadataFile()=if(isHidden)File(context.noBackupFilesDir,"hidden-media-v1/metadata-00000000-0000-0000-0000-000000000000.enc")else File(context.filesDir,"vault/vault-index.enc")
  override fun close(){backup.close();session.lock();key.fill(0)}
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

 @Test fun restoredOptInsCannotActivateDeviceIntegration() {
  if (!uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
  val prefs=base.getSharedPreferences("nova_guardian_capture",0)
  val before=prefs.all["enabled"]
  try {
   assertTrue(prefs.edit().putBoolean("enabled",true).commit())
   assertFalse(uk.co.traynor.privategallery.core.guardian.GuardianCapture.isEnabled(base))
   assertFalse(uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener.hasAccess(base))
   assertFalse(uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPause.canArm(base))
   val role=uk.co.traynor.privategallery.core.messaging.NativeMessagingRole(base)
   assertFalse(role.snapshot().canRequest)
   assertFalse(role.snapshot().holdsRole)
   assertNull(role.requestIntent())
   assertFalse(uk.co.traynor.privategallery.core.messaging.NativeSms(base).hasRole())
   assertFalse(uk.co.traynor.privategallery.home2.NovaReminders.canNotify(base))
   assertEquals(true,prefs.all["enabled"])
   val manager=base.getSystemService(android.app.role.RoleManager::class.java)
   assertFalse(manager.isRoleHeld(android.app.role.RoleManager.ROLE_HOME))
   assertFalse(manager.isRoleHeld(android.app.role.RoleManager.ROLE_SMS))
  } finally {
   val editor=prefs.edit()
   if(before is Boolean) editor.putBoolean("enabled",before) else editor.remove("enabled")
   assertTrue(editor.commit())
  }
 }
}
