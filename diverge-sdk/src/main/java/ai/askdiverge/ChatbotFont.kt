package ai.askdiverge

/**
 * Which font the chat draws in when the host passes no `fontFamily`.
 *
 * Defaults to [HOST] on [ai.askdiverge.ui.compose.ChatbotBottomSheet] and
 * [ai.askdiverge.ui.compose.ChatbotScreen]. Pass [DASHBOARD] to follow the font chosen for the
 * chatbot in the Diverge dashboard, as the web widget and the iOS SDK do.
 */
enum class ChatbotFont {

    /** The font of the host's Material 3 theme. */
    HOST,

    /**
     * The Android font set for the chatbot in the Diverge dashboard, or Diverge's default font when
     * none is set there. The chat downloads it once and keeps it under the app's cache directory,
     * one font at a time. The chat opens in the [HOST] font and changes when the dashboard's is
     * ready; it stays in the [HOST] font when that one cannot be downloaded or read. Android 7
     * cannot read a font collection (`.ttc`), so the [HOST] font stays there too.
     */
    DASHBOARD
}
