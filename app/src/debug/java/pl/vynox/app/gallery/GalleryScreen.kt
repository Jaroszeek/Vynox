package pl.vynox.app.gallery

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.AppTheme
import pl.vynox.app.ui.glass.ColorPicker
import pl.vynox.app.ui.glass.GlassBarItem
import pl.vynox.app.ui.glass.GlassBottomBar
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassDialog
import pl.vynox.app.ui.glass.GlassDrawer
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.glass.GlassSlider
import pl.vynox.app.ui.glass.GlassSnackbarHost
import pl.vynox.app.ui.glass.GlassTopBar
import pl.vynox.app.ui.glass.VynoxSwitchRow
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.labelRes

@Composable
fun GalleryRoute(viewModel: GalleryViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val current = settings ?: return
    VynoxTheme(current) {
        GalleryScreen(current, viewModel::update)
    }
}

private enum class PreviewBackground(@param:StringRes val label: Int) {
    COLORFUL(R.string.gallery_background_colorful),
    GRADIENT(R.string.gallery_background_gradient),
    PLAIN(R.string.gallery_background_plain),
    WHITE(R.string.gallery_background_white),
}

private val BarItems = listOf(
    GlassBarItem(R.string.nav_subscriptions, R.drawable.ic_subscriptions, R.drawable.ic_subscriptions_filled),
    GlassBarItem(R.string.nav_home, R.drawable.ic_home, R.drawable.ic_home_filled),
    GlassBarItem(R.string.nav_shorts, R.drawable.ic_shorts, R.drawable.ic_shorts_filled),
)

@Composable
private fun GalleryScreen(settings: AppSettings, onUpdate: ((AppSettings) -> AppSettings) -> Unit) {
    var background by rememberSaveable { mutableStateOf(PreviewBackground.COLORFUL) }
    var selectedTab by rememberSaveable { mutableIntStateOf(1) }
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var dialogOpen by rememberSaveable { mutableStateOf(false) }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val snackbarMessage = stringResource(R.string.gallery_snackbar_message)
    val undo = stringResource(R.string.action_undo)

    GlassScaffold(
        chrome = {
            GlassTopBar(
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = {
                    GlassIconButton({ drawerOpen = true }, painterResource(R.drawable.ic_menu), stringResource(R.string.action_menu), glass = false)
                },
                title = { Text(stringResource(R.string.gallery_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    GlassIconButton({}, painterResource(R.drawable.ic_search), stringResource(R.string.action_search), glass = false)
                    GlassIconButton({}, painterResource(R.drawable.ic_paste_link), stringResource(R.string.action_paste_link), glass = false)
                },
            )
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                GlassSnackbarHost(snackbarHostState)
                GlassBottomBar(BarItems, selectedTab, { selectedTab = it })
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            GalleryBackdrop(background)
            val bars = WindowInsets.systemBars.asPaddingValues()
            LazyColumn(
                modifier = Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = bars.calculateTopPadding() + 80.dp,
                    bottom = bars.calculateBottomPadding() + 104.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Section(R.string.gallery_section_theme) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppTheme.entries.forEach { theme ->
                                GlassChip(stringResource(theme.labelRes()), theme == settings.theme, { onUpdate { it.copy(theme = theme) } })
                            }
                        }
                    }
                }
                item {
                    Section(R.string.gallery_section_transparency) {
                        GlassSlider(settings.glassTransparency, { value -> onUpdate { it.copy(glassTransparency = value) } })
                    }
                }
                item {
                    Section(R.string.gallery_section_accent) {
                        ColorPicker(Color(settings.customAccent), { color ->
                            onUpdate { it.copy(customAccent = color.toArgb(), theme = AppTheme.CUSTOM) }
                        })
                    }
                }
                item {
                    Section(R.string.gallery_section_background) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PreviewBackground.entries.forEach { kind ->
                                GlassChip(stringResource(kind.label), kind == background, { background = kind })
                            }
                        }
                    }
                }
                item { Section(R.string.gallery_section_buttons) { ButtonsDemo() } }
                item { Section(R.string.gallery_section_switches) { SwitchesDemo() } }
                item { DemoVideoCard() }
                item { SkeletonCard() }
                item {
                    Section(R.string.gallery_section_overlays) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassButton({ dialogOpen = true }) { Text(stringResource(R.string.gallery_open_dialog)) }
                            GlassButton({ sheetOpen = true }) { Text(stringResource(R.string.gallery_open_sheet)) }
                            GlassButton({ scope.launch { snackbarHostState.showSnackbar(snackbarMessage, undo) } }) {
                                Text(stringResource(R.string.gallery_open_snackbar))
                            }
                        }
                    }
                }
            }
            GlassDialog(
                visible = dialogOpen,
                onDismiss = { dialogOpen = false },
                title = stringResource(R.string.gallery_dialog_title),
                text = stringResource(R.string.gallery_dialog_text),
            ) {
                GlassButton({ dialogOpen = false }) { Text(stringResource(R.string.gallery_dialog_cancel)) }
                GlassButton({ dialogOpen = false }, prominent = true) { Text(stringResource(R.string.gallery_dialog_confirm)) }
            }
            GlassBottomSheet(sheetOpen, { sheetOpen = false }) {
                ActionRow(R.drawable.ic_queue_next, R.string.gallery_sheet_queue) { sheetOpen = false }
                ActionRow(R.drawable.ic_playlist_add, R.string.gallery_sheet_playlist) { sheetOpen = false }
                ActionRow(R.drawable.ic_download, R.string.gallery_sheet_download) { sheetOpen = false }
                ActionRow(R.drawable.ic_link, R.string.gallery_sheet_copy) { sheetOpen = false }
            }
            GlassDrawer(drawerOpen, { drawerOpen = false }) {
                Text(stringResource(R.string.app_name), Modifier.padding(24.dp), style = MaterialTheme.typography.headlineSmall)
                ActionRow(R.drawable.ic_history, R.string.gallery_drawer_history) { drawerOpen = false }
                ActionRow(R.drawable.ic_favorite, R.string.gallery_drawer_favorites) { drawerOpen = false }
                ActionRow(R.drawable.ic_playlists, R.string.gallery_drawer_playlists) { drawerOpen = false }
                ActionRow(R.drawable.ic_download, R.string.gallery_drawer_downloads) { drawerOpen = false }
                Spacer(Modifier.weight(1f))
                ActionRow(R.drawable.ic_settings, R.string.gallery_drawer_settings) { drawerOpen = false }
            }
        }
    }
}

