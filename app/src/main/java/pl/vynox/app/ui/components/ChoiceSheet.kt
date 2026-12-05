package pl.vynox.app.ui.components

import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.theme.VynoxTheme

/** Arkusz z listą opcji do wyboru jednej; zamyka się po wyborze. */
@Composable
fun <T> ChoiceSheet(
    visible: Boolean,
    title: String,
    options: List<T>,
    selected: T?,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassBottomSheet(visible = visible, onDismiss = onDismiss) {
        Text(title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
            options.forEach { option ->
                SheetOption(optionLabel(option), option == selected) {
                    onSelect(option)
                    onDismiss()
                }
            }
        }
    }
}

/** Wiersz opcji w arkuszu wyboru; rodzic oznacza listę jako `selectableGroup`. */
@Composable
fun SheetOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = VynoxTheme.colors.accent)
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 420)
@Composable
private fun ChoiceSheetPreview() {
    VynoxTheme {
        GlassScaffold {
            ChoiceSheet(
                visible = true,
                title = stringResource(R.string.player_speed),
                options = PlaybackSpeeds,
                selected = 1f,
                optionLabel = { speedLabel(it) },
                onSelect = {},
                onDismiss = {},
            )
        }
    }
}
