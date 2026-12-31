package ai.askdiverge.ui.compose.theme.font

import androidx.compose.ui.text.font.FontFamily
import ai.askdiverge.domain.font.FontFiles
import ai.askdiverge.domain.logging.ChatbotLogger
import ai.askdiverge.domain.model.config.theme.font.ThemeAndroidFont
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Loads the font `/config` names for Android, from the device when it has been downloaded before.
 *
 * @param read makes a family of a font file, or null when it holds no usable font.
 * @param ioDispatcher where the download and all file access run.
 */
internal class DashboardFontLoader(
    private val files: FontFiles,
    private val read: (File) -> FontFamily?,
    private val ioDispatcher: CoroutineDispatcher
) {

    /** Null, with the reason logged, when the font cannot be had; the chat keeps the host's font. */
    suspend fun load(font: ThemeAndroidFont): FontFamily? = withContext(ioDispatcher) {
        // Without a hash there is no slot to keep the font in.
        val sha256 = font.sha256 ?: return@withContext null
        try {
            readOrDiscard(files.fetch(assetUrl = font.assetUrl, sha256 = sha256))
        } catch (e: CancellationException) {
            throw e
        } catch (error: Exception) {
            ChatbotLogger.logError(error)
            null
        }
    }

    // An unusable file is dropped, so the next chat downloads it again instead of failing on it
    // forever.
    private fun readOrDiscard(file: File): FontFamily {
        var family: FontFamily? = null
        try {
            family = read(file)
        } finally {
            if (family == null) file.delete()
        }
        return family ?: throw IOException("The chatbot's font could not be read")
    }
}
