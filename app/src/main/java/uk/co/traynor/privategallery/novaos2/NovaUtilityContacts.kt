package uk.co.traynor.privategallery.novaos2

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.CancellationSignal
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.home2.CoreWorkspaceHeader
import uk.co.traynor.privategallery.core.home2.SpaceContext

internal fun normalizeNovaDialNumber(raw: String): String? {
    if (raw.length !in 1..80) return null
    val value = raw.filterNot { it.isWhitespace() || it in "().-" }
    val number = value.removePrefix("+")
    return value.takeIf { number.length in 1..24 && number.all { digit -> digit in '0'..'9' } }
}

internal data class NovaPhoneEntry(val id: Long, val name: String, val number: String)
internal data class NovaContactsResult(val entries: List<NovaPhoneEntry>, val truncated: Boolean)
private const val CONTACT_PAGE_SIZE = 200
private const val CONTACT_SCAN_LIMIT = 400

private fun contactsAllowed(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

private fun novaContactNumbers(
    context: Context, filter: String, signal: CancellationSignal, current: () -> Boolean,
): NovaContactsResult? {
    if (!current() || !contactsAllowed(context)) return null
    val uri = if (filter.isEmpty()) Phone.CONTENT_URI else Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(filter))
    return context.contentResolver.query(uri, arrayOf(Phone._ID, Phone.DISPLAY_NAME, Phone.NUMBER), null, null,
        "${Phone.SORT_KEY_PRIMARY} ASC, ${Phone._ID} ASC", signal)?.use { cursor ->
        var scanned = 0
        val result = buildList {
            while (size < CONTACT_PAGE_SIZE && scanned < CONTACT_SCAN_LIMIT && cursor.moveToNext()) {
                check(current() && !signal.isCanceled && contactsAllowed(context))
                scanned++
                val number = cursor.getString(2)?.takeIf { it.isNotBlank() && it.length <= 80 } ?: continue
                val name = cursor.getString(1)?.takeIf { it.isNotBlank() }?.take(200) ?: "Unnamed contact"
                add(NovaPhoneEntry(cursor.getLong(0), name, number))
            }
        }
        check(current() && !signal.isCanceled && contactsAllowed(context))
        NovaContactsResult(result, scanned == CONTACT_SCAN_LIMIT || (result.size == CONTACT_PAGE_SIZE && cursor.moveToNext()))
    }
}

internal interface NovaContactsSource {
    fun permitted(context: Context): Boolean
    fun query(context: Context, term: String, signal: CancellationSignal, current: () -> Boolean): NovaContactsResult?
}
private object AndroidNovaContactsSource : NovaContactsSource {
    override fun permitted(context: Context) = contactsAllowed(context)
    override fun query(context: Context, term: String, signal: CancellationSignal, current: () -> Boolean) =
        novaContactNumbers(context, term, signal, current)
}

