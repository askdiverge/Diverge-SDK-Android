package ai.askdiverge.ui.compose

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.compose.collectAsLazyPagingItems
import ai.askdiverge.ChatbotAttachments
import ai.askdiverge.ChatbotCallbacks
import ai.askdiverge.ChatbotFeature
import ai.askdiverge.ChatbotFont
import ai.askdiverge.ChatbotRating
import ai.askdiverge.ChatbotSessionMetadata
import ai.askdiverge.DivergeEnvironment
import ai.askdiverge.LivechatSessionInfo
import ai.askdiverge.ui.ChatbotViewModel
import ai.askdiverge.ui.attachment.AttachmentUiCallbacks
import ai.askdiverge.ui.compose.components.ChatbotContent
import ai.askdiverge.ui.compose.theme.ChatbotTheme
import ai.askdiverge.ui.page.CurrentPageProvider
import ai.askdiverge.ui.suggestion.SuggestionUiCallbacks
import java.io.File

/** Under the app's cache directory, which the system may clear at any time. */
private const val FONT_DIRECTORY = "ai.askdiverge/fonts"

/**
 * The chat without the container it is shown in: its ViewModel, everything that follows its time on
 * screen, its theme, back handling and content. The public composables supply the container, so the
 * chat behaves the same in each. Parameters without a description are those of [ChatbotBottomSheet].
 *
 * @param hasNavigateBackIcon whether the top bar has a back control, for a container the visitor
 * cannot close another way.
 * @param acceptsBack whether back may close the chat now; a back it refuses does nothing.
 * @param container draws `chat` in the chat's theme. `canDismiss` asks whether the container may
 * close now; it returns false when the conversation-rating prompt opened instead.
 */
