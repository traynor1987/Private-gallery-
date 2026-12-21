package uk.co.traynor.privategallery.novaos2

import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/** Synthetic values only. Never requests provider permission or reads real device records. */
class HealthConnectRead107Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun retiredAuthorityStopsEvenGrantedMetricBeforeProviderLookup() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        var queried = false
        val granted = object : ContextWrapper(app) {
            override fun checkSelfPermission(permission: String): Int = PackageManager.PERMISSION_GRANTED
            override fun getSystemService(name: String): Any? { queried = true; error("Unexpected provider lookup") }
        }
        for (metric in ConnectedMetric.entries) {
            assertEquals(HealthReadResult.Unavailable, readHealthMetric(granted, metric, stillAuthorized = { false }))
            assertFalse(queried)
        }
    }

    @Test fun exactMetricDateAndPermissionRetireSyntheticReceipt() {
        val date = LocalDate.of(2026, 12, 20)
        val zone = ZoneId.of("Europe/London")
        val steps = HealthConnectSelection(ConnectedMetric.STEPS, date, zone)
        val selected = mutableStateOf(steps)
        val receipt = mutableStateOf<HealthConnectReceipt?>(HealthConnectReceipt(steps, HealthReadResult.Available(0)))
        val authorized = mutableStateOf(true)
        val permission = mutableStateOf(true)
        compose.setContent { HealthConnectedReading(selected.value, receipt.value, authorized.value, permission.value) }
        compose.onNodeWithText("Steps: 0 steps · Health Connect").assertIsDisplayed()
        compose.runOnIdle { selected.value = steps.copy(metric = ConnectedMetric.HEART) }
        compose.onNodeWithTag("health-steps-status").assertDoesNotExist()
        compose.runOnIdle { selected.value = steps.copy(date = date.minusDays(1)) }
        compose.onNodeWithTag("health-steps-status").assertDoesNotExist()
        compose.runOnIdle { selected.value = steps; permission.value = false }
        compose.onNodeWithTag("health-steps-status").assertDoesNotExist()
        compose.runOnIdle { permission.value = true; authorized.value = false }
        compose.onNodeWithTag("health-steps-status").assertDoesNotExist()
        compose.runOnIdle { authorized.value = true; receipt.value = null }
        compose.onNodeWithTag("health-steps-status").assertDoesNotExist()
        compose.runOnIdle { receipt.value = HealthConnectReceipt(steps, HealthReadResult.None) }
        compose.onNodeWithText("No readable Health Connect aggregate was returned for this date.").assertIsDisplayed()
    }
}
