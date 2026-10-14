package pl.vynox.app.ui.screens.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.domain.link.LinkMatch
import pl.vynox.app.domain.link.YouTubeLink
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/**
 * Wyszukiwarka; na razie samo pole (wyniki dojdą w Etapie 7). Wklejony link YouTube od razu
 * otwiera film, a szukanie z linkiem w polu też go otwiera.
 */
@Composable
fun SearchScreen(
    initialQuery: String,
    contentPadding: PaddingValues,
    onOpenLink: (LinkMatch) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VynoxTheme.colors
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val openLink = { match: LinkMatch ->
        keyboard?.hide()
        onOpenLink(match)
    }
    LaunchedEffect(Unit) { if (initialQuery.isEmpty()) focusRequester.requestFocus() }
    Column(
        modifier.fillMaxSize().padding(contentPadding).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        GlassSurface(Modifier.fillMaxWidth().height(52.dp), shape = VynoxShapes.Pill, contentAlignment = Alignment.CenterStart) {
            Row(
                Modifier.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = colors.textSecondary)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { text ->
                            // Tylko nowo wklejony link; pisanie dalej w polu z linkiem nie otwiera go ponownie
                            val link = YouTubeLinkParser.find(text)
                            if (link != null && link.link.opensVideo() && link.link != YouTubeLinkParser.find(query)?.link) openLink(link)
                            query = text
                        },
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { YouTubeLinkParser.find(query)?.takeIf { it.link.opensVideo() }?.let(openLink) }),
                    )
                }
            }
        }
        Text(stringResource(R.string.placeholder_message), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
    }
}

private fun YouTubeLink.opensVideo() = this is YouTubeLink.Video || this is YouTubeLink.Short

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun SearchScreenPreview() {
    VynoxTheme { SearchScreen("lofi", PaddingValues(vertical = 16.dp), onOpenLink = {}) }
}
