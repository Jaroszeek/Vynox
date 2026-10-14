package pl.vynox.app.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassDialog
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Szklana sekcja ekranu ustawień. */
@Composable
fun SettingsSection(@StringRes title: Int, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = VynoxTheme.colors.accent)
            content()
        }
    }
}

/** Klikalny wiersz z tytułem, opcjonalnym opisem i strzałką. */
@Composable
fun SettingsRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val colors = VynoxTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(VynoxShapes.Small)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = colors.textSecondary)
    }
}

/** Wybór jednej z opcji: wiersz pokazuje bieżącą wartość, a dotknięcie otwiera arkusz z listą. */
@Composable
fun <T> ChoiceRow(
    title: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = VynoxTheme.colors
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(title, onClick = { open = true }, modifier = modifier, subtitle = optionLabel(selected), enabled = enabled)
    GlassBottomSheet(visible = open, onDismiss = { open = false }) {
        Text(title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
            options.forEach { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(option == selected, role = Role.RadioButton) {
                            onSelect(option)
                            open = false
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(optionLabel(option), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (option == selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = colors.accent)
                }
            }
        }
    }
}

/** Akcja nieodwracalna (np. czyszczenie danych) z potwierdzeniem w dialogu. */
@Composable
fun ConfirmActionRow(
    title: String,
    confirmTitle: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    SettingsRow(title, onClick = { asking = true }, modifier = modifier, subtitle = subtitle)
    GlassDialog(visible = asking, onDismiss = { asking = false }, title = confirmTitle) {
        GlassButton({ asking = false }) { Text(stringResource(R.string.action_cancel)) }
        GlassButton(
            onClick = {
                asking = false
                onConfirm()
            },
            prominent = true,
        ) { Text(stringResource(R.string.action_clear)) }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun SettingsRowsPreview() {
    VynoxTheme {
        SettingsSection(R.string.settings_playback, Modifier.padding(16.dp)) {
            SettingsRow(stringResource(R.string.settings_sign_in), onClick = {}, subtitle = stringResource(R.string.account_signed_out))
        }
    }
}
