package ai.askdiverge

/**
 * A part of the chat the host switches on or off with `features` on
 * [ai.askdiverge.ui.compose.ChatbotBottomSheet] and [ai.askdiverge.ui.compose.ChatbotScreen]. The
 * chat shows the features in the set and leaves out the others. The default is every feature except
 * [PHOTOS].
 *
 * The chat also requests [PRODUCT_RECOMMENDATIONS], [CONTACT_FORMS] and [LIVECHAT] from the backend,
 * which then offers the visitor only those the chatbot has switched on in the Diverge dashboard too.
 * The other features are switched in the app alone.
 */
enum class ChatbotFeature {

    /** Conversational search with product cards in the assistant's replies. */
    PRODUCT_RECOMMENDATIONS,

    /**
     * The assistant's contact, support-ticket and custom forms, and its requests for a photo, which
     * also need [PHOTOS].
     */
    CONTACT_FORMS,

    /**
     * The handover to a human agent and the livechat session that follows, with its waiting-room
     * form, the header's livechat control and the rating of that session.
     */
    LIVECHAT,

    /**
     * Picking photos with the Android Photo Picker, which needs no storage permission: the attach
     * control in the composer, the card shown when the assistant asks for a photo, and the photo
     * fields of forms and support tickets. Without it a form with a required photo field cannot be
     * sent. Off by default; [ChatbotAttachments.PHOTO_LIBRARY] switches it on as well.
     */
    PHOTOS,

    /**
     * The question for a rating when the visitor closes the chat after sending a message. The rating
     * of a livechat session belongs to [LIVECHAT]. [ChatbotRating.DISABLED] switches it off as well.
     */
    CONVERSATION_RATING,

    /** The banners set in the Diverge dashboard for the page the chat is opened from. */
    BANNERS,

    /**
     * "Download my data" on the chat's Privacy & Data sheet. The privacy policy and "Delete my data"
     * stay without it; the host then answers requests for a copy of the visitor's data another way.
     */
    DATA_DOWNLOAD
}
