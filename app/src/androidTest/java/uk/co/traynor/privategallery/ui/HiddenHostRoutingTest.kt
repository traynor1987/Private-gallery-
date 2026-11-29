package uk.co.traynor.privategallery.ui

import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.MainActivity
import uk.co.traynor.privategallery.ProtectedSessionState
import uk.co.traynor.privategallery.Route

class HiddenHostRoutingTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @Test fun authenticatedHiddenTransitionToBrowserKeepsAuthorityAndNeverStartsUnavailableMode() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        val prefs=compose.activity.getSharedPreferences("hidden-browser-v16",android.content.Context.MODE_PRIVATE)
        val previous=prefs.getString("mode",null)
        @Suppress("UNCHECKED_CAST")
        val route=MainActivity::class.java.getDeclaredField("route\$delegate").apply {isAccessible=true}.get(compose.activity) as MutableState<Route>
        try {
            prefs.edit().putString("mode","VPN_TOR").commit()
            compose.runOnIdle {
                state.key=ByteArray(32){9};state.session.unlock();state.hidden.select()
                state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
                route.value=Route.VAULT
            }
            compose.waitForIdle()
            compose.onNodeWithText("Browser").performClick()
            compose.waitUntil(10_000) { compose.activity.hiddenBrowserOwner?.status=="Connection failed" }
            compose.onNodeWithText("Hidden Browser").assertIsDisplayed()
            compose.runOnIdle {
                val browser=checkNotNull(compose.activity.hiddenBrowserOwner)
                assertTrue(state.hidden.session.isUnlocked)
                assertFalse(browser.connected);assertTrue(browser.tabs.isEmpty())
                assertTrue(browser.detail.startsWith("VPN + Tor unavailable"))
            }
            compose.onNodeWithText("Vault").performClick()
            compose.waitForIdle()
            compose.runOnIdle {assertNull(compose.activity.hiddenBrowserOwner);assertTrue(state.hidden.session.isUnlocked)}
            compose.onNodeWithText("Browser").performClick()
            compose.waitUntil(10_000) {compose.activity.hiddenBrowserOwner?.status=="Connection failed"}
            compose.runOnIdle {assertTrue(state.hidden.session.isUnlocked)}
        } finally {
            prefs.edit().apply {if(previous==null)remove("mode") else putString("mode",previous)}.commit()
            compose.runOnIdle {compose.activity.hiddenBrowserOwner?.close();state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock()}
        }
    }
    @Test fun foregroundCreatesFreshBrowserOwnerWithoutRestoringTabs() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        val prefs=compose.activity.getSharedPreferences("hidden-browser-v16",android.content.Context.MODE_PRIVATE)
        val oldMode=prefs.getString("mode",null)
        @Suppress("UNCHECKED_CAST")
        val route=MainActivity::class.java.getDeclaredField("route\$delegate").apply {isAccessible=true}.get(compose.activity) as MutableState<Route>
        try {
            prefs.edit().putString("mode","VPN_TOR").commit()
            compose.runOnIdle {
                state.key=ByteArray(32){9};state.session.unlock();state.hidden.select()
                state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
                route.value=Route.VAULT
            }
            compose.onNodeWithText("Browser").performClick()
            compose.waitUntil(10_000) {compose.activity.hiddenBrowserOwner?.status=="Connection failed"}
            val original=compose.activity.hiddenBrowserOwner
            compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            assertNull(compose.activity.hiddenBrowserOwner)
            compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            compose.waitUntil(10_000) {compose.activity.hiddenBrowserOwner?.status=="Connection failed"}
            compose.runOnIdle {
                assertNotSame(original,compose.activity.hiddenBrowserOwner)
                assertTrue(state.hidden.session.isUnlocked)
                assertTrue(checkNotNull(compose.activity.hiddenBrowserOwner).tabs.isEmpty())
            }
            compose.onNodeWithText("Mode unavailable").assertIsDisplayed()
            compose.onNodeWithText("Browser").assertIsDisplayed()
        } finally {
            prefs.edit().apply {if(oldMode==null)remove("mode") else putString("mode",oldMode)}.commit()
            compose.runOnIdle {compose.activity.hiddenBrowserOwner?.close();state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock()}
        }
    }
    @Test fun actualPrimaryLockRevokesCopyAccessEvenWhenHiddenGraceIsRetained() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        compose.runOnIdle {
            state.key=ByteArray(32){9};state.session.unlock()
            state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
            val factory=MainActivity::class.java.getDeclaredMethod("createPrimaryCopy",uk.co.traynor.privategallery.core.hidden.HiddenSession::class.java).apply {isAccessible=true}
            val access=factory.invoke(compose.activity,state.hidden.session) as uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess
            try {
                assertTrue(access.isActive())
                MainActivity::class.java.getDeclaredMethod("lockPrimary",Boolean::class.javaPrimitiveType).apply {isAccessible=true}.invoke(compose.activity,false)
                assertFalse(access.isActive());assertTrue(state.hidden.session.isUnlocked)
            } finally {access.close();state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock()}
        }
    }
    @Test fun actualActivityStopRevokesCopyAccess() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        lateinit var access:uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess
        compose.runOnIdle {
            state.key=ByteArray(32){9};state.session.unlock()
            state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
            access=MainActivity::class.java.getDeclaredMethod("createPrimaryCopy",uk.co.traynor.privategallery.core.hidden.HiddenSession::class.java).apply {isAccessible=true}.invoke(compose.activity,state.hidden.session) as uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess
        }
        try {
            compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            assertFalse(access.isActive())
            compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            assertFalse(access.isActive())
        } finally {compose.runOnIdle {access.close();state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock()}}
    }
    @Test fun returnToNormalVaultRevokesHiddenOperationsAndReusesIndependentPrimaryAuthority() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        compose.runOnIdle {
            val returnToPrimary=MainActivity::class.java.getDeclaredMethod("returnToPrimaryVault").apply {isAccessible=true}
            @Suppress("UNCHECKED_CAST")
            val route=MainActivity::class.java.getDeclaredField("route\$delegate").apply {isAccessible=true}.get(compose.activity) as MutableState<Route>
            try {
                state.key=ByteArray(32){9};state.session.unlock()
                state.hidden.select();state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
                state.primaryGallery=true
                val op=state.hidden.session.beginOperation()
                try {
                    returnToPrimary.invoke(compose.activity)
                    assertTrue(state.hidden.session.isUnlocked);assertFalse(state.hidden.selected);assertFalse(state.primaryGallery)
                    assertFalse(state.hidden.session.isCurrent(op))
                    assertTrue(state.session.isUnlocked);assertNotNull(state.key)
                    assertEquals(Route.VAULT,route.value)
                } finally {op.close()}
                state.key?.fill(0);state.key=null;state.session.lock()
                state.hidden.select();state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
                returnToPrimary.invoke(compose.activity)
                assertTrue(state.hidden.session.isUnlocked);assertFalse(state.hidden.selected)
                assertEquals(if(uk.co.traynor.privategallery.core.security.PinVaultKeyStore(compose.activity).isConfigured) Route.LOCK else Route.SETUP,route.value)
            } finally {state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock()}
        }
    }
    @Test fun primaryGalleryAuthenticationPreservesHiddenSelectionAndSession() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        compose.runOnIdle {
            try {
                state.key=ByteArray(32){9};state.session.unlock()
                state.hidden.select();state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
                MainActivity::class.java.getDeclaredMethod("selectGallerySource",Boolean::class.javaPrimitiveType).apply {isAccessible=true}.invoke(compose.activity,true)
                assertTrue(state.primaryGallery)
                assertTrue(state.session.isUnlocked);assertNotNull(state.key)
                assertTrue(state.hidden.selected);assertTrue(state.hidden.session.isUnlocked)
                assertFalse(state.hidden.visible)
            } finally {state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock();state.primaryGallery=false;state.afterAuthentication=Route.VAULT}
        }
        compose.onNodeWithContentDescription("Vault menu").assertDoesNotExist()
    }
    @Test fun primaryGalleryBrowseReturnsToSelectedHiddenAndCancellationKeepsPrimaryLocked() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        @Suppress("UNCHECKED_CAST")
        val route=MainActivity::class.java.getDeclaredField("route\$delegate").apply {isAccessible=true}.get(compose.activity) as MutableState<Route>
        try {
            compose.runOnIdle {
                state.hidden.select();state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
                MainActivity::class.java.getDeclaredMethod("selectGallerySource",Boolean::class.javaPrimitiveType).apply {isAccessible=true}.invoke(compose.activity,true)
                val biometric=MainActivity::class.java.getDeclaredField("biometricAttempts").apply {isAccessible=true}.get(compose.activity) as uk.co.traynor.privategallery.core.security.BiometricUnlockAttemptState
                val pendingBiometric=biometric.begin()
                MainActivity::class.java.getDeclaredMethod("cancelGalleryAuthentication").apply {isAccessible=true}.invoke(compose.activity)
                assertFalse(biometric.isCurrent(pendingBiometric))
                assertNull(state.key);assertFalse(state.session.isUnlocked);assertTrue(state.hidden.selected);assertTrue(state.hidden.session.isUnlocked)
                state.hidden.outside();state.primaryGallery=true;state.key=ByteArray(32){9};state.session.unlock();route.value=Route.GALLERY
                state.homeVisible = false
                state.hidden.authenticated = true
                state.homeHiddenAuthentication = state.hidden.session.authentication()
            }
            compose.onNodeWithContentDescription("Vault menu").assertIsDisplayed()
            compose.runOnIdle {assertTrue(state.hidden.selected);assertFalse(state.hidden.visible);route.value=Route.VAULT}
            compose.waitForIdle()
            compose.runOnIdle {assertTrue(state.hidden.selected);assertTrue(state.hidden.visible);assertTrue(state.hidden.session.isUnlocked)}
        } finally {compose.runOnIdle {state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock();state.primaryGallery=false;state.afterAuthentication=Route.VAULT}}
    }

    @Test fun primaryGalleryIsOriginalPhoneGalleryEvenWithStaleSourceSelection() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        try {
            compose.runOnIdle {
                state.key=ByteArray(32){9};state.session.unlock();state.hidden.leave();state.primaryGallery=true
                state.homeVisible = false
                state.homePrimaryAuthentication = state.session.captureAuthenticationEpoch()
                @Suppress("UNCHECKED_CAST")
                val route=MainActivity::class.java.getDeclaredField("route\$delegate").apply {isAccessible=true}.get(compose.activity) as MutableState<Route>
                route.value=Route.GALLERY
            }
            // The header identifies the current space. Only Hidden Gallery exposes source chips.
            val sourceChip = SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected)
            compose.onNode(hasText("Phone Gallery") and sourceChip).assertDoesNotExist()
            compose.onNode(hasText("Primary Space") and sourceChip).assertDoesNotExist()
            compose.runOnIdle { assertFalse(state.hidden.selected); assertTrue(state.primaryGallery) }
            compose.onNodeWithContentDescription("Vault menu").assertDoesNotExist()
            compose.onNodeWithContentDescription("Gallery menu").assertIsDisplayed()
            compose.runOnIdle {assertTrue(state.session.isUnlocked)}
        } finally {compose.runOnIdle {state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock();state.primaryGallery=false}}
    }
    @Test fun hiddenGallerySwitchRequiresPrimaryAuthenticationAndReturnsToPhone() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        @Suppress("UNCHECKED_CAST")
        val route=MainActivity::class.java.getDeclaredField("route\$delegate").apply {isAccessible=true}.get(compose.activity) as MutableState<Route>
        try {
            compose.runOnIdle {
                state.key?.fill(0);state.key=null;state.session.lock();state.hidden.select()
                state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
                state.hidden.outside();state.primaryGallery=false;route.value=Route.GALLERY
                state.homeVisible = false
                state.hidden.authenticated = true
                state.homeHiddenAuthentication = state.hidden.session.authentication()
            }
            compose.onNodeWithText("Phone Gallery").assertIsSelected()
            compose.onNodeWithText("Primary Space").performClick()
            compose.runOnIdle {
                assertFalse(state.session.isUnlocked);assertNull(state.key)
                assertTrue(state.hidden.selected);assertTrue(state.hidden.session.isUnlocked)
                state.key=ByteArray(32){9};state.session.unlock();route.value=Route.GALLERY
            }
            compose.onNodeWithText("Primary Space").assertIsSelected()
            compose.onNodeWithContentDescription("Vault menu").assertIsDisplayed()
            compose.onNodeWithText("Phone Gallery").performClick()
            compose.onNodeWithContentDescription("Vault menu").assertDoesNotExist()
            compose.onNodeWithContentDescription("Gallery menu").assertIsDisplayed()
            compose.runOnIdle {assertTrue(state.hidden.selected);assertTrue(state.hidden.session.isUnlocked)}
        } finally {compose.runOnIdle {state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock();state.primaryGallery=false;state.afterAuthentication=Route.VAULT}}
    }
    @Test fun primaryEditorAuthorityCannotSurviveNavigationOrHiddenSelection() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        compose.runOnIdle {
            @Suppress("UNCHECKED_CAST")
            val route=MainActivity::class.java.getDeclaredField("route\$delegate").apply {isAccessible=true}.get(compose.activity) as MutableState<Route>
            @Suppress("UNCHECKED_CAST")
            fun capture()=MainActivity::class.java.getDeclaredMethod("capturePrimaryEditorAuthority").apply {isAccessible=true}.invoke(compose.activity) as ()->Boolean
            try {
                state.key=ByteArray(32){9};state.session.unlock();state.hidden.leave();route.value=Route.VAULT
                val original=capture();assertTrue(original())
                MainActivity::class.java.getDeclaredMethod("openNonBrowser",Route::class.java).apply {isAccessible=true}.invoke(compose.activity,Route.GALLERY)
                assertFalse(original())
                val browse=capture();assertTrue(browse())
                state.hidden.select();assertFalse(browse())
            } finally {state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock()}
        }
    }
    @Test fun restoredVaultRouteInHiddenModeNeverComposesPrimaryVault() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        try {
            compose.runOnIdle {
                state.key=ByteArray(32){9};state.session.unlock()
                state.hidden.selected=true;state.hidden.visible=false
                @Suppress("UNCHECKED_CAST")
                val route=MainActivity::class.java.getDeclaredField("route\$delegate").apply {isAccessible=true}.get(compose.activity) as MutableState<Route>
                route.value=Route.VAULT
            }
            compose.waitUntil(10_000){compose.onAllNodesWithText("Hidden PIN").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithContentDescription("Vault menu").assertDoesNotExist()
            compose.runOnIdle {assertTrue(state.hidden.visible);assertFalse(state.hidden.session.isUnlocked)}
        } finally {compose.runOnIdle {state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock()}}
    }
    @Test fun explicitPrimaryLockImmediatelyRevokesIndependentHiddenSession() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        compose.runOnIdle {
            state.hidden.select()
            state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
            val op=state.hidden.session.beginOperation()
            try {
                MainActivity::class.java.getDeclaredMethod("lock").apply {isAccessible=true}.invoke(compose.activity)
                assertFalse(state.hidden.session.isUnlocked)
                assertFalse(state.hidden.session.isCurrent(op))
            } finally {op.close();state.hidden.leave()}
        }
    }
    @Test fun automaticPrimaryTimeoutDoesNotOverrideHiddenPolicyButExplicitLockDoes() {
        val state=ViewModelProvider(compose.activity)[ProtectedSessionState::class.java]
        try {
            compose.runOnIdle {
                state.key=ByteArray(32){9};state.session.unlock()
                @Suppress("UNCHECKED_CAST")
                val route=MainActivity::class.java.getDeclaredField("route\$delegate").apply {isAccessible=true}.get(compose.activity) as MutableState<Route>
                route.value=Route.GALLERY
                state.hidden.select()
                state.hidden.session.complete(state.hidden.session.beginAuthentication(),ByteArray(32){7})
            }
            compose.waitForIdle()
            compose.runOnIdle {MainActivity::class.java.getDeclaredMethod("lockPrimary",Boolean::class.javaPrimitiveType).apply {isAccessible=true}.invoke(compose.activity,false)}
            compose.waitForIdle() // Include visibility effects; a synchronous-only assertion misses accidental revocation.
            compose.runOnIdle {
                assertTrue(state.hidden.session.isUnlocked)
                MainActivity::class.java.getDeclaredMethod("lock").apply {isAccessible=true}.invoke(compose.activity)
                assertFalse(state.hidden.session.isUnlocked)
            }
        } finally {compose.runOnIdle {state.hidden.leave();state.key?.fill(0);state.key=null;state.session.lock()}}
    }
}
