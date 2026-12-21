package uk.co.traynor.privategallery.ui

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.hidden.*
import uk.co.traynor.privategallery.core.security.PinVaultKeyStore
import uk.co.traynor.privategallery.core.vault.*

class PrimaryCopyDialogTest {
    val compose=createAndroidComposeRule<ComponentActivity>()
    private val viewport=BrowserViewportRule {name->if(name=="sourceChoiceFreshPinSelectionCopyAndReturnStayInHidden")392 to 840 else null}
    @get:Rule val rules:org.junit.rules.TestRule=org.junit.rules.RuleChain.outerRule(viewport).around(compose)
    @Test fun deviceSourceUsesFullGalleryWithoutLockingHiddenWhenHostProvidesIt() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val hidden=HiddenSession(android.os.SystemClock::elapsedRealtime)
        hidden.complete(hidden.beginAuthentication(),ByteArray(32){5})
        val root=File(base.noBackupFilesDir,"gallery-route-${UUID.randomUUID()}").apply {mkdirs()}
        val isolated=object:ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
        }
        var opened=false
        compose.setContent {MaterialTheme {HiddenVaultDialog(isolated,externalSession=hidden,
            onBrowseDeviceGallery={opened=true},onDismiss={})}}
        try {
            compose.onNodeWithText("Add media").performClick()
            compose.runOnIdle {assertTrue(opened);assertTrue(hidden.isUnlocked)}
        } finally {compose.runOnIdle {hidden.lock()};root.deleteRecursively()}
    }
    @Test fun galleryProvidesPrimaryAccessWhileShowingDeviceMedia() {
        var requested=false
        compose.setContent { MaterialTheme {
            uk.co.traynor.privategallery.GalleryHome(false, {},
                { kotlinx.coroutines.flow.flowOf(androidx.paging.PagingData.empty()) }, {emptyList()},
                {_,done ->done(null)}, {_,_ ->}, {_,_ ->}, {_,_ ->},
                hiddenDestination=true,onBrowsePrimary={requested=true})
        } }
        compose.onNodeWithText("Device Gallery · Copy to Hidden").assertIsDisplayed()
        compose.onNodeWithText("Primary Space").performClick()
        compose.runOnIdle {assertTrue(requested)}
        compose.onNodeWithText("Allow Gallery access").assertIsDisplayed()
    }
    @Test fun sourceChoiceFreshPinSelectionCopyAndReturnStayInHidden() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val id=UUID.randomUUID().toString()
        val root=File(base.noBackupFilesDir,"primary-copy-ui-$id").apply {mkdirs()}
        val prefs=mutableSetOf<String>()
        val context=object:ContextWrapper(base) {
            override fun getFilesDir()=File(root,"primary").apply {mkdirs()}
            override fun getNoBackupFilesDir()=File(root,"hidden").apply {mkdirs()}
            override fun getPackageName()="${base.packageName}.copyui.$id"
            override fun getSharedPreferences(name:String,mode:Int):android.content.SharedPreferences {
                val n="copy-ui-$id-$name";prefs+=n;return base.getSharedPreferences(n,mode)
            }
        }
        val primaryKey=PinVaultKeyStore(context).create("123456".toCharArray())
        val hidden=HiddenSession(android.os.SystemClock::elapsedRealtime)
        hidden.complete(hidden.beginAuthentication(),ByteArray(32){7})
        val shown=mutableStateOf(true)
        try {
            val primary=AndroidVaultRepository(context,primaryKey)
            val bytes=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).let {b ->
                try {ByteArrayOutputStream().use {b.compress(Bitmap.CompressFormat.PNG,100,it);it.toByteArray()}} finally {b.recycle()}
            }
            primary.importVerified(VaultImportSource("copy-photo.png","image/png",{ByteArrayInputStream(bytes)}));bytes.fill(0)
            compose.setContent {
                val density=androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density,1.6f)) {
                    PrivateGalleryTheme(uk.co.traynor.privategallery.core.ui.AppTheme.DARK) {if(shown.value) HiddenVaultDialog(context,externalSession=hidden,
                        createPrimaryCopy={PrimaryCopyAccess(context,it)},onDismiss={shown.value=false})}
                }
            }
            compose.onNodeWithContentDescription("Hidden Space menu").performClick()
            compose.onNodeWithText("Copy from Primary Space").performScrollTo().performClick()
            compose.onNodeWithText("Enter passcode").assertIsDisplayed()
            compose.onNodeWithText("copy-photo.png").assertDoesNotExist()
            repeat(6) { compose.onNodeWithText("9").performScrollTo().performClick() }
            compose.onNodeWithText("Continue").performScrollTo().performClick()
            compose.waitUntil(30_000){compose.onAllNodesWithText("Primary authentication failed.",substring=true).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("copy-photo.png").assertDoesNotExist()
            "123456".forEach { compose.onNodeWithText(it.toString()).performScrollTo().performClick() }
            compose.onNodeWithText("Continue").performScrollTo().performClick()
            compose.waitUntil(30_000){compose.onAllNodesWithText("copy-photo.png").fetchSemanticsNodes().isNotEmpty()}
            listOf("Select all","Deselect all","Transfer history","Cancel").forEach {compose.onNodeWithText(it).assertIsDisplayed()}
            compose.onNodeWithText("copy-photo.png").performClick()
            compose.onNodeWithText("Copy to Hidden (1)").performClick()
            try {
                compose.waitUntil(30_000){compose.onAllNodesWithText("Verified 1 of 1",substring=true).fetchSemanticsNodes().isNotEmpty()}
            } catch (failure: Throwable) {
                // Synthetic fixture only: retain the actual terminal UI before teardown.
                compose.onAllNodes(isRoot(), useUnmergedTree = true).printToLog("PrimaryCopyFailure")
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
                    ?: File(instrumentation.targetContext.externalMediaDirs.first(), "additional_test_output").absolutePath
                val folder = File(output, "primary-copy-diagnostics").apply { mkdirs() }
                androidx.test.core.app.takeScreenshot().let { bitmap ->
                    try { File(folder, "completion-failure.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                    finally { bitmap.recycle() }
                }
                throw failure
            }
            compose.onNodeWithContentDescription("copy-photo.png").assertIsDisplayed()
            assertEquals(1,primary.items().size);assertEquals(1,HiddenRepository(context,hidden).items().size)
        } finally {
            compose.runOnIdle {shown.value=false}
            hidden.lock();primaryKey.fill(0);root.deleteRecursively()
            prefs.forEach {base.getSharedPreferences(it,Context.MODE_PRIVATE).edit().clear().commit()}
        }
    }
    @Test fun hiddenSourcePickerMoveRequiresConfirmationAndFreshAuthorityThenVerifiesDestination() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val id=UUID.randomUUID().toString()
        val root=File(base.noBackupFilesDir,"primary-move-ui-$id").apply{mkdirs()}
        val prefs=mutableSetOf<String>()
        val context=object:ContextWrapper(base){
            override fun getFilesDir()=File(root,"primary").apply{mkdirs()}
            override fun getNoBackupFilesDir()=File(root,"hidden").apply{mkdirs()}
            override fun getPackageName()="${base.packageName}.moveui.$id"
            override fun getSharedPreferences(name:String,mode:Int):android.content.SharedPreferences{
                val n="move-ui-$id-$name";prefs+=n;return base.getSharedPreferences(n,mode)
            }
        }
        val key=PinVaultKeyStore(context).create("123456".toCharArray())
        val hidden=HiddenSession(android.os.SystemClock::elapsedRealtime)
        hidden.complete(hidden.beginAuthentication(),ByteArray(32){61})
        val bytes=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).let{b->
            try{ByteArrayOutputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it);it.toByteArray()}}finally{b.recycle()}
        }
        val primary=AndroidVaultRepository(context,key)
        val original=(primary.importVerified(VaultImportSource("move-photo.png","image/png",{ByteArrayInputStream(bytes)})) as ImportResult.Imported).item
        val current=mutableStateOf<PrimaryCopyAccess?>(PrimaryCopyAccess(context,hidden))
        var terminal=""
        try{
            compose.setContent{MaterialTheme{current.value?.let{access->PrimaryCopyDialog(access,
                onClose={if(current.value===access)current.value=null},
                onComplete={if(current.value===access){terminal=it;current.value=null}})}}}
            fun authenticate(){
                compose.onNodeWithText("move-photo.png").assertDoesNotExist()
                "123456".forEach{compose.onNodeWithText(it.toString()).performScrollTo().performClick()}
                compose.onNodeWithText("Continue").performScrollTo().performClick()
                compose.waitUntil(30_000){compose.onAllNodesWithText("move-photo.png").fetchSemanticsNodes().isNotEmpty()}
                compose.onNodeWithText("move-photo.png").performClick()
            }
            authenticate()
            compose.onNodeWithText("Move to Hidden (1)").performClick()
            compose.onNodeWithText("Cancel move").performClick()
            assertEquals(listOf(original.id),primary.items().map{it.id});assertTrue(HiddenRepository(context,hidden).items().isEmpty())
            compose.onNodeWithText("Move to Hidden (1)").performClick()
            compose.onNodeWithText("Verify and move").assertIsDisplayed()
            compose.runOnIdle{hidden.lock()}
            compose.waitUntil(30_000){current.value==null}
            assertEquals("",terminal);assertEquals(listOf(original.id),primary.items().map{it.id})
            compose.runOnIdle{
                assertTrue(hidden.complete(hidden.beginAuthentication(),ByteArray(32){61}))
                current.value=PrimaryCopyAccess(context,hidden)
            }
            authenticate()
            compose.onNodeWithText("Move to Hidden (1)").performClick()
            compose.onNodeWithText("Verify and move").performClick()
            compose.waitUntil(30_000){current.value==null&&terminal.isNotEmpty()}
            assertTrue(terminal.contains("1/1 verified Hidden copies"));assertTrue(terminal.contains("1 moved to Primary Recently Deleted"))
            assertTrue(primary.items().isEmpty());assertEquals(original.id,primary.recentlyDeleted().single().id)
            val target=HiddenRepository(context,hidden);val copy=target.items().single();target.verify(copy.id)
            val restored=target.read(copy.id);try{assertArrayEquals(bytes,restored)}finally{restored.fill(0)};assertNotEquals(original.id,copy.id)
        }finally{
            compose.runOnIdle{current.value?.close();current.value=null}
            hidden.lock();bytes.fill(0);key.fill(0);root.deleteRecursively()
            prefs.forEach{base.getSharedPreferences(it,Context.MODE_PRIVATE).edit().clear().commit()}
        }
    }
}
