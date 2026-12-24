package uk.co.traynor.privategallery.home2

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.arcade.SudokuGame
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryMode
import uk.co.traynor.privategallery.core.sanctuary.SanctuarySession
import uk.co.traynor.privategallery.core.security.PinVaultKeyStore
import uk.co.traynor.privategallery.launcher.LauncherExitHold

private fun challengePreferences(context: Context) =
    context.getSharedPreferences("nova_sanctuary_exit_challenges", Context.MODE_PRIVATE)

internal fun sanctuaryChallenges(context: Context, mode: SanctuaryMode): SanctuaryChallenges {
    val prefs = challengePreferences(context)
    return SanctuaryChallenges(
        SanctuarySudoku.entries.firstOrNull { it.name == prefs.getString("${mode.name}_sudoku", null) }
            ?: SanctuarySudoku.OFF,
        pin = true,
        hold = true,
        extraPhrase = prefs.getString("${mode.name}_extra_phrase", "").orEmpty().take(96),
    )
}

@Composable
internal fun SanctuaryChallengeSettings(context: Context) {
    var mode by rememberSaveable { mutableStateOf(SanctuaryMode.GAMING) }
    var rules by remember(mode) { mutableStateOf(sanctuaryChallenges(context, mode)) }
    fun save(value: SanctuaryChallenges) {
        challengePreferences(context).edit().putString("${mode.name}_sudoku", value.sudoku.name)
            .putString("${mode.name}_extra_phrase", value.extraPhrase).apply()
        rules = value
    }
    Text("Early exit challenges", style = MaterialTheme.typography.titleMedium)
    Text("Ending a session early requires the Primary Vault PIN, confirmation phrase and a five-second hold. Add optional steps for each mode.")
    SanctuaryMode.entries.forEach { option ->
        FilterChip(mode == option, { mode = option }, { Text(option.label) })
    }
    TextButton(onClick = { save(rules.copy(sudoku = SanctuarySudoku.entries[(rules.sudoku.ordinal + 1) % SanctuarySudoku.entries.size])) }) {
        Text("Sudoku difficulty · ${rules.sudoku.label}")
    }
    var phrase by remember(mode) { mutableStateOf(rules.extraPhrase) }
    OutlinedTextField(phrase, { phrase = it.take(96) }, singleLine = true,
        label = { Text("Additional confirmation phrase") },
        supportingText = { Text("Use a non-secret phrase. Leave blank to turn off this extra step.") })
    TextButton(enabled = phrase.trim() != rules.extraPhrase, onClick = {
        save(rules.copy(extraPhrase = phrase.trim()))
    }) { Text("Save extra phrase") }
    if (!PinVaultKeyStore(context).isConfigured) {
        Text("Set up a Primary Vault PIN for normal early exit. Android screen-lock recovery is available on devices with a secure screen lock.")
    }
}

@Composable
internal fun SanctuaryChallengeSteps(
    session: SanctuarySession,
    rules: SanctuaryChallenges,
    onReady: (Boolean) -> Unit,
) = SanctuaryChallengeSteps(session, rules, 0) {
    onReady(it.optionalChallengesPassed)
}

