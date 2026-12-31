package ai.askdiverge.ui

import ai.askdiverge.domain.model.Config
import ai.askdiverge.domain.model.banner.ChatBanner
import ai.askdiverge.domain.model.form.ConversationForm
import ai.askdiverge.domain.trimToNull
import ai.askdiverge.ui.attachment.PendingComposerAttachment
import ai.askdiverge.ui.form.FormSubmissionModel
import ai.askdiverge.ui.form.WaitingFormModel
import ai.askdiverge.ui.livechat.LivechatRatingModel
import ai.askdiverge.ui.model.ChatBubbleSender
import ai.askdiverge.ui.model.ChatBubbleUiModel
import ai.askdiverge.ui.model.SenderAvatar
import ai.askdiverge.ui.model.mapper.mapToUi
import ai.askdiverge.ui.model.message.MessageRoleUiModel
import ai.askdiverge.ui.model.message.part.MessagePartUiModel
import ai.askdiverge.ui.state.ChatConnectionState
import ai.askdiverge.ui.state.ChatbotUiState
import ai.askdiverge.ui.state.LivechatUiState
import ai.askdiverge.ui.state.PendingBotMessageState
import ai.askdiverge.ui.state.PrivacyExportNotice
import ai.askdiverge.ui.state.SheetType
import ai.askdiverge.ui.state.SnackbarState
import ai.askdiverge.ui.state.SnackbarType
import androidx.compose.ui.text.font.FontFamily
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Sole owner and writer of [ChatbotUiState]. The ViewModel keeps the asynchronous orchestration
 * (coroutines, use cases, pagination) and translates outcomes into the semantic calls below; this
 * holder only reduces state.
 */
internal class ChatbotUiStateHolder {

    private val _uiState = MutableStateFlow(ChatbotUiState())
    val uiState: StateFlow<ChatbotUiState> = _uiState.asStateFlow()

    // Wipes the chat back to a clean "connecting" state. This is for first open only.
    // A restart goes through onRestartStarted() instead, which keeps
    // the config-derived session fields so /config does not
    // have to be re-fetched. Dismissed banners stay hidden for the ViewModel's lifetime, and the
    // font stays until the new config's has loaded, so a reconnect does not flash the host's.
    fun onConnectionStarted() {
        _uiState.update {
            ChatbotUiState(
                dismissedBannerFingerprints = it.dismissedBannerFingerprints,
                dashboardFont = it.dashboardFont
            )
        }
    }

    fun onConfigLoaded(config: Config) {
        _uiState.update {
            it.copy(
                session = it.session.copy(
                    connectionState = ChatConnectionState.Ready,
                    assistantName = config.display.name,
                    avatarUrl = config.display.avatarUrl.orEmpty(),
                    welcomeMessage = config.display.welcomeMessage.orEmpty(),
                    subtitle = config.display.subtitle?.mapToUi(),
                    privacyPolicyUrl = config.display.privacyPolicyUrl
                ),
                theme = config.theme,
                livechat = it.livechat.copy(config = config.livechat)
            )
        }
    }

    fun setDashboardFont(font: FontFamily?) {
        _uiState.update { it.copy(dashboardFont = font) }
    }

    fun setBanners(banners: List<ChatBanner>) {
        _uiState.update { it.copy(banners = banners) }
    }

    fun dismissBanner(banner: ChatBanner) {
        _uiState.update {
            it.copy(
                dismissedBannerFingerprints = it.dismissedBannerFingerprints + banner.contentFingerprint
            )
        }
    }

    fun onConnectionError(message: String) {
        _uiState.update {
            it.copy(session = it.session.copy(connectionState = ChatConnectionState.Error(message = message)))
        }
    }

    fun onRestartStarted() {
        _uiState.update {
            it.copy(session = it.session.copy(connectionState = ChatConnectionState.Restarting))
        }
    }

    fun onRestartFinished() {
        _uiState.update {
            it.copy(
                session = it.session.copy(connectionState = ChatConnectionState.Ready),
                pendingBotMessage = PendingBotMessageState.None,
                conversation = emptyList(),
                formModels = emptyMap(),
                pendingAttachments = emptyList(),
                lastMessageId = null,
                isResettingConversation = false
            )
        }
    }

