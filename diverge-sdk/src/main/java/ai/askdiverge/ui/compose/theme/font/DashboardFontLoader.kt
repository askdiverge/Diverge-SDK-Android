package ai.askdiverge.ui.compose.theme.font

import androidx.compose.ui.text.font.FontFamily
import ai.askdiverge.domain.font.FontFiles
import ai.askdiverge.domain.logging.ChatbotLogger
import ai.askdiverge.domain.model.config.theme.font.ThemeAndroidFont
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Loads the font `/config` names for Android, from the device when it has been downloaded before.
 *
 * @param read makes a family of a font file. Null when the font is sound but of no use on this
 * device; throws when the file is damaged.
 * @param ioDispatcher where the download and all file access run.
 */
internal class DashboardFontLoader(
    private val files: FontFiles,
    private val read: (File) -> FontFamily?,
    private val ioDispatcher: CoroutineDispatcher
) {

    /**
     * Null when the font cannot be had, with the reason logged, or when this Android version cannot
     * use it; the chat keeps the host's font.
     */
    suspend fun load(font: ThemeAndroidFont): FontFamily? = withContext(ioDispatcher) {
        // Without a hash there is no slot to keep the font in.
        val sha256 = font.sha256 ?: return@withContext null
        try {
            oneAtATime.withLock {
                readOrDiscard(files.fetch(assetUrl = font.assetUrl, sha256 = sha256))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (error: Exception) {
            ChatbotLogger.logError(error)
            null
        }
    }

    // A damaged file is dropped, so the next chat downloads it again instead of failing on it forever.
    // A sound one this device cannot use stays, so no later chat downloads it for nothing.
    private fun readOrDiscard(file: File): FontFamily? = try {
        read(file)
    } catch (error: Exception) {
        file.delete()
        throw error
    }

    private companion object {
        // Every chat of the app keeps its font in the same place and clears out what it finds there, so
        // loads take turns: none deletes the file another is still writing or reading.
        val oneAtATime = Mutex()
    }
}
