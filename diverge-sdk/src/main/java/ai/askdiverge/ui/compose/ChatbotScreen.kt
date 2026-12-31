package ai.askdiverge.ui.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import ai.askdiverge.ChatbotAttachments
import ai.askdiverge.ChatbotCallbacks
import ai.askdiverge.ChatbotFeature
import ai.askdiverge.ChatbotFont
import ai.askdiverge.ChatbotRating
import ai.askdiverge.ChatbotSessionMetadata
import ai.askdiverge.DivergeEnvironment
import ai.askdiverge.LivechatSessionInfo
import ai.askdiverge.ui.DEFAULT_FEATURES
import ai.askdiverge.ui.compose.theme.screenBackground

/**
 * The chatbot conversation without a sheet, for a full screen or a navigation destination. It is the
 * chat [ChatbotBottomSheet] shows, with the same parameters and behaviour, and a back control in its
 * top bar.
 *
 * It fills the space it is given. Its background reaches behind the system bars and the display
 * cutout and its content stays clear of them, and of the keyboard, counting only the insets the
 * host has not consumed around it. It draws in the host's window, so the keyboard needs the activity
 * to have `android:windowSoftInputMode="adjustResize"`; a sheet has a window of its own.
 *
 * The chat lives in the nearest `ViewModelStoreOwner`. In a navigation destination that is the
 * destination itself, so the chat is kept while another destination covers it, and one opened again
 * after it was popped starts from the visitor's stored conversation.
 *
 * @param chatbotCallbacks the host's implementation of the actions the chatbot delegates to it.
 * @param onDismiss called when the visitor leaves the chat with its back control or the system back
 * (after any conversation-rating prompt). Remove the screen or pop its destination here.
 * @param modifier applied to the screen.
 * @param currentPage the page the chat was opened from, as on [ChatbotBottomSheet].
 * @param fontFamily the font the chat draws in. The host's own is used when null, which needs a
 * Material 3 theme in scope; pass one to set it from a Material 2 or unthemed host. It wins over
 * [font].
 * @param onUrlClick handles links in messages. Links open in the platform handler when null.
 * @param environment which Diverge backend the chat talks to. Defaults to
 * [DivergeEnvironment.PRODUCTION].
 * @param attachments whether the system photo picker is offered, as on [ChatbotBottomSheet].
 * [ChatbotFeature.PHOTOS] in [features] does the same; photos are offered when either says so.
 * Defaults to [ChatbotAttachments.DISABLED]. Read once, when the chat's ViewModel is created.
 * @param rating whether leaving the chat may offer a conversation rating after the visitor has sent
 * a message. The chat asks only when [ChatbotFeature.CONVERSATION_RATING] is in [features] too.
 * Defaults to [ChatbotRating.ENABLED]. Read once, when the chat's ViewModel is created.
 * @param onLivechatSessionChange called on the main thread with the visitor's livechat session, as
 * on [ChatbotBottomSheet]: on each presentation of the screen, then on every change while it is
 * showing and the host is started. Defaults to a no-op.
 * @param sessionMetadata the host's [ChatbotSessionMetadata], the same instance it passes to every
 * other chat. Defaults to null, which sends no metadata. Read once, when the chat's ViewModel is
 * created.
 * @param features the parts of the chat the app shows, the one place to switch each on or off, as on
 * [ChatbotBottomSheet]. Defaults to every [ChatbotFeature] except [ChatbotFeature.PHOTOS], including
 * those a later version adds. [attachments] set to [ChatbotAttachments.PHOTO_LIBRARY] keeps photos
 * on without [ChatbotFeature.PHOTOS]. Read once, when the chat's ViewModel is created.
 * @param currentPageProvider names the page the visitor is on as each message, form submission and
 * livechat handover is sent, as on [ChatbotBottomSheet]. Defaults to null, which sends [currentPage]
 * every time. Pass it by name, not as a trailing lambda.
 * @param font which font the chat draws in when [fontFamily] is null. Defaults to
 * [ChatbotFont.HOST]. Read once, when the chat's ViewModel is created.
 */
@Composable
fun ChatbotScreen(
    chatbotCallbacks: ChatbotCallbacks,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    currentPage: String? = null,
    fontFamily: FontFamily? = null,
    onUrlClick: ((String) -> Unit)? = null,
    environment: DivergeEnvironment = DivergeEnvironment.PRODUCTION,
    attachments: ChatbotAttachments = ChatbotAttachments.DISABLED,
    rating: ChatbotRating = ChatbotRating.ENABLED,
    onLivechatSessionChange: (LivechatSessionInfo) -> Unit = {},
    sessionMetadata: ChatbotSessionMetadata? = null,
    features: Set<ChatbotFeature> = DEFAULT_FEATURES,
    currentPageProvider: (suspend () -> Result<String?>)? = null,
    font: ChatbotFont = ChatbotFont.HOST
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    ChatbotPresentation(
        chatbotCallbacks = chatbotCallbacks,
        onDismiss = onDismiss,
        currentPage = currentPage,
        fontFamily = fontFamily,
        onUrlClick = onUrlClick,
        environment = environment,
        attachments = attachments,
        rating = rating,
        onLivechatSessionChange = onLivechatSessionChange,
        sessionMetadata = sessionMetadata,
        features = features,
        currentPageProvider = currentPageProvider,
        font = font,
        hasNavigateBackIcon = true,
        // A popped destination stays on screen for its exit animation, no longer started. A second
        // back then would pop the destination under it too.
        acceptsBack = { lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
    ) { _, chat ->
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.screenBackground
        ) {
            Box(
                modifier = Modifier.windowInsetsPadding(
                    WindowInsets.systemBars.union(WindowInsets.displayCutout)
                )
            ) {
                chat()
            }
        }
    }
}
