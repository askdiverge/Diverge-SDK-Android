package ai.askdiverge.ui.compose.theme.font

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import java.io.File
import java.io.IOException

/**
 * The faces of [file] as a family, or null when the font is sound but this Android version cannot
 * use it: Android 7 reads no collection. Throws when the file is damaged.
 *
 * Every typeface is created here, off the main thread, so drawing never opens the file and a damaged
 * one is found before it is used. Weights the file lacks are synthesised by Compose. When a
 * collection holds two faces of one weight and style, the first is used.
 */
internal fun readFontFamily(file: File): FontFamily? {
    val faces = readFontFileFaces(file)
    val fonts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        faces.flatMap { face -> face.weights.mapNotNull { face.toFont(file, it) } }
    } else {
        // Android 7 reads the first face of a file only, and a collection's may be any weight.
        if (faces.size > 1) return null
        val face = faces.first()
        listOf(LoadedFont(Typeface.createFromFile(file), face.weights.first(), face.isItalic))
    }
    if (fonts.isEmpty()) throw IOException("The platform could read no face of the font")
    return FontFamily(fonts.distinctBy { it.weight to it.style })
}

@RequiresApi(Build.VERSION_CODES.O)
private fun FontFileFace.toFont(
    file: File,
    weight: Int
): LoadedFont? {
    val builder = Typeface.Builder(file).setTtcIndex(index)
    if (isVariable) builder.setFontVariationSettings("'wght' $weight").setWeight(weight)
    // Null when the platform cannot read the face.
    val typeface: Typeface? = builder.build()
    return typeface?.let { LoadedFont(it, weight, isItalic) }
}

/** A Compose font over a [typeface] that is already in memory. */
private class LoadedFont(
    val typeface: Typeface,
    weight: Int,
    isItalic: Boolean
) : AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {

    override val weight = FontWeight(weight)

    override val style = if (isItalic) FontStyle.Italic else FontStyle.Normal

    private object Loader : TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface =
            (font as LoadedFont).typeface

        override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface =
            loadBlocking(context, font)
    }
}
