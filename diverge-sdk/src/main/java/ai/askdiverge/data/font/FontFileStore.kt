package ai.askdiverge.data.font

import ai.askdiverge.domain.font.FontFiles
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request

private val SHA_256 = Regex("[0-9a-f]{64}")

/**
 * Keeps the chatbot's font on disk, one file at a time, named by the hash `/config` sends: an
 * unchanged font is read from there and a changed one replaces it. The hash names the slot; it is
 * not verified against the bytes.
 *
 * @param directory where the font is kept, read on the caller's thread at each [fetch].
 * @param client a client of its own, so a font download carries no visitor token or SDK header.
 */
internal class FontFileStore(
    private val directory: () -> File,
    private val client: OkHttpClient
) : FontFiles {

    /**
     * The font named [sha256], downloaded from [assetUrl] unless it is already here. Blocks its
     * thread; cancelling the caller interrupts the download. Throws when it cannot be had.
     */
    override suspend fun fetch(
        assetUrl: String,
        sha256: String
    ): File {
        // The hash becomes a file name, so nothing but a hash may.
        require(SHA_256.matches(sha256)) { "The font's sha256 is not a SHA-256 hex digest" }
        val directory = directory()
        val slot = File(directory, sha256)
        if (slot.isFile) return slot

        directory.mkdirs()
        // Moved into the slot once complete, so a download cut short never fills it.
        val partial = File.createTempFile("font", null, directory)
        try {
            runInterruptible { download(assetUrl, partial) }
            directory.listFiles().orEmpty()
                .filter { it != slot && it != partial }
                .forEach { it.delete() }
            // Another chat in this app may have stored the same font meanwhile.
            if (!partial.renameTo(slot) && !slot.isFile) throw IOException("The font could not be stored")
        } finally {
            partial.delete()
        }
        return slot
    }

    private fun download(
        assetUrl: String,
        destination: File
    ) {
        client.newCall(Request.Builder().url(assetUrl).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Font download failed: ${response.code}")
            destination.outputStream().use { response.body.byteStream().copyTo(it) }
        }
    }
}