@Composable
internal fun NovaContactDirectory(
    space: SpaceContext, onBack: () -> Unit, canUse: () -> Boolean, source: NovaContactsSource = AndroidNovaContactsSource,
) {
    val context = LocalContext.current
    val ownerLifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycle by ownerLifecycle.currentStateAsState()
    val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val gate = remember(space, context, source) { NovaContactReviewGate() }
    val foreground = remember(space, context, ownerLifecycle) {
        AtomicBoolean(ownerLifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var review by remember(gate) { mutableStateOf<NovaContactReviewGate.Token?>(null) }
    var retired by remember(space) { mutableStateOf(false) }
    var permission by remember(space, context, source) { mutableStateOf(space.spaceId == "primary" && space.current() && source.permitted(context)) }
    var query by remember(gate) { mutableStateOf("") }
    var pendingOnceTerm by remember(gate) { mutableStateOf("") }
    var results by remember(gate) { mutableStateOf<NovaContactsResult?>(null) }
    var error by remember(gate) { mutableStateOf<String?>(null) }
    var activeSignal by remember(gate) { mutableStateOf<CancellationSignal?>(null) }

    fun ownerCurrent() = space.spaceId == "primary" && space.current() && runCatching(canUse).getOrDefault(false)
    fun permissionCurrent() = space.spaceId == "primary" && space.current() && runCatching { source.permitted(context) }.getOrDefault(false)
    fun current(token: NovaContactReviewGate.Token?) = gate.current(
        token, SystemClock.elapsedRealtime(), foreground.get(), permissionCurrent(), ownerCurrent(),
    )
    fun retire() {
        gate.revoke()
        runCatching { activeSignal?.cancel() }
        activeSignal = null
        review = null
        query = ""
        pendingOnceTerm = ""
        results = null
        error = null
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        retire()
        permission = permissionCurrent()
    }
    DisposableEffect(gate, ownerLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                foreground.set(!retired)
                permission = permissionCurrent()
            }
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) {
                foreground.set(false)
                retire()
            }
        }
        ownerLifecycle.addObserver(observer)
        val disposed = AtomicBoolean(false)
        val retirement = space.onRetire {
            foreground.set(false)
            gate.revoke()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (!disposed.get()) { retired = true; retire(); permission = false }
            }
        }
        onDispose {
            disposed.set(true)
            retirement.close()
            foreground.set(false)
            gate.revoke()
            runCatching { activeSignal?.cancel() }
            ownerLifecycle.removeObserver(observer)
        }
    }
    // Revalidate actual runtime/host authority during this deliberately short-lived
    // foreground view. No provider queries are performed by this monitor.
    LaunchedEffect(review) {
        val token = review ?: return@LaunchedEffect
        while (current(token)) delay(250)
        if (review === token) {
            retire()
            permission = permissionCurrent()
            error = "The contact review ended. Open it again to continue."
        }
    }
    LaunchedEffect(resumed, review, query) {
        val token = review ?: return@LaunchedEffect
        results = null
        error = null
        if (!resumed || !current(token)) return@LaunchedEffect
        if (query.isNotEmpty()) delay(180)
        if (!current(token)) return@LaunchedEffect
        val term = query.trim()
        val permit = gate.beginQuery(token, term, SystemClock.elapsedRealtime(), foreground.get(), permissionCurrent(), ownerCurrent())
            ?: return@LaunchedEffect
        val signal = CancellationSignal()
        runCatching { activeSignal?.cancel() }
        activeSignal = signal
        val observed = withContext(Dispatchers.IO) {
            runCatching {
                if (signal.isCanceled || !gate.reading(permit, SystemClock.elapsedRealtime(), foreground.get(), permissionCurrent(), ownerCurrent())) null
                else source.query(context, term, signal) {
                    !signal.isCanceled && gate.reading(permit, SystemClock.elapsedRealtime(), foreground.get(), permissionCurrent(), ownerCurrent())
                }
            }.getOrNull()
        }
        // A Compose effect may run on a non-Android-Main test dispatcher. Explicitly
        // return to the Android Main Looper before revalidating and publishing.
        withContext(Dispatchers.Main.immediate) {
            if (activeSignal === signal && review === token && query.trim() == term && !signal.isCanceled &&
                gate.finish(permit, SystemClock.elapsedRealtime(), foreground.get(), permissionCurrent(), ownerCurrent())) {
                // The originating vault's short Main-only publication fence prevents a retired workspace
                // from receiving a result. Provider and gate checks above stay outside that fence.
                space.publishIfCurrent {
                    if (foreground.get() && activeSignal === signal && review === token && !signal.isCanceled) {
                        activeSignal = null
                        results = observed
                        if (observed == null) error = "Android Contacts is unavailable."
                    }
                }
            }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)
            .testTag("nova-contacts"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { CoreWorkspaceHeader("Nova Contacts", true, onBack) }
        if (retired || space.spaceId != "primary" || !space.current()) {
            item { Text("Contacts require the authenticated Primary Workspace.") }
        } else if (review == null || !permission) {
            item {
                NovaSystemSection("Phone contacts") {
                    Text("Android permission and a foreground Nova Contacts review are separate. No contact data is saved by this directory.")
                    Text(if (permission) "Android Contacts permission granted." else "Android Contacts permission not granted.")
                    error?.let { Text(it) }
                    if (!permission) {
                        Button(onClick = {
                            if (!resumed || !ownerCurrent()) return@Button
                            retire()
                            request.launch(Manifest.permission.READ_CONTACTS)
                        }, enabled = resumed && ownerCurrent()) { Text("Request Android contacts permission") }
                    } else {
                        OutlinedTextField(pendingOnceTerm, { pendingOnceTerm = it.take(100) },
                            label = { Text("Exact search for one-time access") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            enabled = resumed && ownerCurrent())
                        Button(onClick = {
                            if (!resumed || !foreground.get() || !ownerCurrent() || !permissionCurrent()) return@Button
                            val exact = pendingOnceTerm.trim()
                            val next = gate.openOnce(exact, SystemClock.elapsedRealtime(), foreground.get(), permissionCurrent(), ownerCurrent()) ?: return@Button
                            query = exact
                            pendingOnceTerm = ""
                            review = next
                        }, enabled = resumed && ownerCurrent() && pendingOnceTerm.isNotBlank()) { Text("Allow once — exact search") }
                        Button(onClick = {
                            if (!resumed || !foreground.get() || !ownerCurrent() || !permissionCurrent()) return@Button
                            pendingOnceTerm = ""
                            query = ""
                            review = gate.open(SystemClock.elapsedRealtime(), foreground.get(), permissionCurrent(), ownerCurrent())
                        }, enabled = resumed && ownerCurrent()) { Text("Review contacts in this foreground session") }
                    }
                    Text("Allow once uses one exact Android Contacts search and ends within one minute. Foreground review ends when you hide contacts, leave NovaOS, or after 15 minutes. Neither grants assistant or background access.")
                }
            }
        } else if (resumed && current(review)) {
            item {
                if (review?.once() == true) {
                    Text("One-time exact search: $query")
                    Text("One search only. End this review to choose another search.")
                } else OutlinedTextField(query, { value -> runCatching { activeSignal?.cancel() }; results = null; query = value.take(100) }, label = { Text("Search names or numbers") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(results?.let { if (it.truncated) "Results limited to ${it.entries.size} numbers; refine your search" else "${it.entries.size} numbers" }
                        ?: error ?: "Reading contacts…", style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(top = 12.dp))
                    TextButton(onClick = ::retire) { Text("Hide contacts and end review") }
                }
            }
            items(results?.entries.orEmpty(), key = NovaPhoneEntry::id) { contact ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(contact.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall)
                        Text(contact.number, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    val number = normalizeNovaDialNumber(contact.number)
                    if (number != null) TextButton(onClick = {
                        if (!current(review) || results?.entries?.none { it.id == contact.id && it.number == contact.number } != false) return@TextButton
                        val dial = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
                        retire()
                        if (!foreground.get() || !permissionCurrent() || !ownerCurrent()) return@TextButton
                        if (runCatching { context.startActivity(dial) }.isFailure) error = "The Android dialler is unavailable."
                    }) { Text("Dial") }
                }
                HorizontalDivider()
            }
            if (error != null && results != null) item { Text(checkNotNull(error)) }
        }
    }
}
