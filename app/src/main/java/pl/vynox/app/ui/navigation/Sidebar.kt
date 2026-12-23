package pl.vynox.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import coil3.compose.AsyncImage
import pl.vynox.app.BuildConfig
import pl.vynox.app.R
import pl.vynox.app.domain.model.AccountProfile
import pl.vynox.app.ui.glass.FlatGlass
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.glass.LiquidSpan
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Szerokość panelu bocznego: rozwiniętego i zwiniętego do samych ikon (jak w wersji na komputer). */
internal val SidebarWidth = 224.dp
internal val SidebarCollapsedWidth = 64.dp

private val SidebarPadding = 10.dp
private val ItemHeight = 44.dp

private sealed interface SideEntry

private data class SideItem(
    val route: NavKey,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val selectedIcon: Int = icon,
) : SideEntry

private data class SideLabel(@param:StringRes val label: Int) : SideEntry

private data object SideDivider : SideEntry

private fun Tab.sideItem() = SideItem(root, barItem.label, barItem.icon, barItem.selectedIcon)

private val SideEntries: List<SideEntry> =
    listOf(
        Tab.HOME.sideItem(),
        Tab.EXPLORE.sideItem(),
        SideItem(MusicRoute, R.string.nav_music, R.drawable.ic_music),
        SideItem(LiveTvRoute, R.string.nav_livetv, R.drawable.ic_live),
        Tab.SUBSCRIPTIONS.sideItem(),
        Tab.SHORTS.sideItem(),
    ) +
        listOf(
            SideLabel(R.string.nav_library),
            SideItem(HistoryRoute, R.string.title_history, R.drawable.ic_history),
            SideItem(FavoritesRoute, R.string.title_favorites, R.drawable.ic_favorite, R.drawable.ic_favorite_filled),
            SideItem(PlaylistsRoute, R.string.title_playlists, R.drawable.ic_playlists),
            SideItem(DownloadsRoute, R.string.title_downloads, R.drawable.ic_download),
            SideDivider,
            SideItem(SettingsRoute, R.string.title_settings, R.drawable.ic_settings),
            SideItem(AboutRoute, R.string.title_about, R.drawable.ic_info),
        )

/**
 * Panel boczny na tablecie zamiast dolnej wyspy i wysuwanego menu: zakładki, biblioteka, ustawienia,
 * a na dole konto i numer wersji. Zaznaczenie to kropla, która przepływa między pozycjami;
 * [collapsed] zostawia same ikony.
 */
