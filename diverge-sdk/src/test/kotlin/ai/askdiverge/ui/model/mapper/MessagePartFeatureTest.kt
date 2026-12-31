package ai.askdiverge.ui.model.mapper

import ai.askdiverge.ChatbotFeature
import ai.askdiverge.domain.model.form.ConversationForm
import ai.askdiverge.domain.model.form.ShowContactForm
import ai.askdiverge.ui.model.message.part.LivechatNoteKind
import ai.askdiverge.ui.model.message.part.MessagePartUiModel
import ai.askdiverge.ui.sampleRichTextUiModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class MessagePartFeatureTest {

    private val form = MessagePartUiModel.Form(
        ConversationForm.contact(ShowContactForm(partId = "form", fields = emptyList()))
    )
    private val photoRequest = MessagePartUiModel.RequestImageUpload(partId = "photo", maxSizeBytes = 1_000)
    private val handover = MessagePartUiModel.RequestHumanAgent(partId = "handover")
    private val products = MessagePartUiModel.Products(products = emptyList())
    private val shownInEveryChat = listOf(
        sampleRichTextUiModel("hello"),
        MessagePartUiModel.Table(caption = null, headers = emptyList(), rows = emptyList()),
        MessagePartUiModel.Suggestions(suggestions = emptyList()),
        MessagePartUiModel.LivechatNote(kind = LivechatNoteKind.ENDED),
        MessagePartUiModel.File(
            filename = "receipt.pdf",
            displayUrl = "https://example.com/receipt.pdf",
            attachmentId = null,
            mimeType = null,
            sizeBytes = null,
            urlExpiresAt = null
        ),
        MessagePartUiModel.Image(
            displayUrl = "https://example.com/photo.jpg",
            thumbnailUrl = null,
            attachmentId = null,
            mimeType = null,
            sizeBytes = null,
            urlExpiresAt = null,
            caption = null
        )
    )

    @Test
    fun `each part belongs to the feature that switches it off`() {
        assertEquals(ChatbotFeature.PRODUCT_RECOMMENDATIONS, products.feature)
        assertEquals(ChatbotFeature.CONTACT_FORMS, form.feature)
        assertEquals(ChatbotFeature.CONTACT_FORMS, photoRequest.feature)
        assertEquals(ChatbotFeature.LIVECHAT, handover.feature)
        shownInEveryChat.forEach { assertNull(it.feature, "$it") }
    }

    @Test
    fun `a part is shown with its own feature and hidden without it`() {
        listOf(products, form, photoRequest, handover).forEach { part ->
            val own = setOfNotNull(part.feature)

            assertTrue(part.isShownWith(own), "$part")
            assertFalse(part.isShownWith(ChatbotFeature.entries.toSet() - own), "$part")
        }
    }

    @Test
    fun `text, tables, suggestions, notes and attachments are shown without any feature`() {
        shownInEveryChat.forEach { assertTrue(it.isShownWith(emptySet()), "$it") }
    }
}