@Composable
internal fun SanctuaryChallengeSteps(
    session: SanctuarySession,
    rules: SanctuaryChallenges,
    attempt: Int,
    onProof: (SanctuaryManualExitProof) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    // A fixed puzzle per session and difficulty prevents cycling by reopening the screen.
    val puzzle = remember(session.id, rules.sudoku) {
        if (rules.sudoku == SanctuarySudoku.OFF) null
        else runCatching { SudokuGame.create(rules.sudoku.ordinal - 1, session.id.hashCode().toLong()) }.getOrNull()
    }
    val prefs = remember(context) { challengePreferences(context) }
    var board by remember(session.id, rules.sudoku) {
        mutableStateOf(sanctuarySudokuDraft(
            prefs.getString("draft_board", null).takeIf {
                prefs.getString("draft_session", null) == session.id &&
                    prefs.getString("draft_difficulty", null) == rules.sudoku.name
            },
        ))
    }
    fun updateBoard(value: String) {
        onProof(SanctuaryManualExitProof(session.id, attempt))
        board = value
        prefs.edit().putString("draft_session", session.id)
            .putString("draft_difficulty", rules.sudoku.name).putString("draft_board", value).apply()
    }
    var selected by rememberSaveable(session.id) { mutableIntStateOf(-1) }
    val solved = puzzle != null && sanctuarySudokuSolved(puzzle, board)
    var pin by remember { mutableStateOf("") }
    var pinVerified by remember(session.id) { mutableStateOf(false) }
    var verifying by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf(false) }
    var holdStart by remember { mutableStateOf<Long?>(null) }
    var held by remember(session.id) { mutableStateOf(false) }
    var phrase by remember(session.id) { mutableStateOf("") }
    val proof = SanctuaryManualExitProof(
        session.id, attempt, pinVerified, held,
        rules.passed(solved, pinVerified, held, phrase),
    )
    SideEffect { onProof(proof) }
    if (rules.extraPhrase.isNotEmpty()) {
        Text(rules.extraPhrase)
        OutlinedTextField(phrase, {
            onProof(SanctuaryManualExitProof(session.id, attempt))
            phrase = it.take(96)
        }, label = { Text("Extra confirmation phrase") }, singleLine = true)
    }
    if (rules.sudoku != SanctuarySudoku.OFF) {
        Text("Sudoku · ${rules.sudoku.label}")
        if (puzzle == null) Text("The puzzle could not be opened. You can use Android credential recovery below.")
        else {
            (0 until 9).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    (0 until 9).forEach { column ->
                        val index = row * 9 + column
                        val given = puzzle.given(index)
                        val value = if (given != 0) given else board[index].digitToInt()
                        Surface(
                            onClick = { selected = index }, enabled = given == 0 && !solved,
                            color = if (selected == index || given != 0) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f).heightIn(min = 36.dp).semantics {
                                contentDescription = "Row ${row + 1}, column ${column + 1}, " +
                                    if (value == 0) "empty" else "$value${if (given != 0) ", given" else ""}"
                            },
                        ) {
                            Box(contentAlignment = androidx.compose.ui.Alignment.Center) { Text(if (value == 0) "·" else "$value") }
                        }
                    }
                }
            }
            for (digits in listOf(1..5, 6..9)) Row(Modifier.fillMaxWidth()) {
                digits.forEach { digit ->
                    TextButton(modifier = Modifier.weight(1f), enabled = selected in 0..80 && !solved, onClick = {
                        if (puzzle.given(selected) == 0) updateBoard(board.replaceRange(selected, selected + 1, "$digit"))
                    }) { Text("$digit") }
                }
            }
            TextButton(onClick = { updateBoard("0".repeat(81)); selected = -1 }) { Text("Reset puzzle") }
            if (solved) Text("Puzzle solved")
        }
    }
    if (rules.pin && !pinVerified) {
        uk.co.traynor.privategallery.ui.CredentialCaptureProtection()
        OutlinedTextField(pin, { pin = it.filter { digit -> digit in '0'..'9' }.take(32); pinError = false },
            label = { Text("Primary Vault PIN") }, singleLine = true, enabled = !verifying,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.testTag("sanctuary-end-pin"))
        TextButton(enabled = pin.isNotEmpty() && !verifying, onClick = {
            val entered = pin.toCharArray()
            pin = ""
            verifying = true
            scope.launch {
                try {
                    pinVerified = withContext(Dispatchers.IO) {
                        runCatching { PinVaultKeyStore(context).unlock(entered).fill(0) }.isSuccess
                    }
                    pinError = !pinVerified
                } finally {
                    entered.fill('\u0000')
                    verifying = false
                }
            }.invokeOnCompletion { entered.fill('\u0000') }
        }) { Text("Verify PIN") }
        if (pinError) Text("PIN could not be verified.")
    }
    if (pinVerified) Text("Primary Vault PIN verified", Modifier.testTag("sanctuary-pin-verified"))
    if (rules.hold && !held) LauncherExitHold(
        holdStart, onStart = { holdStart = SystemClock.elapsedRealtime(); true },
        onEnd = { released ->
            val started = holdStart
            holdStart = null
            if (released && started != null && SystemClock.elapsedRealtime() - started >= 5000L) held = true
        }, tag = "sanctuary-end-hold",
    )
    if (held) Text("Five-second hold completed", Modifier.testTag("sanctuary-hold-verified"))
}

@Composable
internal fun SanctuaryChallengeRecovery(
    activity: android.app.Activity,
    store: uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore,
    sessionId: String,
    onEnded: () -> Unit,
) {
    var request by remember(sessionId) { mutableStateOf<android.os.CancellationSignal?>(null) }
    var unavailable by remember(sessionId) { mutableStateOf(false) }
    DisposableEffect(sessionId) { onDispose { request?.cancel() } }
    TextButton(enabled = request == null, onClick = {
        if (activity.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure != true) {
            unavailable = true
            return@TextButton
        }
        val signal = android.os.CancellationSignal()
        request = signal
        unavailable = !runCatching {
            android.hardware.biometrics.BiometricPrompt.Builder(activity)
                .setTitle("End Sanctuary using recovery")
                .setSubtitle("Confirm your Android screen lock to end this session")
                .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build().authenticate(signal, activity.mainExecutor,
                    object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) {
                            request = null
                            if (!signal.isCanceled && !activity.isDestroyed && !activity.isFinishing &&
                                result.authenticationType == android.hardware.biometrics.BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL &&
                                store.end(uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.END_PHRASE, sessionId)
                            ) onEnded()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            request = null
                        }
                    })
        }.isSuccess
        if (unavailable) request = null
    }) { Text("Recover with Android screen lock") }
    if (unavailable) Text("Android screen-lock recovery is unavailable. Emergency access and normal expiry remain available.")
}
