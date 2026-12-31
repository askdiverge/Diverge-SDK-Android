package ai.askdiverge.di

import ai.askdiverge.ChatbotCallbacks
import ai.askdiverge.ChatbotFeature
import ai.askdiverge.DivergeEnvironment
import androidx.annotation.RestrictTo
import ai.askdiverge.data.ChatbotRepositoryImpl
import ai.askdiverge.data.font.FontFileStore
import ai.askdiverge.data.interceptor.BearerTokenInterceptor
import ai.askdiverge.data.interceptor.ClientProfile
import ai.askdiverge.data.interceptor.SdkHeadersInterceptor
import ai.askdiverge.data.local.datasource.TokenLocalDataSource
import ai.askdiverge.data.local.datasource.TokenLocalDataSourceImpl
import ai.askdiverge.data.model.error.ApiErrorEnvelopeRemote
import ai.askdiverge.data.model.message.outgoing.SendMessageRemote
import ai.askdiverge.data.remote.adapter.JsonValueAdapter
import ai.askdiverge.data.remote.adapter.StreamEventAdapter
import ai.askdiverge.data.remote.adapter.buildConversationModels
import ai.askdiverge.data.remote.datasource.ChatbotRemoteDataSource
import ai.askdiverge.data.remote.datasource.ChatbotRemoteDataSourceImpl
import ai.askdiverge.data.remote.service.ChatbotService
import ai.askdiverge.data.remote.service.ChatbotStreamServiceImpl
import ai.askdiverge.domain.ChatbotRepository
import ai.askdiverge.domain.livechat.LivechatSession
import ai.askdiverge.domain.model.metadata.JsonValue
import ai.askdiverge.domain.usecase.DeleteChatDataUseCase
import ai.askdiverge.domain.usecase.ExportMyDataUseCase
import ai.askdiverge.domain.usecase.FetchBannersUseCase
import ai.askdiverge.domain.usecase.FetchFormUseCase
import ai.askdiverge.domain.usecase.GetChatSessionUseCase
import ai.askdiverge.domain.usecase.GetLatestMessageUseCase
import ai.askdiverge.domain.usecase.GetMessageHistoryUseCase
import ai.askdiverge.domain.usecase.GetSessionInvalidationsUseCase
import ai.askdiverge.domain.usecase.InitializeUseCase
import ai.askdiverge.domain.usecase.InvalidateSessionUseCase
import ai.askdiverge.domain.usecase.PatchFormValuesUseCase
import ai.askdiverge.domain.usecase.PatchSessionMetadataUseCase
import ai.askdiverge.domain.usecase.RenewTokenUseCase
import ai.askdiverge.domain.usecase.SendLivechatMessageUseCase
import ai.askdiverge.domain.usecase.SendMessageUseCase
import ai.askdiverge.domain.usecase.StartSessionUseCase
import ai.askdiverge.domain.usecase.SubmitActionUseCase
import ai.askdiverge.domain.usecase.RateConversationUseCase
import ai.askdiverge.domain.usecase.SubmitLivechatFeedbackUseCase
import ai.askdiverge.sdk.BuildConfig
import ai.askdiverge.ui.compose.theme.font.DashboardFontLoader
import ai.askdiverge.ui.compose.theme.font.readFontFamily
import com.squareup.moshi.Moshi
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.sse.EventSources
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/**
 * Sets up the chatbot's dependency graph: one HTTP stack and one repository, both internal, handed
 * out only as the use cases the chatbot UI needs. Public so chatbot-ui can build it, restricted so
 * app-level callers cannot depend on it directly.
 *
 * One is built per ChatbotViewModel and dies with it, so the token it caches lives exactly as long
 * as the screen's ViewModel.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
internal class ChatbotDependencies(
    chatbotCallbacks: ChatbotCallbacks,
    environment: DivergeEnvironment,
    features: Set<ChatbotFeature>
) {

    private val repository: ChatbotRepository =
        createRepository(chatbotCallbacks, environment, features)
    val initializeUseCase: InitializeUseCase = InitializeUseCase(repository)
    val startSessionUseCase: StartSessionUseCase = StartSessionUseCase(repository)
    val invalidateSessionUseCase: InvalidateSessionUseCase = InvalidateSessionUseCase(repository)
    val getSessionInvalidationsUseCase: GetSessionInvalidationsUseCase =
        GetSessionInvalidationsUseCase(repository)
    val sendMessageUseCase: SendMessageUseCase = SendMessageUseCase(repository)
    val getMessageHistoryUseCase: GetMessageHistoryUseCase = GetMessageHistoryUseCase(repository)
    val getLatestMessageUseCase: GetLatestMessageUseCase = GetLatestMessageUseCase(repository)
    val renewTokenUseCase: RenewTokenUseCase = RenewTokenUseCase(repository)
    val deleteChatDataUseCase: DeleteChatDataUseCase = DeleteChatDataUseCase(repository)
    val exportMyDataUseCase: ExportMyDataUseCase = ExportMyDataUseCase(repository)
    val fetchBannersUseCase: FetchBannersUseCase = FetchBannersUseCase(repository)
    val submitActionUseCase: SubmitActionUseCase = SubmitActionUseCase(repository)
    val fetchFormUseCase: FetchFormUseCase = FetchFormUseCase(repository)
    val getChatSessionUseCase: GetChatSessionUseCase = GetChatSessionUseCase(repository)
    val patchFormValuesUseCase: PatchFormValuesUseCase = PatchFormValuesUseCase(repository)
    val patchSessionMetadataUseCase: PatchSessionMetadataUseCase =
        PatchSessionMetadataUseCase(repository)
    val sendLivechatMessageUseCase: SendLivechatMessageUseCase =
        SendLivechatMessageUseCase(repository)
    val submitLivechatFeedbackUseCase: SubmitLivechatFeedbackUseCase =
        SubmitLivechatFeedbackUseCase(repository)
    val rateConversationUseCase: RateConversationUseCase =
        RateConversationUseCase(repository)

    fun createLivechatSession(
        scope: CoroutineScope,
        delayMs: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }
    ): LivechatSession = LivechatSession(
        repository = repository,
        scope = scope,
        delayMs = delayMs
    )

    /** Keeps the font in [directory]. */
    fun createDashboardFontLoader(directory: () -> File): DashboardFontLoader = DashboardFontLoader(
        files = FontFileStore(directory = directory, client = buildFontOkHttpClient()),
        read = ::readFontFamily,
        ioDispatcher = Dispatchers.IO
    )
}