    // The chat data is already gone at this point, so the conversation is cleared like a successful
    // restart. Only the session is missing, which leaves the connection in Error rather than Ready,
    // so the retry screen is shown. snackbarState is deliberately left untouched: the
    // onDeleteChatDataSucceeded() snackbar set just before this is the only place the user learns
    // that the delete itself worked, and the error screen already reports the missing session.
    fun onRestartFailed(message: String) {
        _uiState.update {
            it.copy(
                session = it.session.copy(connectionState = ChatConnectionState.Error(message = message)),
                pendingBotMessage = PendingBotMessageState.None,
                conversation = emptyList(),
                formModels = emptyMap(),
                lastMessageId = null,
                isResettingConversation = false
            )
        }
    }

    // The optimistic messages stay on screen until the reloaded history has loaded them, so a
    // reload that fails leaves the conversation in place. Form drafts stay — history may re-show
    // the same part_ids, and wiping them would lose an in-progress fill on a stale open.
    fun onHistoryReloaded(latestMessageId: String?) {
        _uiState.update {
            it.copy(
                conversationIdsAwaitingHistory = it.conversationIdsAwaitingHistory +
                    it.conversation.map { message -> message.id },
                lastMessageId = latestMessageId
            )
        }
    }

    // The reloaded history now shows the messages that were on screen when the reload started, so
    // they are dropped and the history is their only source. Messages sent since then stay.
    fun onHistoryRefreshLoaded() {
        _uiState.update {
            it.copy(
                conversation = it.conversation.filterNot { message ->
                    message.id in it.conversationIdsAwaitingHistory
                },
                conversationIdsAwaitingHistory = emptySet()
            )
        }
    }

    fun onLastMessageReceived(messageId: String?) {
        _uiState.update { it.copy(lastMessageId = messageId) }
    }

    // The token the conversation was bound to is gone, so the chat drops to the retry screen.
    // Privacy & Data closes with it, since its export needs the session.
    fun onSessionExpired() {
        _uiState.update {
            it.copy(
                session = it.session.copy(connectionState = ChatConnectionState.SessionExpired),
                pendingBotMessage = PendingBotMessageState.None,
                conversation = emptyList(),
                formModels = emptyMap(),
                lastMessageId = null,
                activeSheet = it.activeSheet.takeUnless { sheet -> sheet == SheetType.Privacy },
                isExportingChatData = false,
                // The visitor session ended, so any livechat session ended with it.
                livechat = LivechatUiState(config = it.livechat.config)
            )
        }
    }

    fun onInputChanged(text: String) {
        _uiState.update { it.copy(inputMessage = text) }
    }

    // The user message is shown optimistically before the request goes out, and the draft is cleared
    // unless [clearComposer] is false (suggestion-card sends leave the composer draft alone).
    // pendingBotMessage starts fresh rather than copying the previous one, so hasStartedReplying
    // doesn't carry over and gate the typing bubble out of future replies.
    // [messages] are newest-first (images then text) so reverseLayout keeps send order.
    fun onSendStarted(
        messages: List<ChatBubbleUiModel>,
        clearComposer: Boolean
    ) {
        if (messages.isEmpty()) return
        _uiState.update {
            it.copy(
                inputMessage = if (clearComposer) "" else it.inputMessage,
                pendingAttachments = if (clearComposer) emptyList() else it.pendingAttachments,
                pendingBotMessage = PendingBotMessageState.AwaitingFirstPart,
                conversation = messages + it.conversation,
                messageToScrollTo = messages.first().id
            )
        }
    }

    // Brings the newest bubble into view, the way a send does.
    fun scrollToNewest() {
        val newest = _uiState.value.conversation.firstOrNull() ?: return
        _uiState.update { it.copy(messageToScrollTo = newest.id) }
    }

