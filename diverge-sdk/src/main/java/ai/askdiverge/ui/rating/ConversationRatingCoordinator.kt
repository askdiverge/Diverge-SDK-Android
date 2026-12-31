package ai.askdiverge.ui.rating

import ai.askdiverge.domain.exception.ChatbotException
import ai.askdiverge.domain.usecase.RateConversationUseCase
import ai.askdiverge.ui.ChatbotUiStateHolder
import ai.askdiverge.ui.livechat.LivechatRatingModel
import ai.askdiverge.ui.state.ChatConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Offers a conversation rating when the visitor dismisses the sheet after sending a message, and
 * posts it to `POST /chat/rate`. Livechat CSAT stays on [ai.askdiverge.ui.livechat.LivechatRatingCoordinator].
 */
internal class ConversationRatingCoordinator(
    private val uiStateHolder: ChatbotUiStateHolder,
    private val rateConversationUseCase: RateConversationUseCase,
    private val scope: CoroutineScope,
    private val ratingEnabled: Boolean,
    private val hasVisitorMessage: () -> Boolean,
    private val isLivechatBlocking: () -> Boolean,
    private val livechatOwnsClose: () -> Boolean,
    private val onSessionExpired: () -> Unit,
    private val onReadyToDismiss: () -> Unit
) {

    /**
     * The visitor rated, or skipped with no score left unsent, this ViewModel lifetime, so the
     * prompt is not offered again.
     */
    private var isDone = false

    private var submitJob: Job? = null

    /** The draft the visitor backed out of, comment included; the next dismiss shows it again. */
    private var parkedDraft: LivechatRatingModel? = null

    private val prompt = RatingPrompt(
        read = { uiStateHolder.uiState.value.conversationRating },
        write = uiStateHolder::setConversationRating,
        submit = ::send
    )

    /**
     * @return true when the host may dismiss now; false when the rating dialog was shown instead
     * (or is already showing).
     */
    fun onDismissRequested(): Boolean {
        if (uiStateHolder.uiState.value.conversationRating != null) return false
        if (!shouldOffer()) return true
        begin()
        return false
    }

    fun selectScore(score: Int) {
        prompt.selectScore(score)
    }

    fun setComment(value: String) {
        prompt.setComment(value)
    }

    fun send() {
        prompt.send()
    }

    fun send(
        score: Int,
        feedback: String?
    ) {
        val submitting = prompt.beginSubmitting(score = score, feedback = feedback) ?: return
        submitJob?.cancel()
        submitJob = scope.launch {
            // The visitor can leave the chat while the rating is on its way, which ends [scope] when
            // the host drops the chat; the rating still arrives. Its result is of no use then, nor
            // after [clear].
            val result = withContext(NonCancellable) {
                rateConversationUseCase(rating = score, feedback = feedback)
            }
            ensureActive()
            // The visitor left the prompt while the rating was on its way, and the host was told
            // to dismiss then.
            val isPromptOpen = uiStateHolder.uiState.value.conversationRating != null
            result
                .onSuccess {
                    isDone = true
                    prompt.drop()
                    if (isPromptOpen) onReadyToDismiss()
                }
                .onFailure { error ->
                    when (error) {
                        is ChatbotException.SessionExpired,
                        is ChatbotException.NoTokenAvailable -> {
                            // Expiry clears this coordinator, which cancels submitJob; detach
                            // this job first so the rest of this branch still runs.
                            submitJob = null
                            prompt.drop()
                            if (isPromptOpen) onReadyToDismiss()
                            onSessionExpired()
                        }
                        else -> {
                            if (isPromptOpen) {
                                uiStateHolder.setConversationRating(submitting.markFailed())
                            }
                        }
                    }
                }
        }
    }

    /**
     * Skip: nothing is posted, then host dismiss. A score that was picked and not stored, on the
     * comment step or after a failed send, leaves the rating open, so a later dismiss asks again
     * with a new draft. Otherwise there is no prompt again this ViewModel lifetime; a rating
     * already on its way finishes in the background.
     */
    fun skip() {
        val phase = uiStateHolder.uiState.value.conversationRating?.phase
        val hasUnstoredScore = phase is LivechatRatingModel.Phase.Feedback ||
            phase is LivechatRatingModel.Phase.Failed
        if (!hasUnstoredScore) {
            isDone = true
        }
        prompt.drop()
        onReadyToDismiss()
    }

    /**
     * Back or a tap beside the dialog: closes the prompt, keeps the chat open and the draft. Once
     * a rating is on its way the visitor has rated, so the chat closes as it does on [skip].
     */
    fun cancel() {
        val current = uiStateHolder.uiState.value.conversationRating ?: return
        if (current.isSubmitting) {
            skip()
            return
        }
        parkedDraft = current
        prompt.drop()
    }

    /**
     * A send failed. A prompt that was offered for that message alone is closed and the chat
     * stays open, so a later dismiss asks again; one whose rating is on its way stays.
     */
    fun onVisitorMessageFailed() {
        val current = uiStateHolder.uiState.value.conversationRating ?: return
        if (current.isSubmitting || hasVisitorMessage()) return
        prompt.drop()
    }

    /**
     * The sheet was presented afresh: a prompt an earlier presentation left open is closed
     * without a host dismiss. An unsent draft is dropped, so a later dismiss asks again; a rating
     * on its way finishes in the background as it does on [skip].
     */
    fun onNewPresentation() {
        val current = uiStateHolder.uiState.value.conversationRating ?: return
        if (current.isSubmitting) {
            isDone = true
        }
        prompt.drop()
    }

    /**
     * Clears the draft, a parked one and [isDone]: the conversation was reset or deleted, or its
     * session expired or was replaced by the host.
     */
    fun clear() {
        submitJob?.cancel()
        submitJob = null
        isDone = false
        parkedDraft = null
        prompt.drop()
    }

    private fun shouldOffer(): Boolean {
        if (!ratingEnabled) return false
        if (isDone) return false
        if (!hasVisitorMessage()) return false
        if (isLivechatBlocking()) return false
        if (livechatOwnsClose()) return false
        val state = uiStateHolder.uiState.value
        if (state.session.connectionState !is ChatConnectionState.Ready) return false
        // The conversation on screen is being replaced.
        if (state.isResettingConversation || state.isDeletingChatData) return false
        return true
    }

    private fun begin() {
        uiStateHolder.setConversationRating(parkedDraft ?: LivechatRatingModel())
        parkedDraft = null
    }
}
