package ai.askdiverge.ui.model.mapper

import ai.askdiverge.ChatbotFeature
import ai.askdiverge.ui.model.message.part.MessagePartUiModel

/**
 * The host feature this part belongs to: product cards to product recommendations, forms and photo
 * requests to contact forms, the handover card to livechat. Null for a part every chat shows.
 */
internal val MessagePartUiModel.feature: ChatbotFeature?
    get() = when (this) {
        is MessagePartUiModel.Products -> ChatbotFeature.PRODUCT_RECOMMENDATIONS

        is MessagePartUiModel.Form,
        is MessagePartUiModel.RequestImageUpload -> ChatbotFeature.CONTACT_FORMS

        is MessagePartUiModel.RequestHumanAgent -> ChatbotFeature.LIVECHAT

        is MessagePartUiModel.RichText,
        is MessagePartUiModel.Table,
        is MessagePartUiModel.Suggestions,
        is MessagePartUiModel.LivechatNote,
        is MessagePartUiModel.File,
        is MessagePartUiModel.Image -> null
    }

/** Whether a chat showing [features] shows this part. */
internal fun MessagePartUiModel.isShownWith(features: Set<ChatbotFeature>): Boolean =
    feature.let { it == null || it in features }
