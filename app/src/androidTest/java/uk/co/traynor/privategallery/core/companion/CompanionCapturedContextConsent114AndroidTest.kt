package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Mode
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Status

/** Encrypted device-store test, using isolated fixture paths, no real capture or provider calls. */
@RunWith(AndroidJUnit4::class)
class CompanionCapturedContextConsent114AndroidTest {
    @Test fun failedLocalAccessWriteIsNotReportedAsDurableAndCanBeRetried() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val name = "companion-local114-fixture-" + UUID.randomUUID()
        val real = app.getSharedPreferences(name, Context.MODE_PRIVATE)
        var fail = false
        val guarded = object : SharedPreferences by real {
            override fun edit(): SharedPreferences.Editor {
                val editor = real.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
                        editor.putBoolean(key, value); return this
                    }
                    override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
                        editor.putLong(key, value); return this
                    }
                    override fun commit(): Boolean = if (fail) false else editor.commit()
                }
            }
        }
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                if (name == "nova_companion_local_access") guarded else app.getSharedPreferences(name, mode)
        }
        val access = CompanionLocalData.Access.LATEST_MESSAGE
        val data = CompanionLocalData(context) { true }
        try {
            assertTrue(data.set(access, true))
            assertTrue(data.enabled(access))
            fail = true
            assertFalse(data.set(access, false))
            assertFalse(data.enabled(access))
            assertTrue(real.getBoolean(access.name, false)) // Last durable value is still the old one.
            fail = false
            assertTrue(data.set(access, false))
            assertFalse(real.getBoolean(access.name, true))
            assertFalse(CompanionLocalData(context) { true }.enabled(access))
        } finally {
            fail = false
            data.set(access, false)
            app.deleteSharedPreferences(name)
        }
    }

    @Test fun durableGrantIsScopedAndChangedAuthorityCannotBeSubstitutedDuringWrite() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val prefix = "companion-consent114-fixture-" + UUID.randomUUID()
        val root = File(app.cacheDir, prefix).also { check(it.mkdir()) }
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                app.getSharedPreferences("$prefix-$name", mode)
        }
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY,
            "7c0f793e-297a-4db3-8fcb-f4dcf820059e", "8ceffa55-0e31-4ca6-b489-e3abc54a5a10")
        val original = "3:31aa0d42-7b4a-4c98-8a22-f09f4e93e120:" + "a".repeat(64)
        val changed = original.replace("f09f4e93e120", "f09f4e93e121")
        val scope = CompanionConsentScope.CAPTURED_CONTEXT
        var authority = original
        fun open() = CompanionCloudConsentStore(context, scope) { authority }
        try {
            val ordinary = CompanionCloudConsentStore(context)
            assertNotNull(ordinary.replace(ordinary.read(), Mode.ALWAYS_ALLOW, choice))
            val captured = open()
            assertEquals(Status.ASK_EVERY_TIME, captured.status(captured.read(), choice))
            val grant = captured.replace(captured.read(), Mode.ALWAYS_ALLOW, choice, original)!!
            // A new store instance is a new reader of the device-only encrypted grant.
            assertEquals(grant, open().read())
            assertEquals(Status.ALWAYS_ALLOW, open().status(open().read(), choice))
            assertTrue(File(root, "ai-provider-${scope.credentialId}.enc").isFile)
            authority = changed
            assertEquals(Status.FRESH_CONSENT_REQUIRED, open().status(open().read(), choice))
            assertNull(open().replace(grant, Mode.ALWAYS_ALLOW, choice, original))
            assertEquals(grant, open().read())
            // Simulate source-policy mutation between the reviewed value and the completed encrypted write.
            var calls = 0
            val racing = CompanionCloudConsentStore(context, scope) {
                if (++calls == 1) changed else original
            }
            assertNull(racing.replace(racing.read(), Mode.ALWAYS_ALLOW, choice, changed))
            assertEquals(Status.UNAVAILABLE, open().status(open().read(), choice))
            val denial = open().replace(open().read(), Mode.REVOKED, choice)!!
            assertEquals(Status.REVOKED, open().status(denial, choice))
            assertEquals(Status.ALWAYS_ALLOW, ordinary.status(ordinary.read(), choice))
        } finally {
            // Clear any process-wide failure fence using an explicit denial in the fixture only.
            val cleanup = open()
            runCatching { cleanup.replace(cleanup.read(), Mode.REVOKED, choice) }
            root.deleteRecursively()
            for (key in CompanionConsentScope.values())
                app.deleteSharedPreferences("$prefix-${key.preferencesName}")
        }
    }
}
