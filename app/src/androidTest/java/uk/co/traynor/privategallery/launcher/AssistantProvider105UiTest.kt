package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.ReleaseScreenshots62
import uk.co.traynor.privategallery.core.brain.*
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.intelligence.IntelligenceCloud
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme

class AssistantProvider105UiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectsGatewayChecksStatusWithoutSendingAndReturnsToLocalOnly() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertTrue(context.packageName.endsWith(".hiddenprototype"))
        val selection = AssistantProviderSelection(context)
        val previous = selection.current()
        val gateway = NovaBrainConnectionStore(context, AssistantProvider.OPENAI_GATEWAY)
        val saved = gateway.readRecord()
        val fixture = NovaBrainConfiguration(
            "https://provider-review.example", "synthetic-gateway-review-token-".repeat(2),
        )
        val reads = AtomicInteger()
        val healthProbes = AtomicInteger()
        val client = IntelligenceCloud(get = { config ->
            assertEquals(fixture, config)
            reads.incrementAndGet()
            BrainResponse(200, """{
                "status":"authenticated","model":"gpt-6-luna","analysis_enabled":false,
                "assistant_available":true,
                "cloud_teacher":{"manual_only":true,"automatic_uploads":false,"automatic_analysis_enabled":false},
                "budget":null
            }""".toByteArray())
        }, post = { _, _, _ -> error("Provider status must never submit a paid request") },
            gatewayHealth = { origin ->
                assertEquals(fixture.origin, origin)
                assertEquals(0, reads.get())
                healthProbes.incrementAndGet()
                BrainResponse(200, """{"status":"ok","service":"nova-openai-gateway"}""".toByteArray())
            },
        )
        try {
            selection.select(AssistantProvider.NOVA_BRAIN)
            gateway.save(fixture)
            compose.setContent {
                PrivateGalleryTheme(AppTheme.DARK, useSystemAppearanceMode = false) {
                    Column(Modifier.fillMaxSize().testTag("provider-review").verticalScroll(rememberScrollState())) {
                        NovaBrainConnectionSettings(assistant = client)
                    }
                }
            }
            compose.onNodeWithTag("ai-provider-openai_gateway").performClick().assertIsSelected()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("HTTPS gateway configured").fetchSemanticsNodes().size == 1 }
            compose.onNodeWithText("Test connection").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Paid cloud analysis is disabled on the gateway.").fetchSemanticsNodes().size == 1 }
            compose.onNodeWithText("Paid cloud analysis is disabled on the gateway.").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(fixture.token).assertDoesNotExist()
            ReleaseScreenshots62.assertHeadingContrast(compose.onNodeWithTag("nova-ai-title-area").performScrollTo())
            screenshot("ai-provider-gateway-status")
            compose.onNodeWithTag("ai-provider-local_only").performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithText("Test connection").assertDoesNotExist()
            compose.onNodeWithTag("nova-assistant-status").assertDoesNotExist()
            assertEquals(AssistantProvider.LOCAL_ONLY, selection.current())
            assertEquals(1, reads.get())
            assertEquals(1, healthProbes.get())
            screenshot("ai-provider-local-only")
        } finally {
            if (saved == null) gateway.clear() else {
                gateway.save(saved.configuration)
                saved.lastAuthenticated?.let {
                    gateway.rememberAuthenticated(
                        saved.configuration,
                        BrainConnectionStatus(BrainConnectionPhase.CONNECTED, staging = it.staging, analysisEnabledOnServer = it.analysisEnabled),
                        it.at,
                    )
                }
            }
            selection.select(previous)
        }
    }

    @Test fun reviewOverviewSeparatesUnavailableFromExplicitDeny() {
        compose.setContent {
            PrivateGalleryTheme(AppTheme.DARK, useSystemAppearanceMode = false) {
                ManualAssistantAccessOverviewPanel(
                    ManualAssistantAccessOverview(AssistantProvider.LOCAL_ONLY,
                        ManualAssistantAccessPolicy.Presentation.DENIED,
                        ManualAssistantAccessPolicy.Presentation.UNAVAILABLE_BLOCKED),
                )
            }
        }
        compose.onNodeWithTag("manual-assistant-overview-nova-brain")
            .assertTextEquals("Nova Brain Server · Don’t allow")
        compose.onNodeWithTag("manual-assistant-overview-openai-gateway")
            .assertTextEquals("OpenAI API gateway · Unavailable · blocked")
        compose.onNodeWithText("Test connection").assertDoesNotExist()
    }

    private fun screenshot(name: String) {
        if (InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true") {
            ReleaseScreenshots62.capture(compose.onNodeWithTag("provider-review"), name)
        }
    }
}
