package pl.vynox.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.core.AppError
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.theme.VynoxTheme

/** Komunikat zamiast listy: pusto albo błąd, z opcjonalnym „Spróbuj ponownie”. */
@Composable
fun ScreenMessage(
    text: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        icon?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(48.dp), tint = VynoxTheme.colors.textSecondary) }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = VynoxTheme.colors.textSecondary, textAlign = TextAlign.Center)
        onRetry?.let { GlassButton(onClick = it, prominent = true) { Text(stringResource(R.string.action_retry)) } }
    }
}

@Composable
fun ErrorMessage(error: AppError, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    ScreenMessage(stringResource(error.messageRes()), modifier, onRetry = onRetry)
}

/** Stopka listy: ładowanie kolejnej strony albo jej błąd z ponowieniem. */
@Composable
fun LoadMoreFooter(loading: Boolean, failed: Boolean, onRetry: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        when {
            loading -> CircularProgressIndicator(Modifier.size(28.dp), color = VynoxTheme.colors.accent)
            failed -> ScreenMessage(stringResource(R.string.error_load_more), onRetry = onRetry)
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun ScreenMessagePreview() {
    VynoxTheme {
        Column {
            ErrorMessage(AppError.NoInternet(), onRetry = {})
            ScreenMessage(stringResource(R.string.search_no_results), icon = R.drawable.ic_search)
        }
    }
}