@Composable
private fun Section(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun ButtonsDemo() {
    var favorite by remember { mutableStateOf(false) }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassButton({}) {
            Icon(painterResource(R.drawable.ic_download), contentDescription = null, Modifier.size(20.dp))
            Text(stringResource(R.string.gallery_button_glass))
        }
        GlassButton({}, prominent = true) { Text(stringResource(R.string.gallery_button_prominent)) }
        GlassIconButton(
            onClick = { favorite = !favorite },
            painter = painterResource(if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite),
            contentDescription = stringResource(R.string.gallery_favorite),
        )
        GlassIconButton({}, painterResource(R.drawable.ic_more_vert), stringResource(R.string.gallery_more))
    }
}

@Composable
private fun SwitchesDemo() {
    var backgroundPlayback by rememberSaveable { mutableStateOf(true) }
    var autoPip by rememberSaveable { mutableStateOf(false) }
    VynoxSwitchRow(stringResource(R.string.gallery_switch_background), backgroundPlayback, { backgroundPlayback = it })
    VynoxSwitchRow(
        title = stringResource(R.string.gallery_switch_pip),
        checked = autoPip,
        onCheckedChange = { autoPip = it },
        subtitle = stringResource(R.string.gallery_switch_pip_subtitle),
    )
}

@Composable
private fun DemoVideoCard() {
    val colors = VynoxTheme.colors
    GlassCard(Modifier.fillMaxWidth(), onClick = {}) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Brush.linearGradient(listOf(colors.accent.copy(alpha = 0.6f), colors.surface))),
        ) {
            Text(
                text = stringResource(R.string.gallery_card_duration),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(VynoxShapes.Pill)
                    .background(colors.background.copy(alpha = 0.75f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).clip(VynoxShapes.Pill).background(colors.accent.copy(alpha = 0.5f)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.gallery_card_title), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.gallery_card_meta), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.gallery_more))
        }
    }
}

@Composable
private fun SkeletonCard() {
    GlassCard(Modifier.fillMaxWidth()) {
        GlassSkeleton(Modifier.fillMaxWidth().aspectRatio(16f / 9f), RectangleShape)
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassSkeleton(Modifier.size(36.dp), VynoxShapes.Pill)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassSkeleton(Modifier.fillMaxWidth().height(14.dp))
                GlassSkeleton(Modifier.fillMaxWidth(0.6f).height(12.dp))
            }
        }
    }
}

@Composable
private fun ActionRow(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null)
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
    }
}

// Wzór testowy imitujący kolorowe miniatury pod szkłem, więc celowo spoza palety motywu
private val TestPattern = listOf(Color(0xFFFF6B6B), Color(0xFFFFD93D), Color(0xFF6BCB77), Color(0xFF4D96FF), Color(0xFFB983FF))

@Composable
private fun GalleryBackdrop(kind: PreviewBackground) {
    val colors = VynoxTheme.colors
    Canvas(Modifier.fillMaxSize()) {
        when (kind) {
            PreviewBackground.PLAIN -> drawRect(colors.background)
            PreviewBackground.GRADIENT -> drawRect(Brush.verticalGradient(listOf(colors.accent.copy(alpha = 0.5f), colors.background, colors.surface)))
            PreviewBackground.WHITE -> drawRect(Color.White)
            PreviewBackground.COLORFUL -> {
                drawRect(colors.background)
                TestPattern.forEachIndexed { index, color ->
                    drawCircle(
                        color = color,
                        radius = size.width * 0.32f,
                        center = Offset(size.width * ((index * 0.37f + 0.1f) % 1f), size.height * (0.1f + index * 0.2f)),
                    )
                }
            }
        }
    }
}
