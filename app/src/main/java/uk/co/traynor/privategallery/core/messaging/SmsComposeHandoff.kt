package uk.co.traynor.privategallery.core.messaging

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony

internal class SmsComposeDraft private constructor(val recipient: String, val message: String) {
    companion object {
        private val phone = Regex("""\+?[0-9]{3,20}""")

        fun prepare(recipient: String, message: String): SmsComposeDraft? {
            val number = recipient.filterNot { it in " -()" }
            if (!phone.matches(number) || message.isBlank() || message.length > 2_000) return null
            return SmsComposeDraft(number, message)
        }
    }
}

internal data class SmsComposeTarget(val packageName: String, val label: String)

internal fun currentSmsComposeTarget(context: Context): SmsComposeTarget? = runCatching {
    val packageName = Telephony.Sms.getDefaultSmsPackage(context)?.takeIf { it != context.packageName }
        ?: return@runCatching null
    val request = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).setPackage(packageName)
    val manager = context.packageManager
    val resolved = manager.resolveActivity(request,
        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
    val app = resolved?.activityInfo?.applicationInfo?.takeIf { it.packageName == packageName }
        ?: return@runCatching null
    val label = manager.getApplicationLabel(app).toString().trim().take(80).ifBlank { packageName }
    SmsComposeTarget(packageName, label)
}.getOrNull()

internal fun smsComposeIntent(draft: SmsComposeDraft, target: SmsComposeTarget): Intent =
    Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", draft.recipient, null))
        .setPackage(target.packageName)
        .putExtra("sms_body", draft.message)
