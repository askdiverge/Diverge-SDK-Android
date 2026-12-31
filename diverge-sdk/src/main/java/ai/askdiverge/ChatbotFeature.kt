package ai.askdiverge

/**
 * A part of the chat the host switches on or off with `features` on
 * [ai.askdiverge.ui.compose.ChatbotBottomSheet]. The chat requests the features it is given from
 * the backend, which then offers the visitor only those the chatbot also has switched on in the
 * Diverge dashboard.
 */
enum class ChatbotFeature {

    /** Conversational search with product cards in the assistant's replies. */
    PRODUCT_RECOMMENDATIONS,

    /** The assistant's contact, support-ticket and custom forms, and its requests for a photo. */
    CONTACT_FORMS,

    /**
     * The handover to a human agent and the livechat session that follows, with its waiting-room
     * form and the header's livechat control.
     */
    LIVECHAT
}