private fun createRepository(
    chatbotCallbacks: ChatbotCallbacks,
    environment: DivergeEnvironment,
    features: Set<ChatbotFeature>
): ChatbotRepository {
    val tokenLocalDataSource = TokenLocalDataSourceImpl()

    return ChatbotRepositoryImpl(
        chatbotCallbacks = chatbotCallbacks,
        tokenLocalDataSource = tokenLocalDataSource,
        remoteDataSource = createRemoteDataSource(
            environment = environment,
            okHttp = buildOkHttpClient(
                tokenLocalDataSource = tokenLocalDataSource,
                sdkVersion = BuildConfig.SDK_VERSION,
                clientProfiles = clientProfiles(features)
            )
        ),
        environment = environment
    )
}

/**
 * The client profiles a chat requests on `X-Diverge-Client-Profile`, on every authenticated call in
 * every environment: product recommendations, contact forms and livechat, each when it is in the
 * host's [features], with the last two together sent as customer service. The backend grants a
 * subset and registers the tools for what it grants. The other features have no profile: the chat
 * switches them itself, and without photos it drops the assistant's photo requests.
 */
internal fun clientProfiles(features: Set<ChatbotFeature>): List<ClientProfile> {
    val contactForms = ChatbotFeature.CONTACT_FORMS in features
    val livechat = ChatbotFeature.LIVECHAT in features
    return listOfNotNull(
        ClientProfile.PRODUCT_RECOMMENDATION
            .takeIf { ChatbotFeature.PRODUCT_RECOMMENDATIONS in features },
        when {
            contactForms && livechat -> ClientProfile.CUSTOMER_SERVICE
            contactForms -> ClientProfile.CONTACT_FORMS
            livechat -> ClientProfile.LIVECHAT
            else -> null
        }
    )
}

/**
 * The Chatbot API of [environment], every call sent through [okHttp]. The client is passed in, not
 * built here, so what leaves the SDK can be observed at the point it leaves.
 */
internal fun createRemoteDataSource(
    environment: DivergeEnvironment,
    okHttp: OkHttpClient
): ChatbotRemoteDataSource {
    val sseOkHttp = okHttp.newBuilder()
        .readTimeout(
            timeout = 5,
            unit = TimeUnit.MINUTES
        )
        .build()
    val moshi = buildMoshi()

    return ChatbotRemoteDataSourceImpl(
        service = Retrofit.Builder()
            .baseUrl(environment.baseUrl)
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(ChatbotService::class.java),
        streamService = ChatbotStreamServiceImpl(
            request = Request.Builder().url("${environment.baseUrl}v1/chat/messages").build(),
            eventSourceFactory = EventSources.createFactory(sseOkHttp),
            sendMessageAdapter = buildSendMessageAdapter(moshi),
            sseAdapter = buildSseAdapter(moshi),
            ioDispatcher = Dispatchers.IO
        ),
        errorEnvelopeAdapter = moshi.adapter(ApiErrorEnvelopeRemote::class.java)
    )
}

private fun buildMoshi(): Moshi = Moshi.Builder()
    .buildConversationModels()
    .add(JsonValue::class.java, JsonValueAdapter())
    .build()

private fun buildSendMessageAdapter(moshi: Moshi) = moshi.adapter(SendMessageRemote::class.java)

private fun buildSseAdapter(moshi: Moshi) = StreamEventAdapter(moshi)

/**
 * The client for authenticated Chatbot API calls. Each request carries the visitor's bearer token
 * and identifies the SDK release and the features it requests (see [SdkHeadersInterceptor]).
 *
 * @param sdkVersion SemVer of the SDK release, from `VERSION`.
 * @param clientProfiles every feature this chat requests.
 */
internal fun buildOkHttpClient(
    tokenLocalDataSource: TokenLocalDataSource,
    sdkVersion: String,
    clientProfiles: List<ClientProfile>
): OkHttpClient = OkHttpClient.Builder()
    .addInterceptor(BearerTokenInterceptor(tokenLocalDataSource))
    .addInterceptor(SdkHeadersInterceptor(sdkVersion, clientProfiles))
    .connectTimeout(
        timeout = 1,
        unit = TimeUnit.MINUTES
    )
    .readTimeout(
        timeout = 1,
        unit = TimeUnit.MINUTES
    )
    .writeTimeout(
        timeout = 1,
        unit = TimeUnit.MINUTES
    )
    .build()

/** The client for font downloads. The font's host gets no visitor token and no SDK header. */
internal fun buildFontOkHttpClient(): OkHttpClient = OkHttpClient()