    // Takes the failed send's bubbles, and any reply that had started above them, back off the
    // screen and returns the draft to the input field. Other visitor bubbles stay: an earlier
    // livechat send was delivered, and one queued behind this send is still on its way.
    // restoredInput is null for a send that left the composer alone, which keeps what it holds.
    // serverMessage is null when the stream broke before the server could say why.
    fun onRetryableError(
        failedBubbleIds: Set<String>,
        restoredInput: String?,
        restoredAttachments: List<PendingComposerAttachment>,
        serverMessage: String? = null
    ) {
        _uiState.update { state ->
            val oldestFailed = state.conversation.indexOfLast { it.id in failedBubbleIds }
            val conversation = state.conversation.filterIndexed { index, bubble ->
                val partialReply = index < oldestFailed && bubble.role == MessageRoleUiModel.BOT
                bubble.id !in failedBubbleIds && !partialReply
            }
            state.copy(
                inputMessage = restoredInput ?: state.inputMessage,
                pendingAttachments = restoredAttachments + state.pendingAttachments,
                snackbarState = if (serverMessage != null) {
                    SnackbarState(
                        type = SnackbarType.StreamError,
                        text = serverMessage
                    )
                } else {
                    SnackbarState(type = SnackbarType.MessageSendFailed)
                },
                pendingBotMessage = PendingBotMessageState.None,
                conversation = conversation
            )
        }
    }

    // Returns messages a failed reset or delete kept from being sent. Text typed since is the draft
    // now, and stays as it is.
    fun onUnsentDraftReturned(
        text: String,
        attachments: List<PendingComposerAttachment>
    ) {
        _uiState.update { state ->
            if (state.inputMessage.isNotBlank()) return@update state
            state.copy(
                inputMessage = text,
                pendingAttachments = attachments + state.pendingAttachments
            )
        }
    }

    // A failed livechat send takes back only its own bubbles and returns its draft to the composer.
    // Sends queued after it keep theirs, and an assistant reply that started meanwhile, after the
    // agent closed the session, keeps its parts and goes on streaming.
    fun onLivechatSendFailed(
        failedBubbleIds: Set<String>,
        restoredInput: String?,
        restoredAttachments: List<PendingComposerAttachment>
    ) {
        _uiState.update { state ->
            state.copy(
                inputMessage = restoredInput ?: state.inputMessage,
                pendingAttachments = restoredAttachments + state.pendingAttachments,
                snackbarState = SnackbarState(type = SnackbarType.MessageSendFailed),
                conversation = state.conversation.filterNot { it.id in failedBubbleIds }
            )
        }
    }

    // Takes a send's bubbles back and leaves the input field and the snackbar as they are: the send
    // was cancelled, or the server's copy of the message is already on screen.
    fun onSendWithdrawn(bubbleIds: Set<String>) {
        _uiState.update { state ->
            state.copy(conversation = state.conversation.filterNot { it.id in bubbleIds })
        }
    }

    // The cap applies to picking, so a photo added after a failed send's restore never pushes one
    // of the restored photos out.
    fun addPendingAttachment(attachment: PendingComposerAttachment) {
        _uiState.update { state -> state.copy(pendingAttachments = state.pendingAttachments + attachment) }
    }

    fun removePendingAttachment(id: String) {
        _uiState.update { state ->
            state.copy(pendingAttachments = state.pendingAttachments.filterNot { it.id == id })
        }
    }

    fun onLivechatAttachmentsDropped() {
        _uiState.update {
            it.copy(
                pendingAttachments = emptyList(),
                snackbarState = SnackbarState(type = SnackbarType.LivechatAttachmentsDropped)
            )
        }
    }

    fun onScrolledToMessage() {
        _uiState.update { it.copy(messageToScrollTo = null) }
    }

    fun onSnackbarConsumed() {
        _uiState.update { it.copy(snackbarState = null) }
    }

    fun onSheetRequested(sheet: SheetType) {
        _uiState.update {
            it.copy(
                activeSheet = sheet,
                privacyExportNotice =
                    if (sheet == SheetType.Privacy) null else it.privacyExportNotice
            )
        }
    }

    fun onSheetDismissed() {
        _uiState.update {
            it.copy(
                activeSheet = null,
                isExportingChatData = false,
                privacyExportNotice = null
            )
        }
    }

    fun onExportRequested() {
        _uiState.update { it.copy(privacyExportNotice = null) }
    }

    fun onExportStarted() {
        _uiState.update {
            it.copy(isExportingChatData = true, privacyExportNotice = null)
        }
    }

    fun onExportSucceeded() {
        _uiState.update {
            it.copy(isExportingChatData = false, privacyExportNotice = PrivacyExportNotice.Saved)
        }
    }

