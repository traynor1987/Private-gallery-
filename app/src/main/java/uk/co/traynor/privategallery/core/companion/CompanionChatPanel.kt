package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import uk.co.traynor.privategallery.home2.openCompanionScheduledReminder
import uk.co.traynor.privategallery.intelligence.ASSISTANT_QUESTION_LIMIT
import uk.co.traynor.privategallery.intelligence.ConversationMemoryCodec
import uk.co.traynor.privategallery.intelligence.IntelligenceExchange

/**
 * Actual private conversation surface in the bounded native overlay. The host
 * supplies only metadata-only incoming controls, never protected message text.
 * Header and composer stay outside the single scroll area. The host remains
 * responsible for window permissions, keyboard resizing and foreground gates.
 */
internal class CompanionChatPanel(
    private val context: Context,
    private val content: LinearLayout,
    private val width: Int,
    height: Int,
    private val chat: CompanionChat,
    scope: CoroutineScope,
    private val mayAct: () -> Boolean,
    private val closeAfterTransfer: () -> Unit,
    private val onMinimize: (() -> Unit)? = null,
    private val onVoiceRequested: (() -> Unit)? = null,
    private val menuActions: List<Pair<String, () -> Unit>> = emptyList(),
    private val leadingContent: View? = null,
    private val contextLabel: String? = null,
) {
    private val ink = CompanionPresentation.ink
    private val muted = CompanionPresentation.muted
    private val teal = CompanionPresentation.primary
    private val card = CompanionPresentation.card
    private val bubbleBlue = CompanionPresentation.novaBubble
    private val ownerBlue = CompanionPresentation.ownerBubble
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    private fun rounded(color: Int, radius: Int = 14, border: Int? = null) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        border?.let { setStroke(dp(1), it) }
    }
    private fun authorised() = mayAct() && chat.active()
    private var settingsShown = false
    private var menuSection = CompanionMenuSection.ROOT
    private var displayedCount = 0
    private var draftIdentity: CompanionReminderDraft? = null
    private var draftTitle = ""
    private var draftDate = ""
    private var draftTime = ""
    private var editingReminder = false

    private fun label(value: String, color: Int = ink, size: Float = 14f, bold: Boolean = false) =
        TextView(context).apply {
            text = value
            setTextColor(color)
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setTextIsSelectable(false)
        }
    private fun control(value: String, description: String? = null, primary: Boolean = false,
                        action: () -> Unit): Button = Button(context).apply {
        text = value
        description?.let { contentDescription = it }
        isAllCaps = false
        setTextColor(if (primary) CompanionPresentation.onPrimary else ink)
        textSize = 13f
        minWidth = dp(44); minimumWidth = dp(44)
        minHeight = dp(48); minimumHeight = dp(48)
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = rounded(if (primary) teal else card)
        setOnClickListener { action() }
    }
    private fun Button.glyph(glyph: CompanionPresentation.Glyph, primary: Boolean = false): Button = apply {
        text = ""
        setPadding(dp(12), dp(12), dp(12), dp(12))
        val icon = CompanionPresentation.icon(glyph, if (primary) CompanionPresentation.onPrimary else ink)
        icon.setBounds(0, 0, dp(24), dp(24))
        setCompoundDrawablesRelative(icon, null, null, null)
        gravity = Gravity.CENTER
        background = rounded(if (primary) teal else Color.TRANSPARENT, 24)
    }
    private val menu = control("⋯", "Companion options") {
        if (authorised()) {
            settingsShown = !settingsShown
            menuSection = CompanionMenuSection.ROOT
            if (settingsShown) chat.refreshCloudConsent()
            render(chat.current.value, forceBottom = !settingsShown)
            if (settingsShown) scroll.post { if (settingsShown && authorised()) scroll.scrollTo(0, 0) }
        }
    }.glyph(CompanionPresentation.Glyph.MENU)
    private val output = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(4), 0, dp(4))
    }
    private val scroll = ScrollView(context).apply {
        isFillViewport = true
        clipToPadding = false
        // A bounded window allocates spare space to the conversation, not the composer.
        // The existing viewport parameter is retained as a practical measurement fallback.
        minimumHeight = minOf(height, dp(120))
        addView(output)
    }
    private val input = EditText(context).apply {
        hint = "Ask Nova…"
        setTextColor(ink)
        setHintTextColor(muted)
        setTextSize(14f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        filters = arrayOf(InputFilter.LengthFilter(ASSISTANT_QUESTION_LIMIT))
        maxLines = 2
        minimumHeight = dp(56)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = rounded(Color.TRANSPARENT, radius = CompanionPresentation.inputRadius, border = CompanionPresentation.border)
    }
    private val microphone = control("Mic",
        if (onVoiceRequested == null) "Voice available on Nova Home, not in this app" else "Voice input") {
        if (canStartVoice(chat.current.value)) onVoiceRequested?.invoke()
    }.glyph(CompanionPresentation.Glyph.MIC)
    private val send = control("Ask Nova", "Send to Nova", primary = true) {
        if (authorised() && canEnter(chat.current.value)) {
            val text = input.text.toString()
            if (text.isNotBlank()) {
                input.text.clear()
                settingsShown = false
                menuSection = CompanionMenuSection.ROOT
                chat.send(text)
            }
        }
    }.glyph(CompanionPresentation.Glyph.SEND, primary = true)
    private val job: Job
    init {
        val heading = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(4))
            val avatar = View(context).apply {
                background = CompanionOverlayOrb(animate = false)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(avatar, LinearLayout.LayoutParams(dp(CompanionPresentation.headerOrb), dp(CompanionPresentation.headerOrb)).apply { marginEnd = dp(8) })
            val titles = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(label("Nova Companion", size = 16f, bold = true))
                addView(label(listOfNotNull("Private chat", contextLabel).joinToString(" · "), teal, 12f).apply {
                    maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                })
            }
            addView(titles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(menu, LinearLayout.LayoutParams(dp(48), dp(48)))
            onMinimize?.let { minimise ->
                addView(control("−", "Minimise Nova") { chat.minimizeWhenSettled(minimise) }.glyph(CompanionPresentation.Glyph.MINIMIZE), LinearLayout.LayoutParams(dp(48), dp(48)))
            }
        }
        val composer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(3), dp(4), dp(2))
            addView(microphone, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4); marginEnd = dp(4)
            })
            addView(send, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        content.addView(heading, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        content.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        content.addView(composer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        input.doAfterTextChanged { microphone.isEnabled = canStartVoice(chat.current.value) }
        render(chat.current.value)
        job = scope.launch {
            chat.current.collect { state -> render(state) }
        }
    }

    private fun canEnter(state: CompanionChat.State) = authorised() && state.memoryReady &&
        !state.memorySaving && !state.busy && state.review == null

    private fun canStartVoice(state: CompanionChat.State) = onVoiceRequested != null &&
        canEnter(state) && state.reminder == null && input.text.length < ASSISTANT_QUESTION_LIMIT - 1

    private fun text(value: String, into: LinearLayout = output, color: Int = ink, bold: Boolean = false) {
        into.addView(label(value, color, bold = bold).apply {
            setPadding(dp(8), dp(5), dp(8), dp(5))
        })
    }
    private fun button(value: String, into: LinearLayout = output, primary: Boolean = false,
                       enabled: Boolean = true, act: () -> Unit) {
        into.addView(control(value, primary = primary) {
            if (enabled && authorised()) act()
        }.apply { isEnabled = enabled }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
    }
    private fun grouped(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(6), dp(6), dp(6))
        background = rounded(card, 14, Color.rgb(64, 88, 104))
        output.addView(this, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
    }
    private fun bubble(value: String, owner: Boolean) {
        val available = (width - 2 * dp(CompanionPresentation.panelPadding)).coerceAtLeast(dp(120))
        val view = label(value).apply {
            setPadding(dp(CompanionPresentation.bubblePadding), dp(CompanionPresentation.bubblePadding),
                dp(CompanionPresentation.bubblePadding), dp(CompanionPresentation.bubblePadding))
            background = rounded(if (owner) ownerBlue else bubbleBlue, CompanionPresentation.bubbleRadius)
        }
        if (owner) output.addView(view, LinearLayout.LayoutParams((available * .82f).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END
            setMargins(0, dp(4), 0, dp(4))
        }) else {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                addView(View(context).apply {
                    background = CompanionOverlayOrb(animate = false)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(dp(CompanionPresentation.bubbleOrb), dp(CompanionPresentation.bubbleOrb)).apply {
                    marginEnd = dp(8)
                })
                addView(view, LinearLayout.LayoutParams(
                    ((available - dp(36)) * .88f).toInt().coerceAtLeast(dp(76)),
                    LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            output.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(4), 0, dp(4)) })
        }
    }

    private fun reminder(draft: CompanionReminderDraft) {
        if (draftIdentity !== draft) {
            draftIdentity = draft
            draftTitle = draft.title
            draftDate = draft.date?.toString().orEmpty()
            draftTime = draft.time?.toString().orEmpty()
            editingReminder = draftTitle.isBlank() || draftDate.isBlank() || draftTime.isBlank()
        }
        val form = grouped()
        text("Reminder", form, teal, bold = true)
        if (!editingReminder) {
            text(draftTitle, form, bold = true)
            text("$draftDate · $draftTime", form, muted)
            button("Edit", form) {
                editingReminder = true
                render(chat.current.value, forceBottom = true)
            }
        } else {
            fun field(label: String, value: String, limit: Int, update: (String) -> Unit) {
                form.addView(EditText(context).apply {
                    hint = label; setText(value)
                    contentDescription = label
                    setTextColor(ink); setHintTextColor(muted)
                    setSingleLine(true)
                    filters = arrayOf(InputFilter.LengthFilter(limit))
                    imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                    doAfterTextChanged { update(it?.toString().orEmpty()) }
                })
            }
            field("Title", draftTitle, 200) { draftTitle = it }
            field("Date (YYYY-MM-DD)", draftDate, 10) { draftDate = it }
            field("Time (HH:MM)", draftTime, 5) { draftTime = it }
        }
        text("Unlock Nova Space to save the scheduled reminder. Nothing is saved yet.", form, muted)
        button("Add reminder", form, primary = true) {
            val exact = CompanionReminderDraft.confirmed(draftTitle, draftDate, draftTime)
            if (exact == null) {
                editingReminder = true
                render(chat.current.value, forceBottom = true)
                Toast.makeText(context, "Choose an unambiguous future date and time.", Toast.LENGTH_SHORT).show()
            } else if (openCompanionScheduledReminder(context, exact) {
                    authorised() && !chat.current.value.memorySaving && chat.current.value.reminder === draft
                }) {
                chat.clearReminder()
                closeAfterTransfer()
            } else {
                Toast.makeText(context, "Could not open secure confirmation. Nothing was saved.", Toast.LENGTH_SHORT).show()
            }
        }
        button("Dismiss", form) { chat.clearReminder() }
    }

    private fun render(state: CompanionChat.State, forceBottom: Boolean = false) {
        val act = authorised()
        val wasNearBottom = scroll.scrollY >= (output.height - scroll.height - dp(40)).coerceAtLeast(0)
        val previousScroll = scroll.scrollY
        val shouldScroll = forceBottom || (act && wasNearBottom) || state.exchanges.size > displayedCount
        displayedCount = state.exchanges.size
        output.removeAllViews()
        menu.contentDescription = if (settingsShown) "Hide Companion options" else "Companion options"
        menu.isEnabled = act && !state.busy && !state.memorySaving
        send.isEnabled = canEnter(state)
        input.isEnabled = send.isEnabled
        microphone.isEnabled = canStartVoice(state)
        if (!act) {
            // Never render a previous private transcript after authority loss.
            input.text.clear()
            settingsShown = false
            menuSection = CompanionMenuSection.ROOT
            draftIdentity = null; draftTitle = ""; draftDate = ""; draftTime = ""
            bubble(if (state.anotherPanelOpen) "Another Nova Companion panel is open. Minimise it and reopen this one."
                else "Hi — what can I help with?", owner = false)
            return
        }
        if (settingsShown) {
            renderSettings(state)
            return
        }
        if (state.memorySaving) text("Checking encrypted chat memory…", color = muted)
        if (state.memoryError) text("Chat memory could not be verified. Reopen to check saved history.", color = muted)
        if (state.exchanges.isEmpty() && state.localResult == null && state.review == null && !state.busy)
            bubble("Hi — what can I help with?", owner = false)
        state.exchanges.forEach { exchange ->
            bubble("You: ${exchange.question}", owner = true)
            bubble("Nova: ${exchange.answer}", owner = false)
        }
        chat.visibleLocalResult()?.let { exchange ->
            bubble("You: ${exchange.question}", owner = true)
            bubble("Nova: ${exchange.answer}", owner = false)
            if (state.localPrimaryIntent != null) button("Review in authenticated Nova Space") {
                if (chat.openLocalPrimary()) closeAfterTransfer()
            }
        }
        // The host maintains this metadata-only marker and exact review lease.
        // Reattaching does not change its visibility or extend the lease.
        leadingContent?.let { marker ->
            (marker.parent as? ViewGroup)?.removeView(marker)
            output.addView(marker)
        }
        state.reminder?.takeIf { !state.memorySaving }?.let(::reminder)
        if (state.reminder == null) {
            draftIdentity = null; draftTitle = ""; draftDate = ""; draftTime = ""
        }
        chat.visibleReview()?.let { review ->
            val confirmation = grouped()
            text("Review cloud request", confirmation, teal, bold = true)
            text("Send exactly this text to ${review.choice.provider.dataRecipients}? Paid limits apply.", confirmation, muted)
            if (review.messageEpoch != null)
                text("Private message context: the exact authorised captured content shown below and your question will be sent to this provider. The answer stays out of saved chat history.", confirmation, muted)
            else text("Cloud chat: ${review.consentStatus.label}. Only this reviewed question and eligible earlier cloud chat are shared. Local records stay on this device.", confirmation, muted)
            text(review.payload, confirmation)
            button(if (review.messageEpoch != null) "Send message context to AI" else "Confirm send", confirmation, primary = true) { chat.approve(review) }
            if (chat.canGrantCloud(review, CompanionCloudConsentPolicy.Mode.ALLOW_ONE_HOUR))
                button("Allow for one hour & send", confirmation) { chat.approve(review, CompanionCloudConsentPolicy.Mode.ALLOW_ONE_HOUR) }
            if (chat.canGrantCloud(review, CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW))
                button("Always allow & send", confirmation) { chat.approve(review, CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW) }
            if (review.messageEpoch == null)
                text("Confirm send allows this request once if no active recurring grant exists. Recurring grants still require exact send confirmation; provider access and spending limits remain active.", confirmation, muted)
            else {
                text("Message-context permission: ${review.capturedConsentStatus?.label ?: "Unavailable"}. Ordinary chat consent cannot approve captured messages.", confirmation, muted)
                val sourceNames = review.capturedSources.map { source -> when (source) {
                    "MAIN_WHATSAPP" -> "Main WhatsApp"
                    "DUAL_MESSENGER" -> "Friends WhatsApp"
                    "FACEBOOK_MESSENGER" -> "Messenger"
                    "DEVICE_MESSAGES" -> "SMS"
                    else -> "Unknown source"
                } }.joinToString(", ")
                text("Recurring permission covers explicit latest, source-selected and uniquely named-conversation requests across your currently authorised sources: $sourceNames. Only eligible retained captures from one conversation are included, not the original app's full history. No background analysis, unapproved accounts, concealed chats, or Hidden Space. Revoke in AI & memory.", confirmation, muted)
                if (chat.canGrantCapturedContext(review, CompanionCloudConsentPolicy.Mode.ALLOW_ONE_HOUR))
                    button("Allow message AI for one hour & send", confirmation) { chat.approve(review, CompanionCloudConsentPolicy.Mode.ALLOW_ONE_HOUR) }
                if (chat.canGrantCapturedContext(review, CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW))
                    button("Always allow these message sources & send", confirmation) { chat.approve(review, CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW) }
            }
            button("Cancel send", confirmation) { chat.cancelReview() }
        }
        if (state.busy) {
            text("Waiting for Nova…", color = muted)
            button("Cancel request") { chat.cancelRequest() }
        }
        scroll.post {
            if (!authorised()) return@post
            if (shouldScroll) scroll.smoothScrollTo(0, output.height)
            else scroll.scrollTo(0, previousScroll)
        }
    }

    private fun showSection(section: CompanionMenuSection) {
        if (!authorised()) return
        menuSection = section
        render(chat.current.value)
        scroll.scrollTo(0, 0)
        scroll.post { if (settingsShown && menuSection == section && authorised()) scroll.scrollTo(0, 0) }
    }

    private fun renderSettings(state: CompanionChat.State) {
        val options = grouped()
        if (menuSection != CompanionMenuSection.ROOT) {
            button("‹  Companion options", options) { showSection(CompanionMenuSection.ROOT) }
            text(menuSection.label, options, teal, bold = true)
        }
        when (menuSection) {
            CompanionMenuSection.ROOT -> {
                text(CompanionMenuSection.ROOT.label, options, teal, bold = true)
                if (canEnter(state) && (state.exchanges.isNotEmpty() || state.localResult != null))
                    button("New chat", options) { settingsShown = false; chat.newChat() }
                listOf(CompanionMenuSection.PERMISSIONS, CompanionMenuSection.AI_MEMORY,
                    CompanionMenuSection.FLOATING, CompanionMenuSection.TOOLS).forEach { section ->
                    options.addView(control("${section.glyph}   ${section.label}   ›", section.label) {
                        showSection(section)
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        .apply { setMargins(dp(4), dp(3), dp(4), dp(3)) })
                }
            }
            CompanionMenuSection.PERMISSIONS -> {
                text("Local data access · independent of message AI sharing consent", options, teal, bold = true)
                state.localAccessNotice?.let {
                    text(it, options, muted)
                    state.localFailedAccess?.let { failed ->
                        button(if (failed == CompanionLocalData.Access.LATEST_MESSAGE) "Retry revoking message access"
                            else "Retry revoking this local access", options) { chat.setLocalAccess(failed, false) }
                    }
                }
                CompanionLocalData.Access.entries.forEach { access ->
                    val enabled = chat.localAccessEnabled(access)
                    // Match the Home switches; setting a switch grants no cloud authority.
                    options.addView(Switch(context).apply {
                        this.text = access.label
                        setTextColor(ink)
                        isChecked = enabled
                        isEnabled = canEnter(state)
                        setOnCheckedChangeListener { _, checked ->
                            if (authorised() && canEnter(chat.current.value)) chat.setLocalAccess(access, checked)
                        }
                        setPadding(dp(8), dp(6), dp(8), dp(6))
                        minimumHeight = dp(48)
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                }
            }
            CompanionMenuSection.AI_MEMORY -> {
                text(chat.providerTitle(), options, bold = true)
                text(state.connectionStatus, options, muted)
                // Keep the dedicated connection control in place while the independent
                // initial configuration read is finishing. It must not start another check.
                button("Check connection", options,
                    enabled = !state.checkingConnection && !state.busy && state.review == null) {
                    chat.checkConnection()
                }
                text("Cloud chat consent · separate from automatic and historical message analysis", options, teal, bold = true)
                text(state.cloudConsentStatus?.label ?: "Consent status unavailable", options, muted)
                state.cloudConsentNotice?.let { text(it, options, muted) }
                if (!state.busy && state.review == null &&
                    state.cloudConsentStatus != CompanionCloudConsentPolicy.Status.UNAVAILABLE)
                    button("Ask every time", options) { chat.changeCloudConsent(CompanionCloudConsentPolicy.Mode.ASK_EVERY_TIME) }
                button("Revoke cloud consent", options) { chat.changeCloudConsent(CompanionCloudConsentPolicy.Mode.REVOKED) }
                text("Incoming message AI readiness", options, teal, bold = true)
                text(state.incomingConnectionStatus, options, muted)
                button("Check message AI readiness", options,
                    enabled = !state.checkingIncomingConnection && !state.busy && state.review == null) {
                    chat.checkIncomingConnection()
                }
                text("Message AI · captured context sharing", options, teal, bold = true)
                text(state.capturedConsentStatus?.label ?: "Consent status unavailable", options, muted)
                state.capturedConsentNotice?.let { text(it, options, muted) }
                text("Choose Always Allow on the first eligible message AI review to skip repeated confirmation for explicit latest, source-selected and uniquely named-conversation owner questions. Automatic notification analysis has its own consent.", options, muted)
                if (!state.busy && state.review == null &&
                    state.capturedConsentStatus != CompanionCloudConsentPolicy.Status.UNAVAILABLE)
                    button("Ask every time for message AI", options) { chat.changeCapturedConsent(CompanionCloudConsentPolicy.Mode.ASK_EVERY_TIME) }
                button("Revoke message AI permission", options) { chat.changeCapturedConsent(CompanionCloudConsentPolicy.Mode.REVOKED) }
                if (canEnter(state)) {
                    if (state.memoryId == null) {
                        text("Optional: remember future chats on this device, shared with Home Ask Nova. Separate from Nova Space history. Backup requires separate Nova Space opt-in.", options, muted)
                        button("Remember future chats", options) { chat.enableMemory() }
                        if (state.memoryError) button("Delete saved launcher chat", options) { chat.disableMemory() }
                    } else {
                        text("Remembering up to ${ConversationMemoryCodec.LIMIT} exchanges on this device. Up to ${ConversationMemoryCodec.CONTEXT_LIMIT} earlier exchanges may be included after exact review.", options, muted)
                        button("Turn off & delete memory", options) { chat.disableMemory() }
                    }
                }
            }
            CompanionMenuSection.FLOATING -> {
                if (menuActions.isEmpty())
                    text("Open the dedicated Floating Companion settings on Nova Home.", options, muted)
                menuActions.forEach { (name, action) -> button(name, options, act = action) }
            }
            CompanionMenuSection.TOOLS -> {
                if (canEnter(state) && state.reminder == null)
                    button("Create reminder here", options) { settingsShown = false; chat.newReminder() }
                if (onVoiceRequested == null)
                    text("Voice input is available on Nova Home. This outside panel never records audio.", options, muted)
                else text("Voice opens a private foreground screen for on-device transcription. Returning only edits your draft; sending requires separate review.", options, muted)
            }
        }
    }

    /** Owner-entered draft only, and only from an active editable panel. */
    fun draftForVoice(): String? = if (canStartVoice(chat.current.value)) input.text.toString() else null

    fun restore(volatile: List<IntelligenceExchange>, voiceDraft: String? = null) {
        chat.restoreRemembered(volatile)
        if (voiceDraft != null && authorised()) {
            input.setText(voiceDraft.take(ASSISTANT_QUESTION_LIMIT))
            input.setSelection(input.text.length)
        }
    }
    fun retire(): List<IntelligenceExchange> {
        val current = chat.current.value
        val exchanges = current.takeIf { chat.active() && it.memoryReady && !it.memorySaving && it.memoryId == null }
            ?.exchanges.orEmpty()
        job.cancel()
        input.text.clear()
        draftIdentity = null; draftTitle = ""; draftDate = ""; draftTime = ""
        output.removeAllViews()
        chat.retire()
        return exchanges
    }
}
