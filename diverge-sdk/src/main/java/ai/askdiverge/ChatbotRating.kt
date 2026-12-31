package ai.askdiverge

/**
 * Whether the chat may ask for a conversation rating when the visitor dismisses the sheet after
 * sending at least one message. The SDK owns the prompt and `POST /chat/rate`; the host only
 * chooses whether that close gate runs.
 *
 * Leaving [ChatbotFeature.CONVERSATION_RATING] out of `features` does the same as [DISABLED] and
 * keeps every switch in one place. The chat asks only when both allow it; the default here,
 * [ENABLED], leaves the choice to `features`.
 */
enum class ChatbotRating {

    /**
     * No conversation-rating prompt on dismiss; the sheet's `onDismiss` runs as soon as the sheet
     * is dismissed.
     */
    DISABLED,

    /**
     * With [ChatbotFeature.CONVERSATION_RATING] in `features`, which it is by default: after the
     * visitor has sent a message this session, dismissing the sheet may show a 1–5 rating (optional
     * comment for 1–3) before `onDismiss`. Livechat CSAT still owns the close when that prompt
     * applies.
     */
    ENABLED
}
