package pl.vynox.app.ui.screens.watch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import pl.vynox.app.domain.link.YouTubeLink
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.domain.model.twitchVideoId
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.components.ContentActions
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.theme.VynoxTheme

/**
 * Tekst z YouTube (opis, komentarz) z klikalnymi linkami; są podkreślone, bo akcent bywa bliski
 * kolorowi tekstu. Linki do YouTube otwierają się w aplikacji, znaczniki czasu tego filmu
 * przewijają odtwarzacz, a pozostałe linki otwiera przeglądarka.
 */
@Composable
fun rememberLinkedText(text: String, isHtml: Boolean, currentVideoId: String, onSeek: (Long) -> Unit): AnnotatedString {
    val actions = LocalContentActions.current
    val uriHandler = LocalUriHandler.current
    val accent = VynoxTheme.colors.accent
    val seek by rememberUpdatedState(onSeek)
    return remember(text, isHtml, accent) {
        if (!isHtml) return@remember AnnotatedString(text)
        val listener = LinkInteractionListener { link ->
            val url = (link as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
            if (!openInApp(url, currentVideoId, actions) { seek(it) }) uriHandler.openUri(url)
        }
        AnnotatedString.fromHtml(text, TextLinkStyles(SpanStyle(color = accent, textDecoration = TextDecoration.Underline)), listener)
    }
}

/** @return false, gdy link nie prowadzi do YouTube i trzeba go otworzyć poza aplikacją */
private fun openInApp(url: String, currentVideoId: String, actions: ContentActions, seek: (Long) -> Unit): Boolean {
    when (val link = YouTubeLinkParser.parse(url)) {
        is YouTubeLink.Video -> if (link.id == currentVideoId && link.startSeconds != null) {
            seek(link.startSeconds * 1000)
        } else {
            actions.openVideo(placeholderVideo(link.id))
        }
        is YouTubeLink.Short -> actions.openVideo(placeholderVideo(link.id))
        is YouTubeLink.Playlist -> actions.openPlaylist(link.id)
        is YouTubeLink.Channel -> actions.openChannel(link.id)
        is YouTubeLink.Live -> actions.openVideo(placeholderVideo(twitchVideoId(link.login)))
        null -> return false
    }
    return true
}
