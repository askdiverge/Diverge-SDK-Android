package ai.askdiverge.ui.compose.extension

import androidx.compose.ui.platform.UriHandler

/**
 * Opens [uri], or does nothing when no app on the device can open it, as for links in messages. The
 * platform handler throws in that case, which would otherwise end the host app.
 */
internal fun UriHandler.openUriIfPossible(uri: String) {
    try {
        openUri(uri)
    } catch (_: IllegalArgumentException) {
        // The tap does nothing.
    }
}
