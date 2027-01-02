package ai.askdiverge

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Host-app hooks the chatbot calls into. Implement this once and pass it to
 * ChatbotViewModel.factory().
 *
 * A [createNewToken] or [deleteChatData] under way when the chat is closed for good, such as with its
 * activity, is not cancelled: it runs to its end, so your backend and your stored token stay in step.
 */
interface ChatbotCallbacks {
    /**
     * Returns the visitor's current session token. Called when the chat has no token: when it
     * starts, after the API rejects its token (at once for the chat's configuration, otherwise on
     * Retry or the next open), after [sessionInvalidations] emits and after a successful
     * [deleteChatData]. Until the token expires (its `exp` claim, 7 days after it was issued),
     * return it, so the chat continues the visitor's conversation. Once it has expired, exchange it
     * with `POST /api/v1/chat/auth/reset`, which keeps the visitor and starts a new conversation;
     * when there is none, or `/auth/reset` answers 401 (more than 30 days past expiry, or after the
     * visitor's data was deleted), issue a new visitor with `POST /api/v1/chat/auth`. Store the new
     * token as the visitor's current one before returning it. A token the API refuses keeps the
     * chat on its error screen until this returns one the API accepts; with webhook delivery
     * configured for the chatbot, forget the stored token whose `sub` claim is the `visitor.id` of
     * a signed `visitor.data.deleted` event whose signature checks out.
     */
    suspend fun fetchToken(): Result<String>

    /**
     * Called when the visitor starts a new conversation. Exchange the current token with `POST
     * /api/v1/chat/auth/reset`, which keeps the visitor and starts an empty conversation, or issue
     * a new visitor with `POST /api/v1/chat/auth` when there is none or the exchange answers 401;
     * store the new token as the visitor's current one, so [fetchToken] returns it from then on,
     * and return it. The chatbot adopts the returned token and reconnects with it, so the
     * conversation restarts empty.
     */
    suspend fun createNewToken(): Result<String>

    /**
     * Deletes the visitor's chat data on the host backend, with `DELETE /api/v1/chat` and the
     * visitor's token as the bearer, which deletes only the visitor that token belongs to; if that
     * answers 401, exchange the token with `/auth/reset` and try once more with the new one. Once
     * the deletion succeeds, forget the stored token before returning: the API no longer accepts
     * it, and the chatbot calls [fetchToken] for a new one as soon as this returns. If there is no
     * stored token because this callback or a `visitor.data.deleted` event already removed it, the
     * data is deleted: return success. Return failure in every other case, so the visitor is not
     * told their data was deleted when your backend cannot confirm it.
     */
    suspend fun deleteChatData(): Result<Unit>

    /**
     * Emits when the token [fetchToken] returns may have changed, such as after a login or logout.
     * The chatbot drops its current token and fetches it again; unlike [createNewToken], nothing is reset on the backend.
     * A [createNewToken] or [deleteChatData] under way runs to its end, and the chatbot ignores its
     * result; it should leave the token your app has since stored for the next visitor in place, and set
     * no session metadata for the earlier one. What those two callbacks store or forget themselves
     * needs no emission.
     */
    fun sessionInvalidations(): Flow<Unit> = emptyFlow()

}
