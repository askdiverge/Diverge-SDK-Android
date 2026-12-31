package ai.askdiverge.ui.page

import ai.askdiverge.domain.logging.ChatbotLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** The host's `currentPageProvider`: the page the visitor is on when it is called. */
internal typealias CurrentPageProvider = suspend () -> Result<String?>

/** How long a send waits for the host to name the page. */
internal const val CURRENT_PAGE_TIMEOUT_MS = 2_000L

/**
 * The page to send now: the one [provider] names, or [openedFrom] when there is no provider or it
 * names none. A provider that throws, fails or takes longer than [CURRENT_PAGE_TIMEOUT_MS] counts as
 * naming none. It is cancelled once it is given up on or the send is, and neither waits for it to
 * stop, so a hook that ignores cancellation or never resumes does not hold back what the visitor
 * sent.
 */
internal suspend fun resolveCurrentPage(
    provider: CurrentPageProvider?,
    openedFrom: String?
): String? {
    if (provider == null) return openedFrom
    // In a scope of its own: a timeout or a cancelled send waits for its children to finish, and this
    // one may never do so.
    val hook = CoroutineScope(currentCoroutineContext().minusKey(Job))
        .async(start = CoroutineStart.UNDISPATCHED) { provider() }
    val page = try {
        withTimeoutOrNull(CURRENT_PAGE_TIMEOUT_MS) { hook.await() }
            ?.onFailure(ChatbotLogger::logError)
            ?.getOrNull()
    } catch (_: CancellationException) {
        // The send itself was cancelled, or the hook's own work was; only the first stops the send.
        currentCoroutineContext().ensureActive()
        null
    } catch (error: Exception) {
        ChatbotLogger.logError(error)
        null
    } finally {
        hook.cancel()
    }
    return page ?: openedFrom
}
