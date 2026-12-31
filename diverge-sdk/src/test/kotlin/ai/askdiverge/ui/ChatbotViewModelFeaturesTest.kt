package ai.askdiverge.ui

import ai.askdiverge.ChatbotFeature
import ai.askdiverge.LivechatSessionInfo
import ai.askdiverge.domain.ChatbotRepository
import ai.askdiverge.domain.livechat.LivechatSession
import ai.askdiverge.domain.model.event.StreamDeltaEvent
import ai.askdiverge.domain.model.event.StreamEvent
import ai.askdiverge.domain.model.event.StreamPartEvent
import ai.askdiverge.domain.model.event.delta.DeltaPartType
import ai.askdiverge.domain.model.export.ExportDestination
import ai.askdiverge.domain.model.form.ShowContactForm
import ai.askdiverge.domain.model.livechat.LivechatConfig
import ai.askdiverge.domain.model.livechat.LivechatMessage
import ai.askdiverge.domain.model.livechat.LivechatState
import ai.askdiverge.domain.model.livechat.LivechatSync
import ai.askdiverge.domain.model.livechat.RequestHumanAgent
import ai.askdiverge.domain.model.message.incoming.MessageRole
import ai.askdiverge.domain.model.message.incoming.part.MessagePart
import ai.askdiverge.domain.model.message.incoming.part.RequestImageUpload
import ai.askdiverge.domain.usecase.ExportMyDataUseCase
import ai.askdiverge.domain.usecase.FetchBannersUseCase
import ai.askdiverge.domain.usecase.GetLatestMessageUseCase
import ai.askdiverge.domain.usecase.GetMessageHistoryUseCase
import ai.askdiverge.domain.usecase.GetSessionInvalidationsUseCase
import ai.askdiverge.domain.usecase.InitializeUseCase
import ai.askdiverge.domain.usecase.SendMessageUseCase
import ai.askdiverge.ui.livechat.LivechatControl
import ai.askdiverge.ui.model.ChatBubbleUiModel
import ai.askdiverge.ui.model.mapper.feature
import ai.askdiverge.ui.model.message.MessageRoleUiModel
import ai.askdiverge.ui.model.message.part.MessagePartUiModel
import ai.askdiverge.ui.state.PendingBotMessageState
import ai.askdiverge.ui.state.SheetType
import ai.askdiverge.ui.streaming.DefaultPartBuilderFactory
import ai.askdiverge.ui.streaming.StreamingMessageBuilder
import androidx.paging.PagingData
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested

