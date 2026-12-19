package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.messaging.NativeMmsDetail
import uk.co.traynor.privategallery.core.messaging.NativeMmsHistory
import uk.co.traynor.privategallery.core.messaging.NativeMmsHistoryScope
import uk.co.traynor.privategallery.core.messaging.NativeMmsNoticeJournal
import uk.co.traynor.privategallery.core.messaging.NativeMmsNoticeState
import uk.co.traynor.privategallery.core.messaging.NativeMmsPendingNotice
import uk.co.traynor.privategallery.core.messaging.NativeMmsRecord
import uk.co.traynor.privategallery.core.messaging.NativeSms
import uk.co.traynor.privategallery.core.messaging.NativeSmsRecord
import uk.co.traynor.privategallery.core.messaging.NativeSmsThreadHead
import uk.co.traynor.privategallery.core.messaging.NativeSmsThreadKey
import uk.co.traynor.privategallery.core.messaging.mmsNoticeClock
import uk.co.traynor.privategallery.core.messaging.reviewNativeMmsNotice
import uk.co.traynor.privategallery.ui.NovaFeaturePanel
import uk.co.traynor.privategallery.ui.NovaFeatureSurface
import java.text.DateFormat
import java.util.Date

@Composable
internal fun WhatsUpNativeHistory(
    showSenders: Boolean,
    canRead: () -> Boolean,
    canTransfer: () -> Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val authority by rememberUpdatedState(canRead)
    val carrierAuthority by rememberUpdatedState(canTransfer)
    val scope = rememberCoroutineScope()
    val sms = remember(context) { NativeSms(context) }
    val mms = remember(context) { NativeMmsHistory(context) { authority() } }
    var threads by remember { mutableStateOf<List<NativeSmsThreadHead>?>(null) }
    var thread by remember { mutableStateOf<NativeSmsThreadKey?>(null) }
    var smsRows by remember { mutableStateOf(emptyList<NativeSmsRecord>()) }
    var mmsRows by remember { mutableStateOf(emptyList<NativeMmsRecord>()) }
    var mmsId by remember { mutableStateOf<Long?>(null) }
    var mmsDetail by remember { mutableStateOf<NativeMmsDetail?>(null) }
    var issue by remember { mutableStateOf<String?>(null) }
    var revealedSms by remember { mutableStateOf<Long?>(null) }
    var notices by remember { mutableStateOf(emptyList<Pair<Int, NativeMmsPendingNotice>>()) }
    var review by remember { mutableStateOf<Pair<Int, NativeMmsPendingNotice>?>(null) }
    var processing by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    fun back() {
        when {
            review != null -> review = null
            mmsId != null -> { mmsId = null; mmsDetail = null }
            thread != null -> { thread = null; smsRows = emptyList(); mmsRows = emptyList(); revealedSms = null }
            else -> onClose()
        }
    }
    BackHandler { back() }
    LaunchedEffect(refresh) {
        try {
            val history = withContext(Dispatchers.IO) {
                if (!authority()) return@withContext null
                val heads = (sms.threadHeads().threads + mms.threadHeads())
                    .sortedByDescending { it.latest.timestampMillis }.distinctBy { it.key }
                val journal = NativeMmsNoticeJournal(context)
                val clock = mmsNoticeClock(context)
                val pending = sms.activeSims().flatMap { sim ->
                    journal.pending(sim.subscriptionId, clock, authority)
                        .map { sim.subscriptionId to it }
                }
                heads to pending
            }
            if (authority() && history != null) {
                threads = history.first
                notices = history.second
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { issue = "Android conversation history is unavailable." }
    }
    fun confirmReview() {
        val (subscription, pending) = review ?: return
        if (processing || !carrierAuthority()) return
        review = null
        processing = true
        scope.launch {
            try {
                issue = reviewNativeMmsNotice(context, subscription, pending, carrierAuthority)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { issue = "Android could not confirm the carrier operation." }
            finally { processing = false; refresh++ }
        }
    }
    LaunchedEffect(thread) {
        val selected = thread ?: return@LaunchedEffect
        issue = null
        try {
            val messages = withContext(Dispatchers.IO) {
                if (!authority()) return@withContext null
                val texts = sms.history(selected.threadId, selected.subscriptionId, limit = 50).records
                if (!authority()) return@withContext null
                texts to mms.history(NativeMmsHistoryScope(selected.threadId, selected.subscriptionId)).records
            }
            if (authority() && thread == selected && messages != null) {
                smsRows = messages.first
                mmsRows = messages.second
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { issue = "This Android conversation could not be opened." }
    }
    LaunchedEffect(thread, mmsId) {
        val selected = thread ?: return@LaunchedEffect
        val id = mmsId ?: return@LaunchedEffect
        issue = null
        try {
            val detail = withContext(Dispatchers.IO) {
                mms.detail(NativeMmsHistoryScope(selected.threadId, selected.subscriptionId), id)
            }
            if (authority() && thread == selected && mmsId == id) mmsDetail = detail
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { issue = "The selected MMS could not be opened." }
    }
    NovaFeatureSurface(Modifier.fillMaxSize().testTag("whats-up-native-history")) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back from native history") }
                Text("Native SMS and MMS history", style = MaterialTheme.typography.titleLarge)
            }
            issue?.let { message ->
                NovaFeaturePanel(Modifier.padding(vertical = 8.dp)) {
                    Text(message, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            val pending = review
            LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val selected = thread
                val detail = mmsId
                if (pending != null) {
                    item {
                        WhatsUpCarrierMmsReview(pending.first, pending.second.state != NativeMmsNoticeState.READY &&
                            pending.second.state != NativeMmsNoticeState.CLAIMED,
                            onCancel = { review = null }, onConfirm = ::confirmReview)
                    }
                } else if (selected == null) {
                    val available = threads
                    item {
                        NovaFeaturePanel {
                            Text("Android conversations", style = MaterialTheme.typography.titleMedium)
                            Text(when {
                                available == null -> "Reading Android conversation metadata…"
                                available.isEmpty() -> "Android has no SMS or MMS conversations available."
                                else -> "Choose a conversation to review its messages."
                            }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(notices, key = { "notice-${it.second.key}" }) { entry ->
                        val notice = entry.second
                        val retrievable = notice.state in setOf(NativeMmsNoticeState.READY, NativeMmsNoticeState.CLAIMED) && notice.activeWindow
                        val retained = notice.state == NativeMmsNoticeState.RETAINED || notice.state == NativeMmsNoticeState.IN_FLIGHT
                        NovaFeaturePanel(Modifier.fillMaxWidth()) {
                            Text("Protected carrier MMS · SIM account ${entry.first}")
                            if (retrievable || retained) {
                                TextButton(enabled = !processing, onClick = { if (carrierAuthority()) review = entry }) {
                                    Text(if (retained) "Review inbox publication" else "Review retrieval")
                                }
                            } else Text(when (notice.state) {
                                NativeMmsNoticeState.RESPONSE_CONFIRMED -> "Android confirmed the carrier acknowledgement."
                                NativeMmsNoticeState.RESPONSE_IN_FLIGHT -> "Carrier acknowledgement outcome is unknown."
                                NativeMmsNoticeState.RESPONSE_REJECTED -> "Android reported a carrier acknowledgement failure."
                                else -> "Carrier retrieval is unavailable or still awaiting confirmation."
                            })
                        }
                    }
                    items(available.orEmpty(), key = { it.key.toString() }) { entry ->
                        NovaFeaturePanel(Modifier.fillMaxWidth()) {
                            Text(entry.key.subscriptionId?.let { "SIM account $it" } ?: "Unknown SIM account")
                            Text(DateFormat.getDateTimeInstance().format(Date(entry.latest.timestampMillis)))
                            TextButton(onClick = { if (authority()) thread = entry.key }) { Text("Review conversation") }
                        }
                    }
                } else if (detail == null) {
                    item {
                        Text("Latest messages · up to 50 SMS and 50 MMS", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    nativeHistoryTimelineItems(nativeHistoryTimeline(selected, smsRows, mmsRows),
                        showSenders, revealedSms, authority,
                        onToggleSms = { id -> revealedSms = if (revealedSms == id) null else id },
                        onReviewMms = { id -> revealedSms = null; mmsId = id })
                } else item {
                    val message = mmsDetail
                    NovaFeaturePanel(Modifier.fillMaxWidth()) {
                        if (message == null && issue == null) Text("Reading the selected MMS…")
                        message?.subject?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                        if (showSenders) message?.participants?.forEach { Text(it) }
                        message?.parts?.forEach { Text(it.text ?: "Attachment · ${it.mimeType}") }
                    }
                }
            }
        }
    }
}

/** Both lists were read with the same selected thread/SIM query scope. No body is fetched
 * or revealed by sorting; MMS rows continue to open only through the scoped detail adapter. */
internal sealed interface NativeHistoryTimelineRow {
    val key: NativeHistoryTimelineKey
    data class Sms(override val key: NativeHistoryTimelineKey, val record: NativeSmsRecord) : NativeHistoryTimelineRow {
        override fun toString() = "NativeHistoryTimelineRow.Sms(redacted)"
    }
    data class Mms(override val key: NativeHistoryTimelineKey, val record: NativeMmsRecord) : NativeHistoryTimelineRow {
        override fun toString() = "NativeHistoryTimelineRow.Mms(redacted)"
    }
}

internal fun nativeHistoryTimeline(
    selected: NativeSmsThreadKey,
    smsRows: List<NativeSmsRecord>,
    scopedMmsRows: List<NativeMmsRecord>,
): List<NativeHistoryTimelineRow> {
    val rows = buildList<NativeHistoryTimelineRow> {
        smsRows.forEach { row ->
            if (row.threadId == selected.threadId && row.subscriptionId == selected.subscriptionId) {
                NativeHistoryTimelineKey.sms(row.id, row.timestampMillis)?.let {
                    add(NativeHistoryTimelineRow.Sms(it, row))
                }
            }
        }
        scopedMmsRows.forEach { row ->
            NativeHistoryTimelineKey.mms(row.key.rowId, row.key.dateSeconds)?.let {
                add(NativeHistoryTimelineRow.Mms(it, row))
            }
        }
    }
    // A malformed duplicate provider identity must not be silently substituted for a chosen row.
    val counts = rows.groupingBy { it.key.stableId }.eachCount()
    return rows.filter { counts[it.key.stableId] == 1 }.sortedBy { it.key }
}

internal fun LazyListScope.nativeHistoryTimelineItems(
    timeline: List<NativeHistoryTimelineRow>,
    showSenders: Boolean,
    revealedSms: Long?,
    canRead: () -> Boolean,
    onToggleSms: (Long) -> Unit,
    onReviewMms: (Long) -> Unit,
) {
    items(timeline, key = { it.key.stableId }) { row ->
        NovaFeaturePanel(Modifier.fillMaxWidth().testTag("native-history-${row.key.stableId}")) {
            val timestamp = DateFormat.getDateTimeInstance().format(Date(row.key.epochMillis))
            when (row) {
                is NativeHistoryTimelineRow.Sms -> {
                    val text = row.record
                    Text("SMS · $timestamp")
                    if (canRead() && showSenders) text.address?.let { Text(it) }
                    if (canRead() && revealedSms == text.id) text.body?.let { Text(it) }
                    else Text("Hidden message")
                    TextButton(onClick = { if (canRead()) onToggleSms(text.id) },
                        enabled = canRead(), modifier = Modifier.testTag("native-history-sms-reveal-${text.id}")) {
                        Text(if (canRead() && revealedSms == text.id) "Conceal SMS" else "Reveal this SMS")
                    }
                }
                is NativeHistoryTimelineRow.Mms -> {
                    Text("MMS · $timestamp")
                    TextButton(onClick = { if (canRead()) onReviewMms(row.record.key.rowId) },
                        enabled = canRead(), modifier = Modifier.testTag("native-history-mms-review-${row.record.key.rowId}")) {
                        Text("Review MMS")
                    }
                }
            }
        }
    }
}

/** A separate dialog window would cause the protected reader to lose focus and relock. */
@Composable
internal fun WhatsUpCarrierMmsReview(
    subscription: Int,
    downloaded: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    NovaFeaturePanel(Modifier.fillMaxWidth().testTag("whats-up-review-carrier-mms")) {
        Text(if (downloaded) "Add MMS to Android inbox?" else "Retrieve carrier MMS?",
            style = MaterialTheme.typography.titleMedium)
        Text("SIM account $subscription")
        Text(if (downloaded) "Android will add the verified copy to its message history and may acknowledge it to the carrier on this SIM."
            else "Android will contact the carrier on this SIM, verify the message in Android history and acknowledge supported notices. Carrier charges may apply.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            Button(onClick = onConfirm) { Text(if (downloaded) "Add to inbox" else "Retrieve MMS") }
        }
    }
}
