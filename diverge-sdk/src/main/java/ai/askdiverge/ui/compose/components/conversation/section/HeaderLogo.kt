package ai.askdiverge.ui.compose.components.conversation.section

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.size.Dimension
import ai.askdiverge.domain.model.AttachmentUrl
import ai.askdiverge.domain.model.config.theme.header.HeaderAlignment
import ai.askdiverge.domain.model.config.theme.header.ThemeHeader

private val LOGO_HEIGHT = 40.dp

/** A chatbot logo that has loaded, and where the header places it. */
internal data class HeaderLogo(
    val painter: Painter,
    val alignment: Alignment
)

/**
 * Loads the logo [header] names. Null while it loads, when the chatbot has none and when it cannot
 * be loaded, so the conversation adds the logo's item, and the spacing around it, only for a logo
 * it can draw. Called outside the list, where a loaded logo is kept while it is scrolled away.
 */
@Composable
internal fun rememberHeaderLogo(header: ThemeHeader?): HeaderLogo? {
    val url = header?.logoUrl?.let(AttachmentUrl::loadableOrNull) ?: return null
    val context = LocalPlatformContext.current
    val heightPx = with(LocalDensity.current) { LOGO_HEIGHT.roundToPx() }
    val painter = rememberAsyncImagePainter(
        model = remember(context, url, heightPx) { headerLogoRequest(context, url, heightPx) },
        imageLoader = SingletonImageLoader.get(context),
        contentScale = ContentScale.Fit
    )
    val state by painter.state.collectAsState()
    if (state !is AsyncImagePainter.State.Success) return null
    return HeaderLogo(painter = painter, alignment = header.alignment.toLogoAlignment())
}

/**
 * The Coil request for the logo at [url], decoded for the height it is drawn at. The logo is part of
 * the chatbot's configuration, so it is cached as the assistant's avatar is, on disk too.
 */
internal fun headerLogoRequest(
    context: PlatformContext,
    url: String,
    heightPx: Int
): ImageRequest = ImageRequest.Builder(context)
    .data(url)
    .size(Dimension.Undefined, Dimension(heightPx))
    .build()

/** An alignment this version does not know places the logo at the start, as on iOS. */
internal fun HeaderAlignment.toLogoAlignment(): Alignment = when (this) {
    HeaderAlignment.CENTER -> Alignment.Center
    HeaderAlignment.RIGHT -> Alignment.CenterEnd
    HeaderAlignment.LEFT,
    HeaderAlignment.UNKNOWN -> Alignment.CenterStart
}

/** The logo is decorative: the top bar already names the assistant. */
internal fun LazyListScope.headerLogo(logo: HeaderLogo) = item {
    Image(
        painter = logo.painter,
        contentDescription = null,
        modifier = Modifier
            .fillMaxWidth()
            .height(LOGO_HEIGHT),
        alignment = logo.alignment,
        contentScale = ContentScale.Fit
    )
}