@Composable
internal fun Sidebar(
    selected: NavKey,
    collapsed: Boolean,
    account: AccountProfile?,
    onOpen: (NavKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VynoxTheme.colors
    val itemHeight = with(LocalDensity.current) { ItemHeight.toPx() }
    // Położenia pozycji w przewijanej kolumnie; konto stoi pod nią i ma własne, stałe zaznaczenie
    val positions = remember { mutableStateMapOf<NavKey, Float>() }
    val target = positions[selected]
    var droplet by remember { mutableStateOf<LiquidSpan?>(null) }
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        val span = droplet
        if (span == null) droplet = LiquidSpan(target, target + itemHeight) else span.animateTo(target, target + itemHeight)
    }
    val dropletAlpha by animateFloatAsState(if (target != null) 1f else 0f, label = "sidebarDroplet")
    // Pod panelem nic się nie przewija, więc rozmycie niczego by nie zmieniło
    FlatGlass {
        GlassSurface(modifier, shape = VynoxShapes.Panel) {
            Column(Modifier.fillMaxSize().padding(SidebarPadding)) {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .drawBehind { droplet?.let { drawDroplet(it, itemHeight, colors.accent, dropletAlpha) } }
                        .selectableGroup(),
                ) {
                    SideEntries.forEach { entry ->
                        when (entry) {
                            is SideItem -> SideRow(
                                label = stringResource(entry.label),
                                selected = entry.route == selected,
                                collapsed = collapsed,
                                onClick = { onOpen(entry.route) },
                                modifier = Modifier.onPlaced { positions[entry.route] = it.positionInParent().y },
                            ) { tint ->
                                Icon(painterResource(if (entry.route == selected) entry.selectedIcon else entry.icon), contentDescription = null, tint = tint)
                            }
                            // Zwinięty panel nie ma miejsca na nagłówek, więc grupy rozdziela linia
                            is SideLabel -> if (collapsed) SideLine() else SideHeading(stringResource(entry.label))
                            SideDivider -> SideLine()
                        }
                    }
                }
                val accountSelected = selected == AccountRoute
                SideRow(
                    label = account?.name ?: stringResource(R.string.drawer_sign_in),
                    selected = accountSelected,
                    collapsed = collapsed,
                    onClick = { onOpen(AccountRoute) },
                    fill = if (accountSelected) colors.accent else Color.Transparent,
                ) { tint ->
                    if (account == null) {
                        Icon(painterResource(R.drawable.ic_account), contentDescription = null, tint = tint)
                    } else {
                        AsyncImage(account.avatarUrl, contentDescription = null, Modifier.size(24.dp).clip(VynoxShapes.Pill).background(colors.surface))
                    }
                }
                if (!collapsed) {
                    Text(
                        stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                        Modifier.padding(start = 12.dp, top = 6.dp, bottom = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawDroplet(droplet: LiquidSpan, restHeight: Float, accent: Color, alpha: Float) {
    // W ruchu kropla wydłuża się i lekko zwęża, jak ciecz
    val squeeze = size.width * 0.04f * droplet.stretch(restHeight).coerceAtMost(1f)
    val topLeft = Offset(squeeze, droplet.start)
    val dropletSize = Size(size.width - squeeze * 2, droplet.end - droplet.start)
    // Poświata: szersza, ledwo widoczna obwódka wokół kropli
    val glow = 4.dp.toPx()
    drawRoundRect(
        accent.copy(alpha = 0.14f * alpha),
        topLeft - Offset(glow, glow),
        Size(dropletSize.width + glow * 2, dropletSize.height + glow * 2),
        CornerRadius(restHeight / 2 + glow),
    )
    drawRoundRect(accent.copy(alpha = alpha), topLeft, dropletSize, CornerRadius(restHeight / 2))
}

/** Pozycja panelu: ikona i podpis; [fill] to stałe tło zaznaczenia tam, gdzie nie dopływa kropla. */
@Composable
private fun SideRow(
    label: String,
    selected: Boolean,
    collapsed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = Color.Transparent,
    icon: @Composable (Color) -> Unit,
) {
    val colors = VynoxTheme.colors
    val tint by animateColorAsState(if (selected) colors.onAccent else colors.textPrimary, label = "sideRowTint")
    val background by animateColorAsState(fill, label = "sideRowFill")
    Row(
        modifier
            .fillMaxWidth()
            .height(ItemHeight)
            .clip(VynoxShapes.Pill)
            .background(background)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = if (collapsed) 10.dp else 12.dp)
            // Zwinięty panel nie pokazuje podpisu, więc TalkBack dostaje go osobno
            .then(if (collapsed) Modifier.semantics { contentDescription = label } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        icon(tint)
        if (!collapsed) Text(label, color = tint, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun SideHeading(text: String) {
    Text(
        text.uppercase(),
        Modifier.padding(start = 14.dp, top = 14.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelSmall,
        color = VynoxTheme.colors.textSecondary,
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun SideLine() {
    Box(Modifier.padding(horizontal = 8.dp, vertical = 10.dp).fillMaxWidth().height(1.dp).background(VynoxTheme.colors.accent.copy(alpha = 0.12f)))
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun SidebarPreview() {
    VynoxTheme {
        Sidebar(HistoryRoute, collapsed = false, account = null, onOpen = {}, Modifier.padding(8.dp).size(SidebarWidth, 620.dp))
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun SidebarCollapsedPreview() {
    VynoxTheme {
        Sidebar(HomeRoute, collapsed = true, account = null, onOpen = {}, Modifier.padding(8.dp).size(SidebarCollapsedWidth, 620.dp))
    }
}
