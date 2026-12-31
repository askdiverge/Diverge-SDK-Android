package ai.askdiverge.ui

import ai.askdiverge.ChatbotAttachments
import ai.askdiverge.ChatbotCallbacks
import ai.askdiverge.ChatbotFeature
import ai.askdiverge.ChatbotRating
import ai.askdiverge.DivergeEnvironment
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import io.mockk.coEvery
import io.mockk.mockk
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/**
 * What the public parameters become in the chat's ViewModel. The host's token never comes, so the
 * chat makes no request.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ChatbotViewModelFactoryTest {

    private val everyFeature = ChatbotFeature.entries.toSet()
    private val store = ViewModelStore()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun `PHOTO_LIBRARY offers photos without the feature, and DISABLED leaves them to it`() {
        val withoutPhotos = everyFeature - ChatbotFeature.PHOTOS

        assertTrue(
            makeSUT(withoutPhotos, attachments = ChatbotAttachments.PHOTO_LIBRARY).offersAttachments
        )
        assertFalse(makeSUT(withoutPhotos).offersAttachments)
        assertTrue(makeSUT(everyFeature).offersAttachments)
    }

    @Test
    fun `a rating is asked for only when the feature and the rating parameter both allow it`() {
        assertEquals(everyFeature, makeSUT(everyFeature).shownFeatures)
        assertEquals(
            everyFeature - ChatbotFeature.CONVERSATION_RATING,
            makeSUT(everyFeature, rating = ChatbotRating.DISABLED).shownFeatures
        )
        assertEquals(emptySet(), makeSUT(emptySet(), rating = ChatbotRating.ENABLED).shownFeatures)
    }

    private fun makeSUT(
        features: Set<ChatbotFeature>,
        attachments: ChatbotAttachments = ChatbotAttachments.DISABLED,
        rating: ChatbotRating = ChatbotRating.ENABLED
    ): ChatbotViewModel = ChatbotViewModel.factory(
        chatbotCallbacks = mockk<ChatbotCallbacks>(relaxed = true) {
            coEvery { fetchToken() } coAnswers { awaitCancellation() }
        },
        environment = DivergeEnvironment.DEVELOPMENT,
        currentPage = null,
        attachments = attachments,
        rating = rating,
        features = features,
        fontDirectory = null
    ).create(ChatbotViewModel::class.java, CreationExtras.Empty)
        .also { store.put("chat-${it.hashCode()}", it) }
}