@Composable
internal fun ChatbotPresentation(
    chatbotCallbacks: ChatbotCallbacks,
    onDismiss: () -> Unit,
    currentPage: String?,
    fontFamily: FontFamily?,
    onUrlClick: ((String) -> Unit)?,
    environment: DivergeEnvironment,
    attachments: ChatbotAttachments,
    rating: ChatbotRating,
    onLivechatSessionChange: (LivechatSessionInfo) -> Unit,
    sessionMetadata: ChatbotSessionMetadata?,
    features: Set<ChatbotFeature>,
    currentPageProvider: (suspend () -> Result<String?>)?,
    font: ChatbotFont,
    hasNavigateBackIcon: Boolean,
    acceptsBack: () -> Boolean = { true },
    container: @Composable (canDismiss: () -> Boolean, chat: @Composable () -> Unit) -> Unit
) {
    val appContext = LocalContext.current.applicationContext
    val loadsDashboardFont = fontFamily == null && font == ChatbotFont.DASHBOARD
    val viewModel: ChatbotViewModel = viewModel(
        factory = ChatbotViewModel.factory(
            chatbotCallbacks = chatbotCallbacks,
            environment = environment,
            currentPage = currentPage,
            attachments = attachments,
            rating = rating,
            sessionMetadata = sessionMetadata,
            features = features,
            fontDirectory = { File(appContext.cacheDir, FONT_DIRECTORY) }.takeIf { loadsDashboardFont }
        )
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val historyPagingItems = viewModel.historyMessages.collectAsLazyPagingItems()

    LaunchedEffect(Unit) { viewModel.onSheetOpened(currentPage) }
    // Attached while the chat is composed, so the ViewModel that outlives it asks the latest lambda
    // and holds on to none of the host's.
    val latestPageProvider by rememberUpdatedState(currentPageProvider)
    DisposableEffect(viewModel) {
        val provider: CurrentPageProvider = {
            latestPageProvider?.invoke() ?: Result.success(null)
        }
        viewModel.onCurrentPageProviderAttached(provider)
        onDispose { viewModel.onCurrentPageProviderDetached(provider) }
    }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    // Saved across a configuration change, so a rating dismiss sent while the chat is recreated
    // still closes it and an open rating prompt stays; a chat the host opens again starts false
    // and drops a dismiss and a prompt left from before.
    //
    // Collected only while started, as back is: a popped destination runs on for its exit animation,
    // and a rating stored during it would pop the destination under it too. A dismiss sent while the
    // host is stopped waits for it to start.
    var collectsDismiss by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        if (!collectsDismiss) {
            viewModel.onNewPresentation()
            collectsDismiss = true
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.dismissEvents.collect { currentOnDismiss() }
        }
    }
    // Livechat polls only while the chat is on screen and the host is started.
    LifecycleStartEffect(viewModel) {
        viewModel.onChatVisible()
        onStopOrDispose { viewModel.onChatHidden() }
    }
    // Delivered from here, not the ViewModel that outlives it, so the latest lambda hears the
    // session: once per presentation, then on each change while started.
    val livechatSessionInfo by viewModel.livechatSessionChanges
        .collectAsStateWithLifecycle(initialValue = null)
    val currentOnLivechatSessionChange by rememberUpdatedState(onLivechatSessionChange)
    LaunchedEffect(livechatSessionInfo) {
        livechatSessionInfo?.let(currentOnLivechatSessionChange)
    }

    val requestDismiss = {
        if (acceptsBack() && viewModel.onSheetDismissRequested()) {
            onDismiss()
        }
    }

    ChatbotTheme(
        theme = uiState.theme,
        fontFamily = fontFamily ?: uiState.dashboardFont
    ) {
        container(viewModel::onSheetDismissRequested) {
            // Back asks the rating gate before the container moves, and either the prompt opens or
            // the chat closes. In a sheet this also takes the back before Material's own predictive
            // back, which scales the sheet down during the gesture and leaves it scaled when the
            // gate then holds the close for the prompt.
            BackHandler(onBack = requestDismiss)
            ChatbotContent(
                uiState = uiState,
                historyPagingItems = historyPagingItems,
                hasNavigateBackIcon = hasNavigateBackIcon,
                onInputChange = viewModel::onInputChanged,
                onPostMessage = viewModel::postMessage,
                onScrolledToMessage = viewModel::onScrolledToMessage,
                onSnackbarConsumed = viewModel::onSnackbarConsumed,
                onSheetRequested = viewModel::onSheetRequested,
                onSheetDismissed = viewModel::onSheetDismissed,
                onNavigateBack = requestDismiss,
                onRetry = viewModel::retry,
                onHistoryLoadFailed = viewModel::onHistoryLoadFailed,
                modifier = Modifier.fillMaxSize(),
                onDeleteChatData = viewModel::deleteChatData,
                offersDataDownload = viewModel.offersDataDownload,
                onExportChatData = viewModel::exportMyData,
                onExportRequested = viewModel::onExportRequested,
                onExportUnavailable = viewModel::onExportUnavailable,
                onResetConversation = viewModel::onResetClick,
                onFormEnsure = viewModel::onFormEnsure,
                onFormValueChange = viewModel::onFormValueChanged,
                onFormSubmit = viewModel::onFormSubmit,
                onFormReload = viewModel::onFormReload,
                offersAttachments = viewModel.offersAttachments,
                onFormPhotoPicked = viewModel::onFormPhotoPicked,
                onFormFileRemoved = viewModel::onFormFileRemoved,
                onTicketAttachmentRemoved = viewModel::onTicketAttachmentRemoved,
                onLivechatControlClick = viewModel::onLivechatControlClick,
                onConfirmLeaveLivechat = viewModel::onConfirmLeaveLivechat,
                onDismissLeaveLivechat = viewModel::onDismissLeaveLivechat,
                onAcceptHumanAgent = viewModel::onAcceptHumanAgent,
                onDeclineHumanAgent = viewModel::onDeclineHumanAgent,
                attachmentCallbacks = AttachmentUiCallbacks(
                    freshUrl = viewModel::freshAttachmentUrl,
                    onOpen = viewModel::onAttachmentOpen
                ),
                openUrlEvents = viewModel.openUrlEvents,
                onOpenUrlFailed = viewModel::onOpenUrlFailed,
                onWaitingFormValueChange = viewModel::onWaitingFormValueChanged,
                onWaitingFormSave = viewModel::onWaitingFormSave,
                onLivechatRatingScore = viewModel::onLivechatRatingScore,
                onLivechatRatingCommentChange = viewModel::onLivechatRatingCommentChanged,
                onLivechatRatingSend = viewModel::onLivechatRatingSend,
                onLivechatRatingSkip = viewModel::onLivechatRatingSkip,
                onConversationRatingScore = viewModel::onConversationRatingScore,
                onConversationRatingCommentChange = viewModel::onConversationRatingCommentChanged,
                onConversationRatingSend = viewModel::onConversationRatingSend,
                onConversationRatingSkip = viewModel::onConversationRatingSkip,
                onConversationRatingCancel = viewModel::onConversationRatingCancel,
                canAttach = viewModel.canAttachConsideringLivechat(),
                onComposerPhotoPicked = viewModel::onComposerPhotoPicked,
                onComposerPhotoPickDismissed = viewModel::onComposerPhotoPickDismissed,
                onRemovePendingAttachment = viewModel::onRemovePendingAttachment,
                onImageUploadPromptAddPhoto = viewModel::onImageUploadPromptAddPhoto,
                suggestionCallbacks = SuggestionUiCallbacks(
                    canSend = viewModel.canPostPrompt(),
                    onSend = viewModel::postPrompt
                ),
                onBannerDismiss = viewModel::dismissBanner,
                onUrlClick = onUrlClick
            )
        }
    }
}
