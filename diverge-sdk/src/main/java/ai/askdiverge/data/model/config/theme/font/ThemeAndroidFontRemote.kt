package ai.askdiverge.data.model.config.theme.font

import androidx.annotation.Keep
import com.squareup.moshi.JsonClass

/**
 * The font the backend hosts for the Android SDK.
 *
 * @property sha256 digest of the file's bytes, the key the downloaded font is cached under. Null
 * when the backend sends none; the font is then not loaded.
 */
@Keep
@JsonClass(generateAdapter = true)
internal data class ThemeAndroidFontRemote(
    val asset_url: String,
    val sha256: String? = null
)
