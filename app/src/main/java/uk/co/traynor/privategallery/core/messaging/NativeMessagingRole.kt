package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import android.provider.Telephony
import java.util.concurrent.CopyOnWriteArraySet
import uk.co.traynor.privategallery.home2.NOVA_PACKAGE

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

/** Only the shipping identity and the disposable emulator fixture can qualify. */
internal fun nativeMessagingVariant(packageName: String, emulator: Boolean): Boolean =
    packageName == NOVA_PACKAGE || (emulator && packageName == "${NOVA_PACKAGE}.hiddenprototype")

internal fun productionSmsProviderReady(unlocked: Boolean, exported: Boolean, system: Boolean): Boolean =
    unlocked && exported && system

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
        val eligible = roleVariantAvailable()
        val manager = androidRole
        val offersRole = eligible && manager != null && manager.isRoleAvailable(RoleManager.ROLE_SMS)
        val holdsRole = offersRole && manager.isRoleHeld(RoleManager.ROLE_SMS)
        val matchesDefault = holdsRole && runCatching {
            Telephony.Sms.getDefaultSmsPackage(app) == app.packageName
        }.getOrDefault(false)
        return nativeMessagingRoleState(
            eligible,
            offersRole,
            holdsRole,
            matchesDefault,
            app.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED,
        ).let { state ->
            if (app.packageName == NOVA_PACKAGE && state.canRequest && !productionDeliveryReady()) {
                state.copy(canRequest = false)
            } else state
        }
    }

    /** Call only after authenticated, explicit owner intent to open Android's chooser. */
    fun requestIntent(): Intent? {
        if (!snapshot().canRequest || !hasProtectedDeliveryComponents()) return null
        val manager = androidRole ?: return null
        return runCatching {
            if (app.packageName == NOVA_PACKAGE) check(productionDeliveryReady())
            changeQualification(enabled = true)
            manager.createRequestRoleIntent(RoleManager.ROLE_SMS)
        }.getOrElse {
            finishRequest()
            null
        }
    }

    /** Calls after dismissal or loss retire the qualification components without changing Android's selected app. */
    fun finishRequest(): NativeMessagingRoleSnapshot {
        val noLongerHeld = runCatching { androidRole?.isRoleHeld(RoleManager.ROLE_SMS) == false }
            .getOrDefault(false)
        if (roleVariantAvailable() && noLongerHeld) {
            runCatching { changeQualification(enabled = false) }
            clearNativeMessageReminder(app)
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

    private fun roleVariantAvailable(): Boolean {
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return false
        val emulator = Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk_gphone")
        return nativeMessagingVariant(app.packageName, emulator) &&
            packages.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING) &&
            runCatching { packages.getActivityInfo(entry, matchDisabled) }.isSuccess
    }

    private fun productionDeliveryReady(): Boolean = runCatching {
        val unlocked = app.getSystemService(UserManager::class.java)?.isUserUnlocked == true
        listOf(Telephony.Sms.Inbox.CONTENT_URI, Telephony.Mms.Inbox.CONTENT_URI).all { uri ->
            val provider = packages.resolveContentProvider(checkNotNull(uri.authority),
                PackageManager.ComponentInfoFlags.of(0))
            provider != null && provider.enabled && productionSmsProviderReady(unlocked,
                provider.exported, provider.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0)
        }
    }.getOrDefault(false)

    private fun hasProtectedDeliveryComponents(): Boolean = runCatching {
        val activity = packages.getActivityInfo(entry, matchDisabled)
        val service = packages.getServiceInfo(quickReply, matchDisabled)
        val sms = packages.getReceiverInfo(smsDelivery, matchDisabled)
        val mms = packages.getReceiverInfo(mmsDelivery, matchDisabled)
        val change = packages.getReceiverInfo(roleChange, matchDisabled)
        val provider = packages.getProviderInfo(pdu, matchDisabled)
        activity.exported && service.exported && service.permission == Manifest.permission.SEND_RESPOND_VIA_MESSAGE &&
            sms.exported && sms.permission == Manifest.permission.BROADCAST_SMS &&
            !sms.directBootAware && !mms.directBootAware &&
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
