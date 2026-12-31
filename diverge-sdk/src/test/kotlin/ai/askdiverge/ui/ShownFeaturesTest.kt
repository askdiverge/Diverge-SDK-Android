package ai.askdiverge.ui

import ai.askdiverge.ChatbotAttachments
import ai.askdiverge.ChatbotFeature
import ai.askdiverge.ChatbotRating
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.DisplayName

@DisplayName("shownFeatures")
internal class ShownFeaturesTest {

    private val everyFeature = ChatbotFeature.entries.toSet()

    @Test
    fun `an app that passes nothing gets every feature but photos`() {
        assertEquals(everyFeature - ChatbotFeature.PHOTOS, makeSUT())
    }

    @Test
    fun `photos are shown when the features or the attachments offer them`() {
        val withoutPhotos = everyFeature - ChatbotFeature.PHOTOS

        assertEquals(everyFeature, makeSUT(attachments = ChatbotAttachments.PHOTO_LIBRARY))
        assertEquals(everyFeature, makeSUT(features = everyFeature))
        assertEquals(everyFeature, makeSUT(everyFeature, attachments = ChatbotAttachments.PHOTO_LIBRARY))
        assertEquals(withoutPhotos, makeSUT(withoutPhotos))
    }

    @Test
    fun `a conversation rating is shown only when both the features and the rating allow it`() {
        val rating = setOf(ChatbotFeature.CONVERSATION_RATING)

        assertEquals(rating, makeSUT(features = rating))
        assertEquals(emptySet(), makeSUT(features = rating, rating = ChatbotRating.DISABLED))
        assertEquals(emptySet(), makeSUT(features = emptySet()))
        assertEquals(
            everyFeature - ChatbotFeature.PHOTOS - ChatbotFeature.CONVERSATION_RATING,
            makeSUT(rating = ChatbotRating.DISABLED)
        )
    }

    /** With the defaults of the public composables. */
    private fun makeSUT(
        features: Set<ChatbotFeature> = DEFAULT_FEATURES,
        attachments: ChatbotAttachments = ChatbotAttachments.DISABLED,
        rating: ChatbotRating = ChatbotRating.ENABLED
    ): Set<ChatbotFeature> = shownFeatures(
        features = features,
        attachments = attachments,
        rating = rating
    )
}
