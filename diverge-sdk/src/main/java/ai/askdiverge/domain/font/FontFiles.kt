package ai.askdiverge.domain.font

import java.io.File

/** The chatbot's font files, kept on the device once downloaded. */
internal fun interface FontFiles {

    /** The font named [sha256], downloaded from [assetUrl] when needed. Throws when it cannot be had. */
    suspend fun fetch(
        assetUrl: String,
        sha256: String
    ): File
}
