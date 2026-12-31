package ai.askdiverge.ui.compose

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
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

private val SHEET_CORNER_RADIUS = 28.dp

/**
 * The chatbot conversation presented as a modal bottom sheet. [ChatbotScreen] shows the same chat
 * without a sheet.
 *
 * @param chatbotCallbacks the host's implementation of the actions the chatbot delegates to it.
 * @param onDismiss called when the sheet has been dismissed (after any conversation-rating prompt).
 * @param modifier applied to the sheet.
 * @param currentPage the page the sheet was opened from. It is sent to the Diverge backend with
 * each message, form submission and livechat handover for which [currentPageProvider] names no page.
 * It is also sent each time the chat connects and each time the sheet opens, before the visitor has
 * sent anything, to pick the banners for that page. No page is sent when null.
 * @param fontFamily the font the chat draws in. The host's own is used when null, which needs a
 * Material 3 theme in scope; pass one to set it from a Material 2 or unthemed host. It wins over
 * [font].
 * @param onUrlClick handles links in messages. Links open in the platform handler when null.
 * @param environment which Diverge backend the chat talks to. Defaults to
 * [DivergeEnvironment.PRODUCTION].
 * @param attachments whether the system photo picker is offered: in the composer, to send photos
 * to the assistant or a live agent, on the card shown when the assistant asks for a photo, and in
 * form file fields and support-ticket photos. [ChatbotFeature.PHOTOS] in [features] does the same,
 * next to the chat's other switches; photos are offered when either says so. Defaults to
 * [ChatbotAttachments.DISABLED], which leaves the choice to [features].
 * Read once, when the chat's ViewModel is created: a different value passed while the sheet's
 * ViewModel is alive has no effect.
 * @param rating whether dismissing the sheet may offer a conversation rating after the visitor has
 * sent a message. Read once, when the chat's ViewModel is created: a different value passed while
 * the sheet's ViewModel is alive has no effect. Leaving [ChatbotFeature.CONVERSATION_RATING] out of
 * [features] switches it off too, next to the chat's other switches; the chat asks only when both
 * allow it. Defaults to [ChatbotRating.ENABLED], which leaves the choice to [features]; pass
 * [ChatbotRating.DISABLED] to call [onDismiss] immediately on dismiss.
 * @param onLivechatSessionChange called on the main thread with the visitor's livechat session
 * ([LivechatSessionInfo]) once it has been read: on each presentation of the sheet, then on every
 * change of status or agent name while the sheet is on screen and the host is started. Use it for
 * host badges or to offer reopening a chat the visitor closed mid-session. Nothing is delivered
 * while the sheet is hidden, where livechat polling stays parked. Defaults to a no-op. The value is
 * the current state, not an event: it can be delivered again unchanged, for example after a
 * configuration change, and rapid intermediate changes may be skipped. Pass it by name, not as a
 * trailing lambda, so that a parameter added after it leaves the call unchanged.
 * @param sessionMetadata the host's [ChatbotSessionMetadata], whose `setMetadata` and
 * `setSignedMetadata` calls are sent to the visitor's session while this chat is on screen with a
 * session. Pass the same instance to every sheet. Read once, when the chat's ViewModel is created:
 * a different value passed while the sheet's ViewModel is alive has no effect. Defaults to null,
 * which sends no metadata.
 * @param features the parts of the chat the app shows, the one place to switch each on or off. The
 * chat leaves out what belongs to a feature outside the set, except that [attachments] set to
 * [ChatbotAttachments.PHOTO_LIBRARY] keeps photos on without [ChatbotFeature.PHOTOS]. It requests
 * product recommendations, contact forms and livechat from the backend with every call; each reaches
 * the visitor when it is also switched on for the chatbot in the Diverge dashboard. Read once, when
 * the chat's ViewModel is created: a different value passed while the sheet's ViewModel is alive has
 * no effect. Without [ChatbotFeature.LIVECHAT] the chat does not look for an open livechat session:
 * [onLivechatSessionChange] reports [LivechatSessionInfo.Status.INACTIVE] even while the visitor is
 * with an agent elsewhere, and their messages here are then refused until that session closes.
 * Defaults to every [ChatbotFeature] except [ChatbotFeature.PHOTOS], including those a later version
 * adds.
 * @param currentPageProvider names the page the visitor is on as each message, form submission and
 * livechat handover is sent, for an app whose page changes while the chat is open. What it returns
 * is forwarded to the Diverge backend as it is; describe the screen, never the person. When it
 * returns null or a failure, throws or takes longer than 2 seconds, [currentPage] is sent instead.
 * Called on the main thread, and again for a later send before an earlier call has returned; it is
 * cancelled when that send is. Suspend rather than block: a hook that blocks the main thread blocks
 * the chat, and the 2 seconds cannot cut it short. Banners keep following [currentPage]. Defaults to null, which sends
 * [currentPage] every time. Pass it by name, not as a trailing lambda, so that a parameter added
 * after it leaves the call unchanged.
 * @param font which font the chat draws in when [fontFamily] is null. Read once, when the chat's
 * ViewModel is created: a different value passed while the sheet's ViewModel is alive has no effect.
 * Defaults to [ChatbotFont.HOST]; pass [ChatbotFont.DASHBOARD] to use the font set for the chatbot in
 * the Diverge dashboard, which the chat downloads and keeps in the app's cache directory.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatbotBottomSheet(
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
        hasNavigateBackIcon = false
    ) { canDismiss, chat ->
        val sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { newValue -> newValue != SheetValue.Hidden || canDismiss() }
        )

        ModalBottomSheet(
            // Material3 1.4 asks confirmValueChange before a swipe, scrim tap or back press hides
            // the sheet, and calls this even when that vetoed the hide. A hidden sheet closes; a
            // visible one asks the gate, which returns false while the rating prompt is open.
            onDismissRequest = {
                if (!sheetState.isVisible || canDismiss()) {
                    onDismiss()
                }
            },
            sheetState = sheetState,
            shape = RoundedCornerShape(
                topStart = SHEET_CORNER_RADIUS,
                topEnd = SHEET_CORNER_RADIUS
            ),
            containerColor = MaterialTheme.colorScheme.screenBackground,
            tonalElevation = 0.dp,
            // The top inset is already applied by statusBarsPadding() on the sheet itself.
            contentWindowInsets = {
                WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            },
            modifier = modifier.statusBarsPadding()
        ) {
            chat()
        }
    }
}
