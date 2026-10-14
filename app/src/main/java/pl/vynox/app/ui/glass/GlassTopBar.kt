package pl.vynox.app.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Pływający szklany pasek pod paskiem stanu; przyciski w nim twórz z `GlassIconButton(glass = false)`. */
@Composable
fun GlassTopBar(
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    title: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    GlassSurface(
        modifier = modifier
            .windowInsetsPadding(BarInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(56.dp),
        shape = VynoxShapes.Pill,
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            navigationIcon()
            Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                ProvideTextStyle(MaterialTheme.typography.titleLarge, title)
            }
            actions()
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun GlassTopBarPreview() {
    VynoxTheme {
        GlassTopBar(
            navigationIcon = { GlassIconButton({}, painterResource(R.drawable.ic_menu), stringResource(R.string.action_menu), glass = false) },
            title = { Text(stringResource(R.string.app_name)) },
            actions = {
                GlassIconButton({}, painterResource(R.drawable.ic_search), stringResource(R.string.action_search), glass = false)
                GlassIconButton({}, painterResource(R.drawable.ic_paste_link), stringResource(R.string.action_paste_link), glass = false)
            },
        )
    }
}
