package uk.co.traynor.privategallery.launcher

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.BuildConfig

class LauncherReminderWidget107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun staticWidgetDispatchesOnlyAfterExplicitLiveAllowedTap() {
        val live = AtomicBoolean(true)
        val calls = AtomicInteger()
        compose.setContent {
            MaterialTheme { LauncherReminderHomeWidget(live::get) { calls.incrementAndGet() } }
        }
        compose.onNodeWithTag("nova-home-reminder-widget").assertIsDisplayed()
        compose.onNodeWithText("Tasks & reminders").assertExists()
        compose.onNodeWithText("Open private Tasks").assertExists()
        assertEquals(0, calls.get())
        compose.onNodeWithTag("nova-home-reminder-widget").performClick()
        assertEquals(1, calls.get())
        live.set(false)
        compose.onNodeWithTag("nova-home-reminder-widget").performClick()
        assertEquals(1, calls.get())
    }

    @Test fun preferenceIsOptInPersistentAndCannotBeEnabledAfterGateRevocation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixture = context.getSharedPreferences("nova_reminder_home_widget_test_fixture", Context.MODE_PRIVATE)
        fixture.edit().clear().commit()
        fun wrapper() = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = fixture
        }
        try {
            assertFalse(LauncherReminderWidgetPreference.enabled(wrapper()))
            assertFalse(LauncherReminderWidgetPreference.set(wrapper(), true) { false })
            assertFalse(LauncherReminderWidgetPreference.enabled(wrapper()))
            assertEquals(!BuildConfig.NOVAOS_TEST_EDITION, LauncherReminderWidgetPreference.set(wrapper(), true) { true })
            assertEquals(!BuildConfig.NOVAOS_TEST_EDITION, LauncherReminderWidgetPreference.enabled(wrapper()))
            assertTrue(LauncherReminderWidgetPreference.set(wrapper(), false) { false })
            assertFalse(LauncherReminderWidgetPreference.enabled(wrapper()))
            assertEquals(setOf("enabled"), fixture.all.keys)
        } finally {
            fixture.edit().clear().commit()
        }
    }
}