    fun onExportFailed() {
        _uiState.update {
            it.copy(isExportingChatData = false, privacyExportNotice = PrivacyExportNotice.Failed)
        }
    }

    fun onExportUnavailable() {
        _uiState.update {
            it.copy(
                isExportingChatData = false,
                privacyExportNotice = PrivacyExportNotice.Unavailable
            )
        }
    }

    fun onReplyStreaming(parts: List<MessagePartUiModel>) {
        _uiState.update {
            it.copy(
                pendingBotMessage = PendingBotMessageState.Streaming(parts)
            )
        }
    }

    fun onReplyPartFinished(part: MessagePartUiModel) {
        _uiState.update {
            it.copy(
                conversation = listOf(
                    ChatBubbleUiModel(
                        sender = ChatBubbleSender.Bot(SenderAvatar.Session),
                        part = part,
                        id = UUID.randomUUID().toString()
                    )
                ) + it.conversation,
                pendingBotMessage = PendingBotMessageState.Streaming(parts = emptyList())
            )
        }
    }

    fun onReplyFinished() {
        _uiState.update { it.copy(pendingBotMessage = PendingBotMessageState.None) }
    }

    /** Prepends livechat bubbles (newest first) into the in-memory conversation. */
    fun onLivechatMessages(bubbles: List<ChatBubbleUiModel>) {
        if (bubbles.isEmpty()) return
        _uiState.update { state ->
            // A bubble already in the conversation keeps its place; the list's keys must stay unique.
            val shown = state.conversation.mapTo(HashSet()) { it.id }
            val fresh = bubbles.filter { it.id !in shown }
            if (fresh.isEmpty()) state else state.copy(conversation = fresh + state.conversation)
        }
    }

    fun onLivechatStatus(
        status: ai.askdiverge.domain.model.livechat.LivechatState.Status,
        agentDisplayName: String?,
        isAgentTyping: Boolean = false
    ) {
        _uiState.update {
            val dismissLeave = it.livechat.leaveAskedStatus != null &&
                it.livechat.leaveAskedStatus != status
            it.copy(
                livechat = it.livechat.copy(
                    status = status,
                    agentDisplayName = agentDisplayName.trimToNull(),
                    isAgentTyping = status == ai.askdiverge.domain.model.livechat.LivechatState.Status.ACTIVE &&
                        isAgentTyping,
                    leaveAskedStatus = if (dismissLeave) null else it.livechat.leaveAskedStatus
                )
            )
        }
    }

    fun onLivechatBusy(busy: Boolean) {
        _uiState.update { it.copy(livechat = it.livechat.copy(isBusy = busy)) }
    }

    fun onLivechatBootstrapping(bootstrapping: Boolean) {
        _uiState.update { it.copy(livechat = it.livechat.copy(isBootstrapping = bootstrapping)) }
    }

    fun onLivechatPromptSending(sending: Boolean) {
        _uiState.update { it.copy(livechat = it.livechat.copy(isPromptSending = sending)) }
    }

    fun setWaitingForm(model: WaitingFormModel?) {
        _uiState.update { it.copy(livechat = it.livechat.copy(waitingForm = model)) }
    }

    fun updateWaitingForm(transform: (WaitingFormModel) -> WaitingFormModel) {
        _uiState.update { state ->
            val current = state.livechat.waitingForm ?: return@update state
            state.copy(livechat = state.livechat.copy(waitingForm = transform(current)))
        }
    }

    fun setLivechatRating(model: LivechatRatingModel?) {
        _uiState.update { it.copy(livechat = it.livechat.copy(rating = model)) }
    }

    fun setConversationRating(model: LivechatRatingModel?) {
        _uiState.update { it.copy(conversationRating = model) }
    }

    fun onLivechatLeaveRequested(
        status: ai.askdiverge.domain.model.livechat.LivechatState.Status,
        isForReset: Boolean
    ) {
        _uiState.update {
            it.copy(
                livechat = it.livechat.copy(
                    leaveAskedStatus = status,
                    isLeaveAskedForReset = isForReset
                )
            )
        }
    }

    fun onLivechatLeaveDismissed() {
        _uiState.update { it.copy(livechat = it.livechat.copy(leaveAskedStatus = null)) }
    }

