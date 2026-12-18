package uk.co.traynor.privategallery.ui

import android.content.*
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import uk.co.traynor.privategallery.core.evidence.*
import uk.co.traynor.privategallery.core.hidden.HiddenRepository
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.core.vault.*

/** Actual Host/dialog composition, real Activity lifecycle and observable synthetic Android FDs. */
class EvidenceSaf179Test {
 @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
 private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
 private class Picker:ActivityResultRegistry(){
  var request:Int?=null;var contract="";var launches=0;var input:Any?=null
  override fun <I,O> onLaunch(requestCode:Int,contract:ActivityResultContract<I,O>,input:I,options:ActivityOptionsCompat?){request=requestCode;this.contract=contract.javaClass.simpleName;this.input=input;launches++}
  fun returnDocument(uri:Uri?){
   if(contract=="OpenMultipleDocuments")assertTrue(dispatchResult(checkNotNull(request),listOfNotNull(uri)))
   else assertTrue(dispatchResult(checkNotNull(request),uri))
  }
  fun returnPermission(accepted:Boolean){assertTrue(dispatchResult(checkNotNull(request),if(accepted)android.app.Activity.RESULT_OK else android.app.Activity.RESULT_CANCELED,null))}
 }
 private class Provider(val directory:File):DocumentsProvider(){
  val reads=AtomicInteger();val writes=AtomicInteger();val cancellations=AtomicInteger();val closes=AtomicInteger()
  val deleted=CopyOnWriteArrayList<String>();val writeEntered=CountDownLatch(1);val release=CountDownLatch(1)
  @Volatile var blockWrites=false
  @Volatile var blockReads=false
  val readEntered=CountDownLatch(1)
  val phase=java.util.concurrent.atomic.AtomicReference("idle")
  val failureClass=java.util.concurrent.atomic.AtomicReference<String?>(null)
  val writeHolding=java.util.concurrent.atomic.AtomicBoolean()
  val cancelledDuringWriteHold=java.util.concurrent.atomic.AtomicBoolean()
  val readHolding=java.util.concurrent.atomic.AtomicBoolean()
  val cancelledDuringReadHold=java.util.concurrent.atomic.AtomicBoolean()
  private val workers=Executors.newCachedThreadPool()
  fun file(id:String)=File(directory,if(id=="archive-alias")"archive"else id)
  override fun onCreate()=true
  override fun queryRoots(projection:Array<out String>?):Cursor=MatrixCursor(arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID))
  override fun queryChildDocuments(parentDocumentId:String,projection:Array<out String>?,sortOrder:String?):Cursor=MatrixCursor(arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID))
  override fun queryDocument(documentId:String,projection:Array<out String>?):Cursor {
   val columns=projection?:arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,OpenableColumns.DISPLAY_NAME,DocumentsContract.Document.COLUMN_LAST_MODIFIED,DocumentsContract.Document.COLUMN_MIME_TYPE)
   return MatrixCursor(columns).apply{addRow(columns.map{column->when(column){
    DocumentsContract.Document.COLUMN_DOCUMENT_ID->documentId
    OpenableColumns.DISPLAY_NAME->"picker179.txt"
    DocumentsContract.Document.COLUMN_LAST_MODIFIED->1700000000000L
    DocumentsContract.Document.COLUMN_MIME_TYPE->if(documentId.startsWith("archive"))"application/octet-stream"else"text/plain"
    else->null
   }})}
  }
  override fun deleteDocument(documentId:String){deleted.add(documentId);file(documentId).delete()}
  override fun openDocument(documentId:String,mode:String,signal:CancellationSignal?):ParcelFileDescriptor {
   val input=mode=="r";phase.set(if(input)"read opened"else"write opened")
   if(input)reads.incrementAndGet()else writes.incrementAndGet()
   signal?.setOnCancelListener{if(writeHolding.get())cancelledDuringWriteHold.set(true);if(readHolding.get())cancelledDuringReadHold.set(true);cancellations.incrementAndGet();release.countDown()}
   if((!input&&blockWrites)||(input&&blockReads)) {
    val pipe=ParcelFileDescriptor.createReliablePipe()
    workers.execute{
     try {
      if(input){phase.set("read gate");readHolding.set(true);readEntered.countDown();try{check(release.await(30,TimeUnit.SECONDS))}finally{readHolding.set(false)};ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use{it.write(file(documentId).readBytes())}}
      else ParcelFileDescriptor.AutoCloseInputStream(pipe[0]).use{stream->
       check(stream.read()>=0){"Provider received no output bytes"};phase.set("write gate");writeHolding.set(true);writeEntered.countDown()
       try{check(release.await(30,TimeUnit.SECONDS))}finally{writeHolding.set(false)}
       val buffer=ByteArray(8192);while(stream.read(buffer)>=0){};buffer.fill(0)
      }
     }catch(failure:Exception){failureClass.set(failure.javaClass.simpleName)}finally{closes.incrementAndGet();runCatching{if(input)pipe[1].close()else pipe[0].close()}}
    }
    return if(input)pipe[0]else pipe[1]
   }
   val flags=if(input)ParcelFileDescriptor.MODE_READ_ONLY else ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
   return ParcelFileDescriptor.open(file(documentId),flags,android.os.Handler(android.os.Looper.getMainLooper())){closes.incrementAndGet()}
  }
  fun uri(id:String):Uri = if(id=="archive-alias")DocumentsContract.buildDocumentUriUsingTree(DocumentsContract.buildTreeDocumentUri("evidence179.fixture","root"),"archive")else DocumentsContract.buildDocumentUri("evidence179.fixture",id)
  fun close(){release.countDown();workers.shutdownNow()}
 }
 /** A diagnostic timeout never passes a test or changes its authority assertions. */
 private class GraceWatchdog(enabled:Boolean):AutoCloseable {
  private val phase=java.util.concurrent.atomic.AtomicReference("fixture construction")
  private val worker=if(enabled)Executors.newSingleThreadScheduledExecutor{task->Thread(task,"evidence179-grace-watchdog").apply{isDaemon=true}}else null
  private val task=worker?.schedule({
   android.util.Log.e("Evidence179Fixture","Hidden grace stalled: phase=${phase.get()}")
   Thread.getAllStackTraces().forEach{(thread,stack)->
    android.util.Log.e("Evidence179Fixture","Thread ${thread.name} state=${thread.state}")
    stack.forEach{frame->android.util.Log.e("Evidence179Fixture","  ${frame.className}.${frame.methodName}:${frame.lineNumber}")}
   }
  },30,TimeUnit.SECONDS)
  fun step(value:String){phase.set(value)}
  override fun close(){task?.cancel(false);worker?.shutdownNow()}
 }
 private inner class Harness(val secret:Boolean=false,val seed:Boolean=false):AutoCloseable {
  private val activity=compose.activity
  private val foreground=java.util.concurrent.atomic.AtomicBoolean(activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
  val root=File(activity.cacheDir,"evidence-saf179-${UUID.randomUUID()}").apply{mkdirs()}
  val provider=Provider(File(root,"provider").apply{mkdirs()}).apply{attachInfo(activity,ProviderInfo().apply{authority="evidence179.fixture";exported=true;grantUriPermissions=true;readPermission="android.permission.MANAGE_DOCUMENTS";writePermission="android.permission.MANAGE_DOCUMENTS"})}
  val resolver=ContentResolver.wrap(provider)
  val context=object:ContextWrapper(activity){
   override fun getContentResolver()=resolver
   override fun getFilesDir()=File(root,"files").apply{mkdirs()}
   override fun getNoBackupFilesDir()=File(root,"no-backup").apply{mkdirs()}
   override fun getApplicationContext():Context=this
  }
  val routeCreations=AtomicInteger()
  val epoch=AtomicLong(1);val clock=AtomicLong(1000);val generation=AtomicLong();val key=ByteArray(32){49}
  val hidden=if(secret)HiddenSession{clock.get()}.also{check(it.complete(it.beginAuthentication(),key.copyOf()))}else null
  val authentication=hidden?.authentication()
  val accesses=CopyOnWriteArrayList<EvidenceAccess>();val picker=Picker();val dismissals=AtomicInteger();val security=CopyOnWriteArrayList<String>();val gate=Any()
  val stageDirectory=File(root,"cipher-staging")
  val foregroundReconciliations=AtomicInteger()
  var onNextResumed:((Lifecycle.State)->Unit)?=null
  lateinit var owner:EvidenceOwnerSession
  val same={epoch.get()==1L&&(hidden==null||hidden.isAuthenticationCurrent(authentication))}
  val lifecycleObserver=LifecycleEventObserver{_,event->
   if(event==Lifecycle.Event.ON_RESUME){
    foreground.set(true)
    // Installed before Host: this one-shot test boundary runs inside the actual resume
    // event, after ON_START reconciliation and before Host may process its resume.
    val action=onNextResumed;onNextResumed=null;action?.invoke(activity.lifecycle.currentState)
   }
   if(event==Lifecycle.Event.ON_PAUSE)foreground.set(false)
   if(event==Lifecycle.Event.ON_STOP)hidden?.onBackground(60_000)
   if(event==Lifecycle.Event.ON_START){hidden?.onForeground();foregroundReconciliations.incrementAndGet()} // Before RESUMED, as in Main.
  }
  init {
   provider.file("source").writeText("Synthetic private picker179 transcript; no external evidence")
   if(seed){
    val random=java.util.Random(179);val alphabet="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toByteArray(Charsets.US_ASCII)
    val bytes=ByteArray(256*1024){alphabet[random.nextInt(alphabet.size)]}
    check(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).length==bytes.size)
    val original=try{if(hidden==null)(AndroidVaultRepository(context,key).importVerified(VaultImportSource("seed179.txt","text/plain",{bytes.inputStream()}))as ImportResult.Imported).item else HiddenRepository(context,hidden).importMedia("seed179.txt","text/plain",bytes.inputStream())}finally{bytes.fill(0)}
    val initial=access()
    try {
     val record=EvidenceCatalog.Evidence(UUID.randomUUID().toString(),original.id,original.displayName,original.mimeType,EvidenceArchive.hex(original.plaintextSha256),original.plaintextSize,1,EvidenceMetadata.fromItem(original),"","",emptyList(),emptyList(),emptyList(),emptyList())
     initial.store.update{it.upsertEvidence(record,1,"REGISTER").upsertIncident(EvidenceCatalog.Incident(UUID.randomUUID().toString(),"Picker incident179",0,0,"","",emptyList(),listOf(record.id()),emptyList(),false,false,emptyList()),2,"CREATE")}
    }finally{initial.close()}
   }
   instrumentation.runOnMainSync{
    activity.lifecycle.addObserver(lifecycleObserver)
    owner=EvidenceOwnerSession(if(secret)EvidenceCatalog.Owner.HIDDEN else EvidenceCatalog.Owner.PRIMARY,same,accessFactory={
     if(!same()||!foreground.get())null else access().also{accesses.add(it)}
    },routeFactory={routeCreations.incrementAndGet();error("SAF fixture must not create routes")},primarySystemAllowed={false},ciphertextStaging=stageDirectory,
     lockOriginating={security.add("Lock Vault");hidden?.lock();epoch.incrementAndGet()},panic={security.add("Panic Exit");hidden?.lock();epoch.incrementAndGet()},hide={security.add("Hide Content");hidden?.revokeOperations();epoch.incrementAndGet()})
   }
  }
  private fun access():EvidenceAccess {
   if(hidden!=null)return EvidenceAccess.hidden(context,hidden){same()&&foreground.get()}
   val operation=generation.incrementAndGet()
   return EvidenceAccess.primary(context,key,{key},{same()&&generation.get()==operation&&foreground.get()},{key.copyOf()},gate)
  }
  fun resumeDiagnostics():String = "lifecycle=${activity.lifecycle.currentState} foreground=${foreground.get()} pendingResumeHook=${onNextResumed!=null} reconciliations=${foregroundReconciliations.get()} accesses=${accesses.size} dismissals=${dismissals.get()} reads=${provider.reads.get()}"
  fun diagnostics():String = "foreground=${foreground.get()} accesses=${accesses.size} dismissals=${dismissals.get()} pickerLaunches=${picker.launches} reads=${provider.reads.get()} writes=${provider.writes.get()} closes=${provider.closes.get()} cancellations=${provider.cancellations.get()} providerPhase=${provider.phase.get()} exportRejected=${compose.onAllNodesWithText("Export could not complete.",substring=true).fetchSemanticsNodes().isNotEmpty()} archiveRejected=${compose.onAllNodesWithText("No report was published.",substring=true).fetchSemanticsNodes().isNotEmpty()} savingShown=${compose.onAllNodesWithText("Saving evidence export").fetchSemanticsNodes().isNotEmpty()}"
  fun show(){val registryOwner=object:ActivityResultRegistryOwner{override val activityResultRegistry=picker}
   compose.setContent{CompositionLocalProvider(LocalContext provides context,LocalActivityResultRegistryOwner provides registryOwner){PrivateGalleryTheme(AppTheme.DARK){EvidenceLockerHost(owner,true,preparePermission={Intent("synthetic.evidence179.PERMISSION")}){dismissals.incrementAndGet()}}}}
   compose.waitUntil(20000){compose.onAllNodesWithText("Connect Vault collection").fetchSemanticsNodes().isNotEmpty()}
  }
  fun returnFromPicker(uri:Uri?,advance:Long=0){
   compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
   clock.addAndGet(advance)
   instrumentation.runOnMainSync{picker.returnDocument(uri)}
   compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
  }
  fun exportDialog(){click("Timeline");click("Picker incident179");click("Incident tools");click("Export");click("Review export")
   compose.waitUntil(15000){compose.onAllNodesWithText("Export password (at least 12 characters)").fetchSemanticsNodes().isNotEmpty()}
  }
  fun encryptedPicker():ByteArray {
   exportDialog();assertEquals(0,picker.launches);assertEquals(0,provider.writes.get())
   field("Export password (at least 12 characters)").performTextReplacement(PASSWORD)
   field("Repeat password").performTextReplacement(PASSWORD);click("Prepare encrypted export")
   compose.waitUntil(45000){picker.launches==1}
   assertEquals("CreateDocument",picker.contract);assertEquals("private-gallery-evidence.pgevidence",picker.input)
   assertFalse(accesses.first().current())
   val stage=stageDirectory.listFiles()!!.single();assertEquals(256,android.system.Os.stat(stage.path).st_mode and 511)
   return stage.readBytes()
  }
  fun archiveBytes():ByteArray {
   val access=accesses.last();val catalog=access.store.read();val selected=catalog.incidents().single()
   return ByteArrayOutputStream().use{output->val password=PASSWORD.toCharArray();try{EvidenceArchive.write(EvidenceExportPlan(catalog,listOf(selected.id()),emptyList(),EvidenceEgress.digest(catalog),false),access.reader(),password,output);output.toByteArray()}finally{password.fill('\u0000')}}
  }
  fun openArchive(){provider.file("archive").writeBytes(archiveBytes());click("Open encrypted export");returnFromPicker(provider.uri("archive"));authenticate()}
  fun authenticate(){compose.waitUntil(15000){compose.onAllNodesWithText("Archive password").fetchSemanticsNodes().isNotEmpty()};field("Archive password").performTextReplacement(PASSWORD);click("Authenticate and open")}
  fun waitReport(){compose.waitUntil(45000){compose.onAllNodesWithContentDescription("Authenticated evidence PDF report").fetchSemanticsNodes().isNotEmpty()}}
  override fun close(){provider.close();instrumentation.runOnMainSync{activity.lifecycle.removeObserver(lifecycleObserver);owner.close()};accesses.forEach{it.close()};hidden?.lock();key.fill(0);root.deleteRecursively()}
 }
 private fun field(label:String)=compose.onNode(hasSetTextAction() and hasText(label))
 private fun click(text:String){
  if(text=="Import Evidence"||text=="Open encrypted export")compose.evidenceNode(hasText("More actions")).performClick()
  compose.evidenceNode(hasText(text),last=true).performClick()
 }
 // Measure the real menu OnClick handler on Main, not Compose lookup, input dispatch
 // or its post-action idle wait. The same two-second bound and live held-operation
 // precondition apply; actual authority retirement is still independently asserted.
 private fun timedRetirementClick(action:String,held:()->Boolean){
  compose.evidenceNode(hasText(action),last=true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){invoke->
   assertTrue("Retirement starts while operation is still held",held())
   val before=android.os.SystemClock.elapsedRealtime()
   assertTrue("Production security menu action accepted",invoke())
   val elapsed=android.os.SystemClock.elapsedRealtime()-before
   android.util.Log.i("Evidence179Fixture","Security action $action main-handler durationMs=$elapsed")
   assertTrue("Retirement handler must return within 2000ms while operation is held; elapsed=$elapsed",elapsed<2000)
  }
 }
 private fun assertEmptyArchivePassword(){compose.waitUntil(15000){compose.onAllNodesWithText("Archive password").fetchSemanticsNodes().isNotEmpty()};assertEquals("",field("Archive password").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)}
 @Test fun importPickerRecreatesAuthorityOnlyAfterResumedOriginalAuthentication()=importFlow(false,false,0)
 @Test fun latePickerAfterReauthenticationCannotReadOrImportItsDocument()=importFlow(false,true,0)
 @Test fun hiddenWithinGracePickerCapturesFreshAuthorityAfterForegroundReconciliation()=importFlow(true,false,30_000)
 @Test fun hiddenExpiredPickerCannotReadDocumentAfterRealForegroundReconciliation()=importFlow(true,false,60_000)
 @Test fun hiddenReauthenticatedPickerCannotReviveOriginalAuthentication()=importFlow(true,true,60_000)
 private fun importFlow(hidden:Boolean,reauthenticate:Boolean,advance:Long){GraceWatchdog(hidden&&!reauthenticate&&advance==30_000L).use{watchdog->Harness(secret=hidden).use{f->
  watchdog.step("composing Host");f.show();watchdog.step("launching import picker");val old=f.accesses.single();click("Import Evidence")
  assertEquals("OpenMultipleDocuments",f.picker.contract);assertFalse(old.current());assertEquals(0,f.provider.reads.get())
  val originalPickerRequest=checkNotNull(f.picker.request)
  watchdog.step("stopping Activity");compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED);f.clock.addAndGet(advance)
  if(reauthenticate&&f.hidden==null)f.epoch.incrementAndGet()
  assertEquals("No provider read while stopped",0,f.provider.reads.get())
  if(reauthenticate&&f.hidden!=null){
   // Reconcile the expired background gap through the actual Activity lifecycle first,
   // then authenticate a new identity while resumed before delivering the old result.
   val reconciliationsBeforeResume=f.foregroundReconciliations.get()
   val resumeFailure=java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
   val dispatchedPendingResult=java.util.concurrent.atomic.AtomicBoolean()
   val resumeHookCompleted=java.util.concurrent.atomic.AtomicBoolean()
   val resumePhase=java.util.concurrent.atomic.AtomicReference("hook installed")
   instrumentation.runOnMainSync{f.onNextResumed={state->
    try{
     resumePhase.set("callback entered")
     assertEquals(android.os.Looper.getMainLooper(),android.os.Looper.myLooper())
     assertEquals(Lifecycle.State.RESUMED,state)
     assertTrue("Actual ON_START foreground reconciliation must precede delivery",f.foregroundReconciliations.get()>reconciliationsBeforeResume)
     assertFalse("Foreground expiry must retire the captured authentication",f.hidden.isAuthenticationCurrent(f.authentication))
     assertFalse(f.hidden.isUnlocked);assertFalse(old.current());assertEquals(1,f.accesses.size)
     resumePhase.set("expired authentication verified")
     check(f.hidden.complete(f.hidden.beginAuthentication(),f.key.copyOf()))
     assertTrue(f.hidden.isUnlocked);assertFalse(f.hidden.isAuthenticationCurrent(f.authentication))
     assertEquals("The original picker must be the only launch",1,f.picker.launches)
     assertEquals("OpenMultipleDocuments",f.picker.contract);assertEquals(originalPickerRequest,f.picker.request)
     assertEquals(0,f.provider.reads.get());assertEquals(1,f.accesses.size)
     val closedFlag=EvidenceOwnerSession::class.java.getDeclaredField("closed").apply{isAccessible=true}.get(f.owner) as java.util.concurrent.atomic.AtomicBoolean
     assertFalse("Original pending owner must still be live at dispatch",closedFlag.get())
     resumePhase.set("dispatching original pending result")
     assertEquals("Original picker owner must not have dismissed before delivery",0,f.dismissals.get())
     f.picker.returnDocument(f.provider.uri("source"));dispatchedPendingResult.set(true);resumePhase.set("original result dispatched")
    }catch(failure:Throwable){resumePhase.set("callback failed");resumeFailure.set(failure)}finally{resumeHookCompleted.set(true)}
   }}
   compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
   // ActivityScenario's stage publication is not completion of our lifecycle observer.
   try{compose.waitUntil(15000){resumeHookCompleted.get()}}
   catch(failure:ComposeTimeoutException){throw AssertionError("Resume hook did not complete: phase=${resumePhase.get()} ${f.resumeDiagnostics()}",failure)}
   resumeFailure.get()?.let{throw AssertionError("Resume-time stale-result precondition failed",it)}
   assertTrue("Old result must be dispatched in the live original resume turn",dispatchedPendingResult.get())
  }else {
   instrumentation.runOnMainSync{f.picker.returnDocument(f.provider.uri("source"))}
   instrumentation.waitForIdleSync();assertEquals("No provider read after delivery while stopped",0,f.provider.reads.get())
  }
  watchdog.step("resuming Activity");compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
  watchdog.step("awaiting fresh authority and imported catalogue")
  if(reauthenticate||hidden&&advance>=60_000){
   compose.waitUntil(15000){f.dismissals.get()>0};assertEquals(0,f.provider.reads.get());assertEquals(1,f.accesses.size);assertFalse(old.current());assertFalse(f.owner.sameAuthentication())
   if(reauthenticate&&f.hidden!=null){assertTrue("The genuinely new authentication must remain distinct",f.hidden.isUnlocked);assertFalse(f.hidden.isAuthenticationCurrent(f.authentication))}
  }
  else {
   compose.waitUntil(15000){f.accesses.size==2}
   val fresh=f.accesses.last();assertTrue(fresh.current());assertFalse(old.current())
   // The multi-document picker imports encrypted originals into the full-page review.
   // Registration still requires the owner's OCR and grouping approval.
   assertTrue("Picker return must not register evidence before review",fresh.store.read().evidence().isEmpty())
   compose.waitUntil(15000){compose.onAllNodes(hasText("Run offline OCR") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
   click("Run offline OCR")
   compose.waitUntil(45000){compose.onAllNodesWithText("Review groups").fetchSemanticsNodes().isNotEmpty()}
   click("Review groups");click("Save approved evidence")
   // A synchronous store read must not make the instrumentation wait predicate unbounded.
   val imported=java.util.concurrent.atomic.AtomicReference<EvidenceCatalog?>(null)
   val readFailure=java.util.concurrent.atomic.AtomicReference<Class<*>?>(null)
   val observer=Executors.newSingleThreadScheduledExecutor{task->Thread(task,"evidence179-import-observer").apply{isDaemon=true}}
   val poll=observer.scheduleWithFixedDelay({try{imported.set(fresh.store.read())}catch(failure:Exception){readFailure.set(failure.javaClass)}},0,50,TimeUnit.MILLISECONDS)
   val importedCatalog=try{
    compose.waitUntil(45000){imported.get()?.evidence()?.singleOrNull()?.ocr()?.isNotEmpty()==true}
    checkNotNull(imported.get())
   }catch(failure:ComposeTimeoutException){throw AssertionError("Fresh import readiness: records=${imported.get()?.evidence()?.size} readFailure=${readFailure.get()?.simpleName}",failure)}
   finally{poll.cancel(true);observer.shutdownNow()}
   watchdog.step("verifying imported original")
   val record=importedCatalog.evidence().single();assertEquals("picker179.txt",record.metadata().sourceName());assertEquals(1700000000000L,record.metadata().fileModifiedAt())
   val bytes=fresh.reader().readVerified(record.sourceId()){_,input->input.readBytes()};try{assertArrayEquals(f.provider.file("source").readBytes(),bytes)}finally{bytes.fill(0)}
   assertTrue(f.provider.file("source").isFile);assertTrue(f.provider.deleted.isEmpty())
  }
   watchdog.step("fixture cleanup")
 }}}
 @Test fun encryptedPreparePickerFreshControllerCopiesExactSealedCiphertext() {Harness(seed=true).use{f->
  f.show();val ciphertext=f.encryptedPicker()
  try {
   f.returnFromPicker(f.provider.uri("output"))
   compose.waitUntil(30000){f.provider.writes.get()==1&&f.provider.file("output").length()==ciphertext.size.toLong()&&compose.onAllNodesWithText("Password-encrypted .pgevidence export saved.",substring=true).fetchSemanticsNodes().isNotEmpty()}
   assertEquals(2,f.accesses.size);assertFalse(f.accesses.first().current());assertTrue(f.accesses.last().current())
   assertArrayEquals(ciphertext,f.provider.file("output").readBytes());assertTrue(f.provider.deleted.isEmpty())
   compose.waitUntil(15000){f.stageDirectory.listFiles().orEmpty().isEmpty()}
   assertEquals(1,f.accesses.last().sources.list().size)
  }finally{ciphertext.fill(0)}
 }}
 @Test fun cancelledOutputPickerDiscardsOnlySealedCiphertextAndPreservesOriginals() {Harness(seed=true).use{f->
  f.show();f.encryptedPicker().fill(0);f.returnFromPicker(null)
  compose.waitUntil(15000){f.accesses.size==2&&f.stageDirectory.listFiles().orEmpty().isEmpty()}
  assertEquals(0,f.provider.writes.get());assertTrue(f.provider.deleted.isEmpty());assertEquals(1,f.accesses.last().sources.list().size)
 }}
 @Test fun plaintextOutputNeedsSeparateExplicitConfirmation() {Harness(seed=true).use{f->
  f.show();f.exportDialog();assertEquals(0,f.picker.launches)
  click("Choose explicit plaintext ZIP export…");compose.onNodeWithText("Create unencrypted evidence outside the vault?").assertExists();assertEquals(0,f.picker.launches)
  compose.onAllNodesWithText("Cancel").onLast().performClick();assertEquals(0,f.picker.launches)
  click("Choose explicit plaintext ZIP export…");click("Confirm plaintext export")
  assertEquals("CreateDocument",f.picker.contract);assertEquals("private-gallery-evidence.zip",f.picker.input)
  f.returnFromPicker(f.provider.uri("output"))
  compose.waitUntil(30000){compose.onAllNodesWithText("Explicitly confirmed plaintext ZIP export saved",substring=true).fetchSemanticsNodes().isNotEmpty()}
  assertEquals("PK",f.provider.file("output").inputStream().use{String(it.readNBytes(2))});assertTrue(f.provider.deleted.isEmpty())
 }}
 @Test fun plaintextLatePrimaryTagFailureNeverAcquiresProviderDestination(){Harness(seed=true).use{f->
  f.show();f.exportDialog();click("Choose explicit plaintext ZIP export…");click("Confirm plaintext export")
  val repo=AndroidVaultRepository(f.context,f.key);val item=repo.items().single()
  val payload=File(f.context.filesDir,"vault/payloads/${item.id}.vault")
  assertFalse(ChunkedVaultVideoStore.isChunked(payload))
  java.io.RandomAccessFile(payload,"rw").use{it.seek(it.length()-1);val last=it.readByte();it.seek(it.length()-1);it.writeByte(last.toInt() xor 1)}
  f.returnFromPicker(f.provider.uri("output"))
  compose.waitUntil(45000){compose.onAllNodesWithText("Export could not complete.",substring=true).fetchSemanticsNodes().isNotEmpty()}
  assertEquals(0,f.provider.writes.get());assertEquals(0,f.provider.closes.get());assertFalse(f.provider.file("output").exists())
  assertTrue(payload.isFile);assertTrue(f.provider.deleted.none{it=="source"||it=="archive"})
 }}
 @Test fun cancelBlockedPlaintextSnapshotProviderWriteRevokesWithoutBlockingMain(){Harness(seed=true).use{f->
  f.show();f.exportDialog();click("Choose explicit plaintext ZIP export…");click("Confirm plaintext export")
  f.provider.blockWrites=true;f.returnFromPicker(f.provider.uri("output"))
  compose.awaitEvidenceGate("plaintext snapshot provider write",f.provider.writeEntered,45000,
   failureClass={f.provider.failureClass.get()},diagnostics={f.diagnostics()})
  assertEquals("Provider must remain held before cancellation",1L,f.provider.release.count)
  compose.onNodeWithText("Saving evidence export").assertExists()
  assertEquals("Plaintext output capability must not have completed/closed before cancellation",0,f.provider.cancellations.get())
  assertTrue("Plaintext provider must still be inside its hold",f.provider.writeHolding.get())
  val before=android.os.SystemClock.elapsedRealtime();click("Cancel")
  assertTrue("Main cancellation must not wait for snapshot/provider IO",android.os.SystemClock.elapsedRealtime()-before<2000)
  compose.waitUntil(15000){f.provider.cancellations.get()>0&&f.provider.closes.get()>0&&"output" in f.provider.deleted}
  assertTrue("Cancellation must reach the still-held plaintext writer",f.provider.cancelledDuringWriteHold.get())
  assertFalse(f.owner.sameAuthentication());assertTrue(f.accesses.all{!it.current()})
  compose.waitUntil(15000){File(f.context.noBackupFilesDir,"evidence-open-primary").listFiles().orEmpty().isEmpty()}
  compose.onNodeWithText("Explicitly confirmed plaintext ZIP export saved",substring=true).assertDoesNotExist()
  assertEquals(1,AndroidVaultRepository(f.context,f.key).items().size)
 }}
 @Test fun cancelBlockedProviderWriteClosesAdmissionWithoutBlockingMain()=blockedOutput("Cancel")
 @Test fun lockDuringBlockedProviderWriteRevokesAndRequestsPartialCleanup()=blockedOutput("Lock Vault")
 @Test fun hideDuringBlockedProviderWriteRevokesAndRequestsPartialCleanup()=blockedOutput("Hide Content")
 @Test fun panicDuringBlockedProviderWriteRevokesAndRequestsPartialCleanup()=blockedOutput("Panic Exit")
 private fun blockedOutput(action:String){Harness(seed=true).use{f->
  f.show();f.encryptedPicker().fill(0);f.provider.blockWrites=true;f.returnFromPicker(f.provider.uri("output"))
  compose.awaitEvidenceGate("encrypted provider write",f.provider.writeEntered,15000,
   failureClass={f.provider.failureClass.get()},diagnostics={f.diagnostics()})
  assertEquals("Provider must remain held before retirement",1L,f.provider.release.count)
  if(action!="Cancel")compose.onAllNodesWithContentDescription("Evidence security controls").onLast().performClick()
  compose.onNodeWithText("Saving evidence export").assertExists()
  assertEquals("Encrypted output capability must not have completed/closed before retirement",0,f.provider.cancellations.get())
  assertTrue("Encrypted provider must still be inside its hold",f.provider.writeHolding.get())
  val before=android.os.SystemClock.elapsedRealtime();click(action)
  assertTrue("Main cancellation must not wait for provider IO",android.os.SystemClock.elapsedRealtime()-before<2000)
  compose.waitUntil(15000){f.provider.cancellations.get()>0&&f.provider.closes.get()>0&&"output" in f.provider.deleted}
  assertTrue("Retirement must cancel the still-held encrypted writer",f.provider.cancelledDuringWriteHold.get())
  assertFalse(f.owner.sameAuthentication());assertTrue(f.accesses.all{!it.current()});assertTrue(f.provider.deleted.none{it=="source"||it=="archive"})
  if(action!="Cancel")assertEquals(listOf(action),f.security.toList())
  compose.onNodeWithText("Password-encrypted .pgevidence export saved.",substring=true).assertDoesNotExist()
 }}
 @Test fun permissionReturnUsesFreshControllerAndRequiresNewPreviewWithoutAutoConnecting()=permissionReturn(false)
 @Test fun permissionReturnAfterReauthenticationCannotReopenAiOrStartTransport()=permissionReturn(true)
 private fun permissionReturn(stale:Boolean){Harness(seed=true).use{f->
  f.show();click("Timeline");click("Picker incident179");click("AI analysis");click("Set up Android VPN / isolation permission")
  assertEquals("StartActivityForResult",f.picker.contract);assertFalse(f.accesses.first().current());assertEquals(0,f.routeCreations.get())
  compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
  if(stale)f.epoch.incrementAndGet()
  instrumentation.runOnMainSync{f.picker.returnPermission(true)}
  assertEquals(1,f.accesses.size)
  compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
  if(stale){compose.waitUntil(15000){f.dismissals.get()>0};compose.onNodeWithText("Optional AI analysis").assertDoesNotExist();assertEquals(1,f.accesses.size)}
  else{compose.waitUntil(15000){f.accesses.size==2&&compose.onAllNodesWithText("Prepare exact upload preview").fetchSemanticsNodes().isNotEmpty()};assertTrue(f.accesses.last().current());compose.onNodeWithText("Review before sending").assertDoesNotExist()}
  assertEquals(0,f.routeCreations.get());assertEquals(0,f.provider.reads.get());assertEquals(0,f.provider.writes.get())
 }}
 @Test fun archiveReexportFreshPasswordAndSeparateConfirmationProducePlaintextOnlyAtDestination() {Harness(seed=true).use{f->
  f.show();f.openArchive();f.waitReport();val original=f.provider.file("archive").readBytes()
  try {
   click("Export readable plaintext ZIP…");click("Confirm plaintext re-export");f.returnFromPicker(f.provider.uri("output"))
   compose.onNodeWithContentDescription("Authenticated evidence PDF report").assertDoesNotExist();assertEquals(0,f.provider.writes.get())
   assertEmptyArchivePassword();f.authenticate()
   compose.waitUntil(45000){compose.onAllNodesWithText("Confirm plaintext re-export").fetchSemanticsNodes().isNotEmpty()}
   assertEquals(0,f.provider.writes.get());click("Confirm plaintext re-export")
   compose.waitUntil(30000){compose.onAllNodesWithText("Explicitly confirmed plaintext archive ZIP saved.").fetchSemanticsNodes().isNotEmpty()}
   assertEquals("PK",f.provider.file("output").inputStream().use{String(it.readNBytes(2))});assertArrayEquals(original,f.provider.file("archive").readBytes())
   assertEquals(1,f.provider.writes.get());assertTrue(f.provider.deleted.none{it=="archive"})
  }finally{original.fill(0)}
 }}
 @Test fun lockDuringBorrowedNativeRenderRejectsAndRecyclesUnpublishedBitmap()=borrowedNativeRender("Lock Vault")
 @Test fun hideDuringBorrowedNativeRenderRejectsAndRecyclesUnpublishedBitmap()=borrowedNativeRender("Hide Content")
 @Test fun panicDuringBorrowedNativeRenderRejectsAndRecyclesUnpublishedBitmap()=borrowedNativeRender("Panic Exit")
 private fun borrowedNativeRender(action:String){Harness(seed=true).use{f->
  lateinit var controller:EvidenceController
  instrumentation.runOnMainSync{controller=checkNotNull(f.owner.newController(f.context))}
  compose.waitUntil(15000){controller.state.value.catalog!=null&&!controller.state.value.busy}
  f.provider.file("archive").writeBytes(f.archiveBytes())
  val entered=CountDownLatch(1);val release=CountDownLatch(1);val nativeHolding=java.util.concurrent.atomic.AtomicBoolean();val renderCompleted=java.util.concurrent.atomic.AtomicBoolean();val renderPhase=java.util.concurrent.atomic.AtomicReference("not called");val renderFailure=java.util.concurrent.atomic.AtomicReference<String?>(null);val rendered=java.util.concurrent.atomic.AtomicReference<android.graphics.Bitmap?>(null)
  var visible by mutableStateOf(true)
  try {
   compose.setContent{CompositionLocalProvider(LocalContext provides f.context,LocalEvidenceSecurityActions provides EvidenceSecurityActions(f.owner::lockVault,f.owner::panicExit,f.owner::hideContent)){
    PrivateGalleryTheme(AppTheme.DARK){if(visible)EvidenceArchiveDialog(controller,f.provider.uri("archive"),null,null,
     renderReport={context,bytes,index,current->
      // Run the real proxy-FD/PdfRenderer first, then hold its borrowed return boundary.
      // Retirement must not wipe the borrowed report or publish this late native bitmap.
      try{
       renderPhase.set("native render")
       val result=try{VaultPdfPreview.page(context,bytes,index,current)}catch(failure:Throwable){renderFailure.set(failure.javaClass.simpleName);throw failure}
       rendered.set(result.first);renderPhase.set("borrowed return");nativeHolding.set(true);entered.countDown()
       try{check(release.await(15,TimeUnit.SECONDS));result}catch(failure:Throwable){renderFailure.set(failure.javaClass.simpleName);result.first.recycle();throw failure}
       finally{nativeHolding.set(false)}
      }finally{renderCompleted.set(true)}
     },onPlaintextRequest={fail("No re-export consent")},onClose={visible=false})}
   }}
   f.authenticate()
   compose.awaitEvidenceGate("borrowed native report return",entered,30000,failureClass={renderFailure.get()},
    diagnostics={"${f.diagnostics()} renderPhase=${renderPhase.get()} authenticateRejected=${compose.onAllNodesWithText("No report was published.",substring=true).fetchSemanticsNodes().isNotEmpty()} renderRejected=${compose.onAllNodesWithText("could not be rendered",substring=true).fetchSemanticsNodes().isNotEmpty()}"})
   assertEquals("Native report must remain borrowed before retirement",1L,release.count)
   assertFalse(rendered.get()!!.isRecycled)
   compose.onAllNodesWithContentDescription("Evidence security controls").onLast().performClick()
   assertTrue("Native callback must still hold its borrowed return",nativeHolding.get());assertFalse(renderCompleted.get())
   timedRetirementClick(action){nativeHolding.get()&&!renderCompleted.get()&&release.count==1L}
   assertFalse(f.owner.sameAuthentication());compose.onNodeWithContentDescription("Authenticated evidence PDF report").assertDoesNotExist()
   assertTrue("Native callback must remain held through retirement",nativeHolding.get());assertFalse(renderCompleted.get());assertNull(renderFailure.get())
   release.countDown();compose.waitUntil(15000){rendered.get()?.isRecycled==true}
   compose.waitUntil(15000){File(f.context.noBackupFilesDir,"evidence-open-primary").listFiles().orEmpty().isEmpty()}
   assertTrue(f.provider.file("archive").isFile);assertTrue(f.provider.deleted.isEmpty())
  }finally{release.countDown();instrumentation.runOnMainSync{controller.close()}}
 }}
 @Test fun lockClearsAuthenticatedNativeReportViewAndCipherStage()=activeReport("Lock Vault")
 @Test fun hideClearsAuthenticatedNativeReportViewAndCipherStage()=activeReport("Hide Content")
 @Test fun panicClearsAuthenticatedNativeReportViewAndCipherStage()=activeReport("Panic Exit")
 private fun activeReport(action:String){Harness(seed=true).use{f->
  f.show();f.openArchive();f.waitReport()
  var flags=0
  instrumentation.runOnMainSync{flags=compose.activity.window.attributes.flags}
  assertTrue("Full-page authenticated report must use a secure Activity window",(flags and android.view.WindowManager.LayoutParams.FLAG_SECURE)!=0)
  compose.onAllNodesWithContentDescription("Evidence security controls").onLast().performClick();click(action)
  compose.waitUntil(15000){!f.owner.sameAuthentication()&&compose.onAllNodesWithContentDescription("Authenticated evidence PDF report").fetchSemanticsNodes().isEmpty()}
  compose.waitUntil(15000){File(f.context.noBackupFilesDir,"evidence-open-primary").listFiles().orEmpty().isEmpty()}
  assertTrue(f.provider.file("archive").isFile);assertTrue(f.provider.deleted.isEmpty())
 }}
 @Test fun archiveReexportRequiresPasswordAgainAndChangedCiphertextNeverPublishesReport() {Harness(seed=true).use{f->
  f.show();f.openArchive();f.waitReport()
  click("Export readable plaintext ZIP…");click("Confirm plaintext re-export")
  assertEquals("CreateDocument",f.picker.contract)
  // Re-encryption of the identical catalogue is still a different ciphertext and is rejected.
  val freshAccess=EvidenceAccess.primary(f.context,f.key,{f.key},{true},{f.key.copyOf()},Any())
  try {val c=freshAccess.store.read();ByteArrayOutputStream().use{output->EvidenceArchive.write(EvidenceExportPlan(c,c.incidents().map{it.id()},emptyList(),EvidenceEgress.digest(c),false),freshAccess.reader(),PASSWORD.toCharArray(),output);f.provider.file("archive").writeBytes(output.toByteArray())}}finally{freshAccess.close()}
  f.returnFromPicker(f.provider.uri("output"))
  compose.onNodeWithContentDescription("Authenticated evidence PDF report").assertDoesNotExist();assertEmptyArchivePassword()
  assertEquals(0,f.provider.writes.get());f.authenticate()
  compose.waitUntil(45000){compose.onAllNodesWithText("No report was published.",substring=true).fetchSemanticsNodes().isNotEmpty()}
  compose.onNodeWithContentDescription("Authenticated evidence PDF report").assertDoesNotExist();assertEquals(0,f.provider.writes.get());assertTrue(f.provider.file("archive").isFile)
 }}
 @Test fun archiveReexportRejectsSameDocumentAliasBeforeTruncateAndNeverDeletesIncomingArchive()=protectedDestination("tree")
 @Test fun archiveReexportRejectsExactIncomingUriBeforeTruncateAndCleanup()=protectedDestination("same")
 @Test fun archiveReexportFailsClosedWhenProviderIdentityCannotBeEstablished()=protectedDestination("unknown")
 private fun protectedDestination(kind:String){Harness(seed=true).use{f->
  f.show();f.openArchive();f.waitReport();val original=f.provider.file("archive").readBytes()
  try {
   click("Export readable plaintext ZIP…");click("Confirm plaintext re-export")
   val destination=when(kind){"tree"->f.provider.uri("archive-alias");"same"->f.provider.uri("archive");else->Uri.parse("content://evidence179.fixture/opaque/output")}
   f.returnFromPicker(destination);f.authenticate()
   compose.waitUntil(45000){compose.onAllNodesWithText("Confirm plaintext re-export").fetchSemanticsNodes().isNotEmpty()}
   click("Confirm plaintext re-export")
   compose.waitUntil(15000){compose.onAllNodesWithText("Plaintext copy failed.",substring=true).fetchSemanticsNodes().isNotEmpty()}
   assertEquals(0,f.provider.writes.get());assertArrayEquals(original,f.provider.file("archive").readBytes())
   compose.onAllNodesWithContentDescription("Evidence security controls").onLast().performClick();click("Lock Vault")
   compose.waitUntil(15000){!f.owner.sameAuthentication()}
   instrumentation.waitForIdleSync();assertTrue(f.provider.deleted.isEmpty());assertArrayEquals(original,f.provider.file("archive").readBytes())
  }finally{original.fill(0)}
 }}
 @Test fun wrongOriginatingOwnerIsRejectedBeforeArchiveReportPublication() {Harness(seed=true).use{f->
  f.show();val source=f.accesses.last();val c=source.store.read();val foreign=EvidenceCatalog(EvidenceCatalog.Owner.HIDDEN,c.revision(),c.evidence(),c.incidents(),c.audit(),c.analyses(),c.rejectedSuggestions())
  val delegate=source.reader();val reader=object:EvidenceSourceReader{
   override val owner=EvidenceCatalog.Owner.HIDDEN
   override fun current()=delegate.current()
   override fun inspect(sourceId:String)=delegate.inspect(sourceId)
   override fun <T> readVerified(sourceId:String,consume:(EvidenceOriginal,java.io.InputStream)->T)=delegate.readVerified(sourceId,consume)
  }
  ByteArrayOutputStream().use{output->EvidenceArchive.write(EvidenceExportPlan(foreign,foreign.incidents().map{it.id()},emptyList(),EvidenceEgress.digest(foreign),false),reader,PASSWORD.toCharArray(),output);f.provider.file("archive").writeBytes(output.toByteArray())}
  click("Open encrypted export");f.returnFromPicker(f.provider.uri("archive"));f.authenticate()
  compose.waitUntil(45000){compose.onAllNodesWithText("No report was published.",substring=true).fetchSemanticsNodes().isNotEmpty()}
  compose.onNodeWithContentDescription("Authenticated evidence PDF report").assertDoesNotExist();assertEquals(0,f.provider.writes.get());assertTrue(f.provider.file("archive").isFile)
 }}
 @Test fun lockWhileArchiveProviderReadIsActiveCancelsAndPreventsReportPublication()=blockedArchive("Lock Vault")
 @Test fun hideWhileArchiveProviderReadIsActiveCancelsAndPreventsReportPublication()=blockedArchive("Hide Content")
 @Test fun panicWhileArchiveProviderReadIsActiveCancelsAndPreventsReportPublication()=blockedArchive("Panic Exit")
 private fun blockedArchive(action:String){Harness(seed=true).use{f->
  f.show();f.provider.file("archive").writeBytes(f.archiveBytes());f.provider.blockReads=true
  click("Open encrypted export");f.returnFromPicker(f.provider.uri("archive"));f.authenticate()
  assertTrue(f.provider.readEntered.await(15,TimeUnit.SECONDS))
  compose.onAllNodesWithContentDescription("Evidence security controls").onLast().performClick()
  assertEquals("Provider remains held before retirement",1L,f.provider.release.count)
  timedRetirementClick(action){f.provider.readHolding.get()&&f.provider.release.count==1L}
  compose.waitUntil(15000){f.provider.cancellations.get()>0&&f.provider.closes.get()>0}
  assertTrue("Retirement must cancel the still-held archive reader",f.provider.cancelledDuringReadHold.get())
  compose.onNodeWithContentDescription("Authenticated evidence PDF report").assertDoesNotExist();assertTrue(f.provider.file("archive").isFile);assertTrue(f.provider.deleted.isEmpty());assertFalse(f.owner.sameAuthentication())
 }}
 companion object{private const val PASSWORD="synthetic179 archive password"}
}