/** What the chat shows for the features a host switched off. No server is involved. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ChatbotViewModelFeaturesTest {

    private val text = sampleRichTextPart()
    private val form = ShowContactForm(partId = "form", fields = emptyList())
    private val photoRequest = RequestImageUpload(
        partId = "photo",
        acceptedTypes = listOf("image/jpeg"),
        maxSizeBytes = 1_000
    )
    private val handover = RequestHumanAgent(partId = "handover")
    private val everyFeaturePart = listOf(text, sampleProductPart(), form, photoRequest, handover)

    /** The features the assistant's replies have parts for. */
    private val featuresWithParts = setOf(
        ChatbotFeature.PRODUCT_RECOMMENDATIONS,
        ChatbotFeature.CONTACT_FORMS,
        ChatbotFeature.LIVECHAT
    )

    private val repository = mockk<ChatbotRepository>()
    private val sendMessageUseCase = mockk<SendMessageUseCase>()
    private val exportMyDataUseCase = mockk<ExportMyDataUseCase>(relaxed = true) {
        coEvery { this@mockk.invoke(any()) } returns Result.success(Unit)
    }
    private val banner = makeBanner()
    private val fetchBannersUseCase = mockk<FetchBannersUseCase> {
        coEvery { this@mockk.invoke(pageUrl = any()) } returns Result.success(listOf(banner))
    }
    private val collectorScope = CoroutineScope(UnconfinedTestDispatcher())

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        collectorScope.cancel()
        Dispatchers.resetMain()
    }

    @Nested
    @DisplayName("Parts of a switched-off feature stay off screen")
    inner class Parts {

        @Test
        fun `history shows only the parts of the features the host chose`() {
            assertShownFeatures { features -> historyParts(makeSUT(features, history = everyFeaturePart)) }
        }

        @Test
        fun `a reply adds only the parts of the features the host chose`() {
            assertShownFeatures { features ->
                val viewModel = makeSUT(features)
                viewModel.receive(everyFeaturePart.map(::StreamPartEvent).asFlow())
                viewModel.receivedParts()
            }
        }

        @Test
        fun `a livechat message adds only the parts of the features the host chose`() {
            // Livechat itself has to be on for its log to be read.
            listOf(
                setOf(ChatbotFeature.LIVECHAT),
                setOf(ChatbotFeature.LIVECHAT, ChatbotFeature.CONTACT_FORMS),
                ChatbotFeature.entries.toSet()
            ).forEach { features ->
                val message = LivechatMessage(
                    messageId = "agent-1",
                    role = MessageRole.AGENT,
                    agent = null,
                    parts = everyFeaturePart,
                    createdAt = "2026-01-01T00:00:01Z",
                    sequenceNumber = 1
                )
                answerLivechatWith(message)
                val viewModel = makeSUT(features, historyHead = "2026-01-01T00:00:00Z")

                assertEquals(
                    features intersect featuresWithParts,
                    viewModel.receivedParts().mapNotNull { it.feature }.toSet()
                )
            }
        }

        @Test
        fun `without any feature suggestion cards are still shown`() {
            val viewModel = makeSUT(features = emptySet(), history = listOf(sampleSuggestionsPart()))

            assertIs<MessagePartUiModel.Suggestions>(historyParts(viewModel).single())
        }

        @Test
        fun `product cards still streaming stay off screen without product recommendations`() {
            val streamed = streamProducts(ChatbotFeature.entries.toSet() - ChatbotFeature.PRODUCT_RECOMMENDATIONS)

            assertTrue(streamed.none { it is MessagePartUiModel.Products }, "$streamed")
        }

        @Test
        fun `product cards stream in with product recommendations`() {
            val streamed = streamProducts(setOf(ChatbotFeature.PRODUCT_RECOMMENDATIONS))

            assertIs<MessagePartUiModel.Products>(streamed.single())
        }

        private fun assertShownFeatures(shownParts: (Set<ChatbotFeature>) -> List<MessagePartUiModel>) {
            listOf(
                ChatbotFeature.entries.toSet(),
                setOf(ChatbotFeature.PRODUCT_RECOMMENDATIONS),
                setOf(ChatbotFeature.CONTACT_FORMS),
                setOf(ChatbotFeature.LIVECHAT),
                emptySet()
            ).forEach { features ->
                val parts = shownParts(features)

                assertEquals(features intersect featuresWithParts, parts.mapNotNull { it.feature }.toSet())
                assertEquals(1, parts.count { it is MessagePartUiModel.RichText }, "$features")
            }
        }

        // The parts on screen while a reply is still sending its product cards.
        private fun streamProducts(features: Set<ChatbotFeature>): List<MessagePartUiModel> {
            val events = MutableSharedFlow<StreamEvent>(extraBufferCapacity = 2)
            val viewModel = makeSUT(features)
            viewModel.receive(events)
            events.tryEmit(StreamDeltaEvent.PartStarted(partId = "p", partType = DeltaPartType.PRODUCTS))
            events.tryEmit(StreamDeltaEvent.ProductAppended(partId = "p", product = sampleProductCard()))
            val pending = viewModel.uiState.value.pendingBotMessage
            return (pending as? PendingBotMessageState.Streaming)?.parts.orEmpty()
        }
    }

    @Nested
    @DisplayName("Without livechat the chat is that of a chatbot without livechat")
    inner class WithoutLivechat {

        private val withoutLivechat = ChatbotFeature.entries.toSet() - ChatbotFeature.LIVECHAT

        @Test
        fun `it shows no livechat control and resumes no open session`() {
            answerLivechatWith()

            val viewModel = makeSUT(withoutLivechat)
            viewModel.onChatVisible()

            assertEquals(LivechatControl.HIDDEN, viewModel.uiState.value.livechat.control)
            coVerify(exactly = 0) { repository.syncLivechat(any(), any(), any()) }
        }

        @Test
        fun `its messages go to the assistant and the host hears the session is inactive`() = runTest {
            answerLivechatWith()

            val viewModel = makeSUT(withoutLivechat)
            viewModel.receive(flowOf(StreamPartEvent(text)))

            assertEquals(1, viewModel.receivedParts().size)
            assertEquals(
                LivechatSessionInfo.Status.INACTIVE,
                viewModel.livechatSessionChanges.first().status
            )
        }

        @Test
        fun `with livechat the open session is resumed`() {
            answerLivechatWith()

            val viewModel = makeSUT(setOf(ChatbotFeature.LIVECHAT))

            assertEquals(LivechatControl.END, viewModel.uiState.value.livechat.control)
        }
    }

    @Nested
    @DisplayName("Photos are switched by the host's features")
    inner class Photos {

        @Test
        fun `with photos the composer offers to attach one, and by default it does not`() {
            assertTrue(makeSUT(setOf(ChatbotFeature.PHOTOS)).canAttach())
            assertFalse(makeSUT(DEFAULT_FEATURES).canAttach())
            assertFalse(makeSUT(emptySet()).canAttach())
        }

        @Test
        fun `the assistant's request for a photo needs both forms and photos`() {
            val forms = ChatbotFeature.CONTACT_FORMS
            val photos = ChatbotFeature.PHOTOS

            assertEquals(1, photoRequests(setOf(forms, photos)))
            assertEquals(0, photoRequests(setOf(forms)))
            assertEquals(0, photoRequests(setOf(photos)))
            assertEquals(0, photoRequests(DEFAULT_FEATURES))
        }

        private fun photoRequests(features: Set<ChatbotFeature>): Int =
            historyParts(makeSUT(features, history = everyFeaturePart))
                .count { it is MessagePartUiModel.RequestImageUpload }
    }

    @Nested
    @DisplayName("The rating on close is switched by the host's features")
    inner class Rating {

        @Test
        fun `with it, as by default, closing after a message asks for a rating`() {
            listOf(setOf(ChatbotFeature.CONVERSATION_RATING), DEFAULT_FEATURES).forEach { features ->
                val viewModel = makeSUT(features)
                viewModel.receive(flowOf(StreamPartEvent(text)))

                assertFalse(viewModel.onSheetDismissRequested(), "$features")
                assertNotNull(viewModel.uiState.value.conversationRating)
            }
        }

        @Test
        fun `without it the chat closes at once`() {
            val viewModel = makeSUT(DEFAULT_FEATURES - ChatbotFeature.CONVERSATION_RATING)
            viewModel.receive(flowOf(StreamPartEvent(text)))

            assertTrue(viewModel.onSheetDismissRequested())
            assertNull(viewModel.uiState.value.conversationRating)
        }
    }

    @Nested
    @DisplayName("Banners are switched by the host's features")
    inner class Banners {

        @Test
        fun `with them, as by default, the page's banners are fetched and shown`() {
            listOf(setOf(ChatbotFeature.BANNERS), DEFAULT_FEATURES).forEach { features ->
                assertEquals(listOf(banner), makeSUT(features).uiState.value.visibleBanners, "$features")
            }
        }

        @Test
        fun `without them none is fetched, on connecting or on a later open`() {
            val viewModel = makeSUT(DEFAULT_FEATURES - ChatbotFeature.BANNERS)
            viewModel.onSheetOpened("/products")

            assertTrue(viewModel.uiState.value.visibleBanners.isEmpty())
            coVerify(exactly = 0) { fetchBannersUseCase(pageUrl = any()) }
        }
    }

    @Nested
    @DisplayName("The data download is switched by the host's features")
    inner class DataDownload {

        private val destination = mockk<ExportDestination>()

        @Test
        fun `with it, as by default, the visitor can download their data`() {
            listOf(setOf(ChatbotFeature.DATA_DOWNLOAD), DEFAULT_FEATURES).forEach { features ->
                val viewModel = makeSUT(features)
                viewModel.onSheetRequested(SheetType.Privacy)
                viewModel.exportMyData(destination)

                assertTrue(viewModel.offersDataDownload, "$features")
            }
            coVerify(exactly = 2) { exportMyDataUseCase(destination) }
        }

        @Test
        fun `without it the download is not offered and nothing is exported`() {
            val viewModel = makeSUT(DEFAULT_FEATURES - ChatbotFeature.DATA_DOWNLOAD)
            viewModel.onSheetRequested(SheetType.Privacy)
            viewModel.exportMyData(destination)

            assertFalse(viewModel.offersDataDownload)
            coVerify(exactly = 0) { exportMyDataUseCase(any()) }
            coVerify(exactly = 1) { exportMyDataUseCase.discard(destination) }
        }
    }

    @Test
    fun `changing the set after the chat is created changes nothing`() {
        val features = mutableSetOf(ChatbotFeature.CONTACT_FORMS)
        val viewModel = makeSUT(features, history = everyFeaturePart)

        features += ChatbotFeature.LIVECHAT

        assertEquals(
            setOf(ChatbotFeature.CONTACT_FORMS),
            historyParts(viewModel).mapNotNull { it.feature }.toSet()
        )
    }

    private fun answerLivechatWith(vararg messages: LivechatMessage) {
        coEvery { repository.syncLivechat(any(), any(), any()) } returns Result.success(
            LivechatSync(
                state = LivechatState.of(LivechatState.Status.ACTIVE),
                messages = messages.toList(),
                lastSequenceNumber = messages.lastOrNull()?.sequenceNumber,
                hasMore = false,
                syncCursor = null
            )
        )
    }

    private fun ChatbotViewModel.receive(reply: Flow<StreamEvent>) {
        every { sendMessageUseCase(message = "hi", images = any(), currentPage = null) } returns reply
        onInputChanged("hi")
        postMessage()
    }

    private fun ChatbotViewModel.receivedParts(): List<MessagePartUiModel> =
        uiState.value.conversation
            .filter { it.role != MessageRoleUiModel.USER }
            .map { it.part }
            .filterNot { it is MessagePartUiModel.LivechatNote }

    // Paging maps a page's rows only when something presents them, as the message list does.
    private fun historyParts(viewModel: ChatbotViewModel): List<MessagePartUiModel> {
        val presenter = object : PagingDataPresenter<ChatBubbleUiModel>() {
            override suspend fun presentPagingDataEvent(event: PagingDataEvent<ChatBubbleUiModel>) = Unit
        }
        collectorScope.launch { viewModel.historyMessages.collect { presenter.collectFrom(it) } }
        return presenter.snapshot().items.map { it.part }
    }

    /** A chat whose chatbot has livechat configured and available. */
    private fun makeSUT(
        features: Set<ChatbotFeature>,
        history: List<MessagePart> = emptyList(),
        historyHead: String? = null
    ): ChatbotViewModel {
        val initializeUseCase = mockk<InitializeUseCase> {
            coEvery { this@mockk.invoke() } returns Result.success(
                sampleConfig(
                    livechat = LivechatConfig.serverDefaults.copy(
                        enabled = true,
                        configured = true,
                        availabilityStatus = LivechatConfig.AvailabilityStatus.LIVE
                    )
                )
            )
        }
        val getMessageHistoryUseCase = mockk<GetMessageHistoryUseCase> {
            every { this@mockk.invoke(pagingConfig = any(), onRefreshLoaded = any()) } returns
                flowOf(PagingData.from(listOf(sampleMessage(parts = history))))
        }
        val getLatestMessageUseCase = mockk<GetLatestMessageUseCase> {
            coEvery { this@mockk.invoke() } returns
                Result.success(sampleMessage(id = "latest", createdAt = historyHead))
        }
        return ChatbotViewModel(
            initializeUseCase = initializeUseCase,
            sendMessageUseCase = sendMessageUseCase,
            sendLivechatMessageUseCase = mockk(relaxed = true),
            startSessionUseCase = mockk(relaxed = true),
            invalidateSessionUseCase = mockk(relaxed = true),
            getSessionInvalidationsUseCase = mockk<GetSessionInvalidationsUseCase> {
                every { this@mockk.invoke() } returns MutableSharedFlow()
            },
            renewTokenUseCase = mockk(relaxed = true),
            deleteChatDataUseCase = mockk(relaxed = true),
            exportMyDataUseCase = exportMyDataUseCase,
            fetchBannersUseCase = fetchBannersUseCase,
            getMessageHistoryUseCase = getMessageHistoryUseCase,
            getLatestMessageUseCase = getLatestMessageUseCase,
            patchSessionMetadataUseCase = mockk(relaxed = true),
            sessionMetadata = null,
            streamingMessageBuilder = StreamingMessageBuilder(DefaultPartBuilderFactory()),
            uiStateHolder = ChatbotUiStateHolder(),
            currentPage = null,
            features = features,
            encodeDispatcher = UnconfinedTestDispatcher(),
            createLivechatSession = { scope ->
                LivechatSession(
                    repository = repository,
                    scope = scope,
                    delayMs = { awaitCancellation() }
                )
            },
            submitActionUseCase = mockk(relaxed = true),
            fetchFormUseCase = mockk(relaxed = true),
            getChatSessionUseCase = mockk(relaxed = true),
            patchFormValuesUseCase = mockk(relaxed = true),
            submitLivechatFeedbackUseCase = mockk(relaxed = true),
            rateConversationUseCase = mockk(relaxed = true),
            dashboardFontLoader = null
        )
    }
}
