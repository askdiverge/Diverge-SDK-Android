package ai.askdiverge.data

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import ai.askdiverge.ChatbotCallbacks
import ai.askdiverge.DivergeEnvironment
import ai.askdiverge.data.local.datasource.TokenLocalDataSource
import ai.askdiverge.data.mapper.mapToDomain
import ai.askdiverge.data.mapper.mapToRemote
import ai.askdiverge.data.mapper.withAbsoluteAttachmentUrls
import ai.askdiverge.data.model.form.ChatFormValuesPatchRequestRemote
import ai.askdiverge.data.model.livechat.LivechatFeedbackRequestRemote
import ai.askdiverge.data.model.livechat.LivechatTypingRequestRemote
import ai.askdiverge.data.model.message.OutgoingMessageContextRemote
import ai.askdiverge.data.model.message.outgoing.OutgoingMessageRemote
import ai.askdiverge.data.mapper.buildOutgoingParts
import ai.askdiverge.domain.model.message.outgoing.OutgoingImageInput
import ai.askdiverge.data.model.message.outgoing.SendMessageRemote
import ai.askdiverge.data.model.rating.ConversationRatingRequestRemote
import ai.askdiverge.data.remote.MessageHistoryPagingSource
import ai.askdiverge.data.remote.datasource.ChatbotRemoteDataSource
import ai.askdiverge.domain.ChatbotRepository
import ai.askdiverge.domain.exception.ChatbotException
import ai.askdiverge.domain.model.Config
import ai.askdiverge.domain.model.banner.ChatBanner
import ai.askdiverge.domain.model.event.StreamEvent
import ai.askdiverge.domain.model.export.ExportDestination
import ai.askdiverge.domain.model.form.ChatFormDefinition
import ai.askdiverge.domain.model.form.ChatSessionState
import ai.askdiverge.domain.model.form.SubmitActionRequest
import ai.askdiverge.domain.model.form.SubmitActionResponse
import ai.askdiverge.domain.model.livechat.LivechatCloseReason
import ai.askdiverge.domain.model.livechat.LivechatHandoverRequest
import ai.askdiverge.domain.model.livechat.LivechatMessage
import ai.askdiverge.domain.model.livechat.LivechatState
import ai.askdiverge.domain.model.livechat.LivechatSync
import ai.askdiverge.domain.model.livechat.LivechatVisitorMessageRequest
import ai.askdiverge.domain.model.metadata.SessionMetadataPatch
import ai.askdiverge.domain.model.message.incoming.Message
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull

internal class ChatbotRepositoryImpl(
    private val chatbotCallbacks: ChatbotCallbacks,
    private val tokenLocalDataSource: TokenLocalDataSource,
    private val remoteDataSource: ChatbotRemoteDataSource,
    /** Attachment links that arrive as bare paths are made absolute against its API root. */
    environment: DivergeEnvironment
) : ChatbotRepository {

    private val attachmentBaseUrl = environment.baseUrl

    // `/config` belongs to no conversation, so a token it rejects is dropped and the host's current
    // one is tried once more. A token rejected again is still dropped by the next attempt, which
    // asks the host again: Retry recovers as soon as the host has a valid token.
    override suspend fun initialize(): Result<Config> = runCatchingCancellable {
        resolveToken().getOrThrow()
        val config = remoteDataSource.getConfig().getOrElse { error ->
            if (error !is ChatbotException.SessionExpired) throw error
            tokenLocalDataSource.clear()
            resolveToken().getOrThrow()
            remoteDataSource.getConfig().getOrThrow()
        }
        config.mapToDomain()
    }

    // A token is what a session is, so putting one in place starts one. The caller only needs to
    // know whether it succeeded, and the config is left alone.
    override suspend fun startSession(): Result<Unit> = runCatchingCancellable { resolveToken().getOrThrow() }.map { }

    override fun invalidateSession() = tokenLocalDataSource.clear()

    override fun getSessionInvalidations(): Flow<Unit> = chatbotCallbacks.sessionInvalidations()

    override suspend fun renewToken(
        beforeReplacing: suspend () -> Unit
    ): Result<Unit> = runCatchingCancellable {
        val token = chatbotCallbacks.createNewToken().getOrThrow()
        beforeReplacing()
        tokenLocalDataSource.setToken(token)
    }

    override suspend fun deleteChatData(): Result<Unit> = runCatchingCancellable {
        chatbotCallbacks.deleteChatData().getOrThrow()
    }

    override fun sendMessage(
        message: String,
        images: List<OutgoingImageInput>,
        currentPage: String?
    ): Flow<StreamEvent> {
        val sendMessageRemote = SendMessageRemote(
            message = OutgoingMessageRemote(
                parts = buildOutgoingParts(text = message, images = images),
                context = currentPage?.let { OutgoingMessageContextRemote(page = it) }
            )
        )
        return remoteDataSource.sendMessage(sendMessageRemote).mapNotNull {
            it.mapToDomain()?.withAbsoluteAttachmentUrls(attachmentBaseUrl)
        }
    }

    override fun getMessageHistory(
        pagingConfig: PagingConfig,
        onRefreshLoaded: () -> Unit
    ): Flow<PagingData<Message>> = Pager(
        config = pagingConfig,
        pagingSourceFactory = {
            MessageHistoryPagingSource(
                remoteDataSource = remoteDataSource,
                onRefreshLoaded = onRefreshLoaded
            )
        }
    ).flow.map { page -> page.map { it.withAbsoluteAttachmentUrls(attachmentBaseUrl) } }

    override suspend fun getLatestMessage(): Result<Message?> = remoteDataSource.getMessageHistory(
        cursor = null,
        pageSize = 1
    ).map { page ->
        page.messages.firstOrNull()?.mapToDomain()?.withAbsoluteAttachmentUrls(attachmentBaseUrl)
    }

    override suspend fun submitAction(request: SubmitActionRequest): Result<SubmitActionResponse> =
        remoteDataSource.submitAction(request.mapToRemote()).map { it.mapToDomain() }

    override suspend fun fetchForm(formId: String): Result<ChatFormDefinition> =
        remoteDataSource.fetchForm(formId).map { it.mapToDomain() }

    override suspend fun getSession(): Result<ChatSessionState> =
        remoteDataSource.getSession().map { it.mapToDomain() }

    override suspend fun patchFormValues(
        formId: String,
        values: Map<String, String>
    ): Result<ChatSessionState> =
        remoteDataSource.patchFormValues(
            formId = formId,
            body = ChatFormValuesPatchRequestRemote(values = values)
        ).map { it.mapToDomain() }

    override suspend fun patchSessionMetadata(patch: SessionMetadataPatch): Result<Unit> =
        remoteDataSource.patchSession(patch.mapToRemote())

    override suspend fun syncLivechat(
        afterSequenceNumber: Long?,
        waitMs: Int?,
        syncCursor: String?
    ): Result<LivechatSync> = remoteDataSource.syncLivechat(
        afterSequenceNumber = afterSequenceNumber,
        waitMs = waitMs,
        syncCursor = syncCursor
    ).map { it.mapToDomain().withAbsoluteAttachmentUrls(attachmentBaseUrl) }

    override suspend fun requestLivechatHandover(
        request: LivechatHandoverRequest
    ): Result<LivechatState.Status> =
        remoteDataSource.requestLivechatHandover(request.mapToRemote()).map { it.mapToDomain() }

    override suspend fun sendLivechatMessage(
        request: LivechatVisitorMessageRequest
    ): Result<LivechatMessage> =
        remoteDataSource.sendLivechatMessage(request.mapToRemote()).map {
            it.message.mapToDomain().withAbsoluteAttachmentUrls(attachmentBaseUrl)
        }

    override suspend fun closeLivechat(reason: LivechatCloseReason): Result<Unit> =
        remoteDataSource.closeLivechat(reason.mapToRemote())

    override suspend fun sendLivechatTyping(isTyping: Boolean): Result<Unit> =
        remoteDataSource.sendLivechatTyping(LivechatTypingRequestRemote(is_typing = isTyping))

    override suspend fun submitLivechatFeedback(
        rating: Int,
        feedback: String?
    ): Result<Unit> {
        val trimmed = feedback?.trim().orEmpty()
        return remoteDataSource.submitLivechatFeedback(
            LivechatFeedbackRequestRemote(
                rating = rating,
                feedback = trimmed.takeIf { it.isNotEmpty() }
            )
        )
    }

    override suspend fun rateConversation(
        rating: Int,
        feedback: String?
    ): Result<Unit> {
        val trimmed = feedback?.trim().orEmpty()
        return remoteDataSource.rateConversation(
            ConversationRatingRequestRemote(
                rating = rating,
                feedback = trimmed.takeIf { it.isNotEmpty() }
            )
        )
    }

    override suspend fun exportMyData(destination: ExportDestination): Result<Unit> =
        remoteDataSource.exportMyData(destination)

    override suspend fun discardExport(destination: ExportDestination): Result<Unit> =
        remoteDataSource.discardExport(destination)

    override suspend fun fetchBanners(pageUrl: String?): Result<List<ChatBanner>> =
        remoteDataSource.listBanners(url = pageUrl?.trim()?.takeIf { it.isNotEmpty() })
            .map { it.mapToDomain() }

    /**
     * Returns the cached token, or asks the host for one and caches it. Nothing is cached on the
     * first connect or after a data deletion; a conversation reset supplies its own token instead.
     *
     * @return the token, or the host's own failure so callers surface its message.
     */
    private suspend fun resolveToken(): Result<String> {
        tokenLocalDataSource.getToken()?.let { cachedToken -> return Result.success(cachedToken) }

        val token = runCatchingCancellable { chatbotCallbacks.fetchToken().getOrThrow() }
        // A host that cannot be cancelled still answers a connect the chat has given up, by which time
        // the visitor may be a different one.
        currentCoroutineContext().ensureActive()
        return token.onSuccess(tokenLocalDataSource::setToken)
    }
}
