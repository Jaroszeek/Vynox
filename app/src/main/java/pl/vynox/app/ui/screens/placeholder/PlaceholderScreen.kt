package pl.vynox.app.ui.screens.placeholder

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.components.VideoCardSkeleton
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.theme.VynoxTheme

/** Zaślepka ekranu, który powstanie w kolejnych etapach; lista szkieletów pozwala sprawdzić przewijanie. */
@Composable
fun PlaceholderScreen(
    @StringRes title: Int,
    @DrawableRes icon: Int,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { PlaceholderCard(title, icon) }
        items(6) { VideoCardSkeleton(Modifier.padding(horizontal = 16.dp)) }
    }
}

@Composable
private fun PlaceholderCard(@StringRes title: Int, @DrawableRes icon: Int) {
    val colors = VynoxTheme.colors
    GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(40.dp), tint = colors.accent)
            Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.placeholder_message), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun PlaceholderScreenPreview() {
    VynoxTheme { PlaceholderScreen(R.string.nav_home, R.drawable.ic_home, PaddingValues(vertical = 16.dp)) }
}
