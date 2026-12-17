package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import java.util.concurrent.CopyOnWriteArraySet

internal data class NativeMessagingRoleSnapshot(
    val canRequest: Boolean,
    val holdsRole: Boolean,
    val canCompose: Boolean,
    val needsRecovery: Boolean = false,
)

internal fun nativeMessagingRoleState(
    pilot: Boolean,
    platformOffersRole: Boolean,
    platformHoldsRole: Boolean,
    matchesDefaultSmsPackage: Boolean,
    hasSendPermission: Boolean,
): NativeMessagingRoleSnapshot {
    val supported = pilot && platformOffersRole
    val active = supported && platformHoldsRole && matchesDefaultSmsPackage
    return NativeMessagingRoleSnapshot(supported && !platformHoldsRole, active, active && hasSendPermission,
        supported && platformHoldsRole && !matchesDefaultSmsPackage)
}

/** Role admission is limited to the existing disposable Android emulator preview. */
internal class NativeMessagingRole(context: Context) {
    private val app = context.applicationContext
    private val packages = app.packageManager
    private val androidRole = app.getSystemService(RoleManager::class.java)
    private val entry = component("launcher.NativeSmsEntryActivity")
    private val quickReply = component("core.messaging.NativeSmsQuickReplyService")
    private val smsDelivery = component("core.messaging.NativeSmsDeliveryReceiver")
    private val mmsDelivery = component("core.messaging.NativeMmsNoticeReceiver")
    private val pdu = component("core.messaging.NativeMmsPduProvider")
    private val roleChange = component("core.messaging.NativeMessagingRoleChangeReceiver")
    private val qualifications = listOf(entry, quickReply, smsDelivery, mmsDelivery, pdu, roleChange)
    private val matchDisabled = PackageManager.ComponentInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong())

    private fun component(relative: String) = ComponentName(app, "uk.co.traynor.privategallery.$relative")

    fun snapshot(): NativeMessagingRoleSnapshot {
        val isPilot = pilotAvailable()
        val manager = androidRole
        val offersRole = isPilot && manager != null && manager.isRoleAvailable(RoleManager.ROLE_SMS)
        val holdsRole = offersRole && manager.isRoleHeld(RoleManager.ROLE_SMS)
        val matchesDefault = holdsRole && runCatching {
            Telephony.Sms.getDefaultSmsPackage(app) == app.packageName
        }.getOrDefault(false)
        return nativeMessagingRoleState(
            isPilot,
            offersRole,
            holdsRole,
            matchesDefault,
            app.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED,
        )
    }

    /** Call only after authenticated, explicit owner intent to open Android's chooser. */
    fun requestIntent(): Intent? {
        if (!snapshot().canRequest || !hasProtectedDeliveryComponents()) return null
        val manager = androidRole ?: return null
        return runCatching {
            changeQualification(enabled = true)
            manager.createRequestRoleIntent(RoleManager.ROLE_SMS)
        }.getOrElse {
            finishRequest()
            null
        }
    }

    /** Calls after dismissal or loss retire the pilot components without changing Android's selected app. */
    fun finishRequest(): NativeMessagingRoleSnapshot {
        val noLongerHeld = runCatching { androidRole?.isRoleHeld(RoleManager.ROLE_SMS) == false }
            .getOrDefault(false)
        if (pilotAvailable() && noLongerHeld) {
            runCatching { changeQualification(enabled = false) }
        }
        return snapshot()
    }

    /** No intent extra grants authority. Compose callers always read the live role again. */
    fun observeRoleChanges(onChange: (NativeMessagingRoleSnapshot) -> Unit): AutoCloseable {
        nativeRoleObservers.add(onChange)
        return AutoCloseable { nativeRoleObservers.remove(onChange) }
    }

    private fun changeQualification(enabled: Boolean) {
        val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        packages.setComponentEnabledSettings(qualifications.map {
            PackageManager.ComponentEnabledSetting(it, state, PackageManager.DONT_KILL_APP)
        })
    }

    private fun pilotAvailable(): Boolean {
        if (!app.packageName.endsWith(".hiddenprototype") ||
            !(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk_gphone")) ||
            !packages.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING)) {
            return false
        }
        // The debug-only entry is absent in ordinary product builds.
        return runCatching {
            packages.getActivityInfo(entry, matchDisabled)
        }.isSuccess
    }

    private fun hasProtectedDeliveryComponents(): Boolean = runCatching {
        val activity = packages.getActivityInfo(entry, matchDisabled)
        val service = packages.getServiceInfo(quickReply, matchDisabled)
        val sms = packages.getReceiverInfo(smsDelivery, matchDisabled)
        val mms = packages.getReceiverInfo(mmsDelivery, matchDisabled)
        val change = packages.getReceiverInfo(roleChange, matchDisabled)
        val provider = packages.getProviderInfo(pdu, matchDisabled)
        activity.exported && service.exported && service.permission == Manifest.permission.SEND_RESPOND_VIA_MESSAGE &&
            sms.exported && sms.permission == Manifest.permission.BROADCAST_SMS &&
            mms.exported && mms.permission == Manifest.permission.BROADCAST_WAP_PUSH &&
            !change.exported && !provider.exported && provider.grantUriPermissions &&
            provider.authority == "${app.packageName}.native-mms"
    }.getOrDefault(false)
}


private val nativeRoleObservers = CopyOnWriteArraySet<(NativeMessagingRoleSnapshot) -> Unit>()

/** Android can direct the role-change broadcast to this manifest receiver. */
class NativeMessagingRoleChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.ACTION_DEFAULT_SMS_PACKAGE_CHANGED) return
        val state = NativeMessagingRole(context).finishRequest()
        nativeRoleObservers.forEach { observer -> runCatching { observer(state) } }
    }
}