    fun onHumanAgentDeclined(partId: String) {
        _uiState.update {
            it.copy(
                livechat = it.livechat.copy(
                    declinedHumanAgentPartIds = it.livechat.declinedHumanAgentPartIds + partId
                )
            )
        }
    }

    fun onLivechatOfflineNotice() {
        _uiState.update {
            it.copy(snackbarState = SnackbarState(type = SnackbarType.LivechatOffline))
        }
    }

    /** A handover or close failed for a reason other than offline / session expiry. */
    fun onLivechatActionFailed() {
        _uiState.update {
            it.copy(snackbarState = SnackbarState(type = SnackbarType.LivechatActionFailed))
        }
    }

    fun onLivechatReset() {
        _uiState.update {
            it.copy(
                livechat = it.livechat.copy(
                    status = ai.askdiverge.domain.model.livechat.LivechatState.Status.INACTIVE,
                    agentDisplayName = null,
                    isAgentTyping = false,
                    waitingForm = null,
                    rating = null,
                    declinedHumanAgentPartIds = emptySet(),
                    isBootstrapping = false,
                    isBusy = false,
                    leaveAskedStatus = null,
                    // A local reset, not a read: the session is unknown until it is read again.
                    isStateKnown = false
                )
            )
        }
    }

    // The session has been read, or none can be open.
    fun onLivechatStateKnown() {
        _uiState.update { it.copy(livechat = it.livechat.copy(isStateKnown = true)) }
    }

    fun onDeleteChatDataStarted() {
        _uiState.update { it.copy(isDeletingChatData = true) }
    }

    fun onDeleteChatDataSucceeded() {
        _uiState.update {
            it.copy(
                isDeletingChatData = false,
                activeSheet = null,
                snackbarState = SnackbarState(type = SnackbarType.DeleteChatDataSucceeded)
            )
        }
    }

    fun onDeleteChatDataFailed() {
        _uiState.update {
            it.copy(
                isDeletingChatData = false,
                snackbarState = SnackbarState(type = SnackbarType.DeleteChatDataFailed)
            )
        }
    }

    fun onConversationResetStarted() {
        _uiState.update { it.copy(isResettingConversation = true) }
    }

    fun onConversationResetFailed() {
        _uiState.update {
            it.copy(
                session = it.session.copy(connectionState = ChatConnectionState.Ready),
                isResettingConversation = false,
                snackbarState = SnackbarState(type = SnackbarType.ConversationResetFailed)
            )
        }
    }

    /**
     * Creates a draft the first time [form] appears. Returns `true` when a thin custom form
     * still needs its definition fetched.
     */
    fun ensureForm(form: ConversationForm): Boolean {
        var needsHydration = false
        _uiState.update { state ->
            if (state.formModels.containsKey(form.partId)) return@update state
            val model = FormSubmissionModel(form = form)
            val kind = form.kind
            needsHydration = kind is ConversationForm.Kind.Custom && form.fields.isEmpty()
            state.copy(formModels = state.formModels + (form.partId to model))
        }
        return needsHydration
    }

    fun updateForm(
        partId: String,
        transform: (FormSubmissionModel) -> FormSubmissionModel?
    ) {
        _uiState.update { state ->
            val current = state.formModels[partId] ?: return@update state
            val next = transform(current) ?: return@update state
            state.copy(formModels = state.formModels + (partId to next))
        }
    }

    fun onPhotoAttachFailed() {
        _uiState.update { it.copy(snackbarState = SnackbarState(type = SnackbarType.PhotoAttachFailed)) }
    }

    fun onAttachmentOpenFailed() {
        _uiState.update { it.copy(snackbarState = SnackbarState(type = SnackbarType.AttachmentOpenFailed)) }
    }

    fun setEncodingAttachment(encoding: Boolean) {
        _uiState.update { it.copy(isEncodingAttachment = encoding) }
    }

    companion object {
        /**
         * Most photos the visitor can pick for one message to a live agent: attach is disabled at
         * the cap. A failed send's restored photos may exceed it, so none is lost.
         */
        const val MAX_PENDING_ATTACHMENTS = 8

        /**
         * Most photos in one message to the assistant: the backend gives the AI only a message's
         * first image, so the composer never offers more.
         */
        const val MAX_ASSISTANT_ATTACHMENTS = 1
    }
}
