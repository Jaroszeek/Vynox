package pl.vynox.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import pl.vynox.app.BuildConfig
import pl.vynox.app.R
import pl.vynox.app.domain.link.LinkMatch
import pl.vynox.app.domain.link.YouTubeLink
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.domain.model.AccountProfile
import pl.vynox.app.domain.model.AccountState
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.twitchVideoId
import pl.vynox.app.ui.components.ContentActions
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.LocalDownloads
import pl.vynox.app.ui.components.LocalLibraryState
import pl.vynox.app.ui.components.LocalTopBarSlot
import pl.vynox.app.ui.components.LocalWatchProgress
import pl.vynox.app.ui.components.LocalWindowLayout
import pl.vynox.app.ui.components.MenuRow
import pl.vynox.app.ui.components.TopBarSlot
import pl.vynox.app.ui.components.windowLayout
import pl.vynox.app.ui.glass.BarInsets
import pl.vynox.app.ui.glass.GlassBottomBar
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassDrawer
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.glass.GlassSnackbarHost
import pl.vynox.app.ui.glass.GlassTopBar
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.screens.about.AboutScreen
import pl.vynox.app.ui.screens.account.AccountScreenRoute
import pl.vynox.app.ui.screens.account.AccountViewModel
import pl.vynox.app.ui.screens.account.LoginScreenRoute
import pl.vynox.app.ui.screens.channel.ChannelScreenRoute
import pl.vynox.app.ui.screens.downloads.DownloadSheet
import pl.vynox.app.ui.screens.downloads.DownloadViewModel
import pl.vynox.app.ui.screens.downloads.DownloadsScreenRoute
import pl.vynox.app.ui.screens.explore.ExploreScreenRoute
import pl.vynox.app.ui.screens.home.HomeRoute
import pl.vynox.app.ui.screens.library.FavoritesScreenRoute
import pl.vynox.app.ui.screens.library.HistoryScreenRoute
import pl.vynox.app.ui.screens.library.LibraryViewModel
import pl.vynox.app.ui.screens.library.LocalPlaylistScreenRoute
import pl.vynox.app.ui.screens.library.PlaylistsScreenRoute
import pl.vynox.app.ui.screens.library.SaveToPlaylistSheet
import pl.vynox.app.ui.screens.livetv.LiveTvScreenRoute
import pl.vynox.app.ui.screens.music.MusicScreenRoute
import pl.vynox.app.ui.screens.playlist.PlaylistScreenRoute
import pl.vynox.app.ui.screens.search.SearchScreenRoute
import pl.vynox.app.ui.screens.settings.SettingsRoute
import pl.vynox.app.ui.screens.settings.SubtitleStyleScreenRoute
import pl.vynox.app.ui.screens.shorts.ShortsLook
import pl.vynox.app.ui.screens.shorts.ShortsScreenRoute
import pl.vynox.app.ui.screens.subscriptions.SubscriptionsScreenRoute
import pl.vynox.app.ui.screens.update.UpdatePrompt
import pl.vynox.app.ui.screens.watch.MiniPlayerGap
import pl.vynox.app.ui.screens.watch.MiniPlayerHeight
import pl.vynox.app.ui.screens.watch.MiniTileMargin
import pl.vynox.app.ui.screens.watch.MiniTileWidth
import pl.vynox.app.ui.screens.watch.WatchActions
import pl.vynox.app.ui.screens.watch.WatchPanel
import pl.vynox.app.ui.screens.watch.WatchViewModel
import pl.vynox.app.ui.screens.watch.rememberPlayerState
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import kotlin.math.roundToInt

// Miejsce zajmowane przez pływające paski: wysokość + marginesy + oddech dla treści
private val TopBarSpace = 80.dp
private val BottomBarSpace = 104.dp

// Odstęp panelu bocznego od krawędzi okna i od górnego paska
private val SidebarGap = 8.dp

private val BarSpring = spring<Float>(stiffness = Spring.StiffnessMediumLow)

private const val TAB_ROOT = "vynox.tabRoot"
private val TabRootMetadata = mapOf(TAB_ROOT to true)

/**
 * Korzeń interfejsu: paski, menu boczne, ekrany w Navigation 3 i ekran filmu nad nimi.
 * W szerokim oknie (tablet) dolną wyspę i wysuwane menu zastępuje panel boczny.
 */
@Composable
fun VynoxRoot(settings: AppSettings, launchRoutes: Flow<NavKey>, onToggleSidebar: () -> Unit) {
    val navigator = rememberNavigator()
    val watch: WatchViewModel = hiltViewModel()
    val library: LibraryViewModel = hiltViewModel()
    val libraryState by library.state.collectAsStateWithLifecycle()
    val saveTarget by library.saveTarget.collectAsStateWithLifecycle()
    val downloads: DownloadViewModel = hiltViewModel()
    val account: AccountViewModel = hiltViewModel()
    val accountState by account.state.collectAsStateWithLifecycle()
    val downloadTarget by downloads.target.collectAsStateWithLifecycle()
    val downloadStates by downloads.downloads.collectAsStateWithLifecycle()
    val watchState by watch.uiState.collectAsStateWithLifecycle()
    val player by watch.player.collectAsStateWithLifecycle()
    val queue by watch.queue.collectAsStateWithLifecycle()
    val sponsor by watch.sponsor.collectAsStateWithLifecycle()
    val subtitles by watch.subtitles.collectAsStateWithLifecycle()
    val transcript by watch.transcript.collectAsStateWithLifecycle()
    val route = navigator.currentRoute
    // Shorts zajmują cały ekran, więc wstrzymany film nie wisi nad nimi w mini-playerze
    val mainPlaying = player?.let { rememberPlayerState(it) }?.isPlaying == true
    val miniPlayerHidden = route.isShorts() && !mainPlaying
    val miniPlayerShown = watchState.videoId != null && !watchState.expanded && !miniPlayerHidden
    // Widok minimalistyczny Shorts chowa oba paski, dopóki się go nie wyłączy
    val shortsMinimal = route.isShorts() && settings.shortsMinimal
    // Paski pod rozwiniętym ekranem filmu albo schowane w Shorts są niewidoczne, więc znikają też dla TalkBack
    val watchExpanded = watchState.videoId != null && watchState.expanded
    val hiddenUnderWatch = if (watchExpanded) Modifier.clearAndSetSemantics { } else Modifier
    val barsGone = if (shortsMinimal) Modifier.clearAndSetSemantics { } else Modifier
    val snackbarHostState = remember { SnackbarHostState() }
    val topBarSlot = remember { TopBarSlot() }
    val density = LocalDensity.current
    val navigationBarHeight = WindowInsets.navigationBars.getBottom(density).toFloat()
    val hideOnScroll = remember(density) { HideOnScrollState(threshold = with(density) { 48.dp.toPx() }) }
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var bottomBarHeight by remember { mutableIntStateOf(0) }

    val barInsets = BarInsets.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val windowWidth = LocalWindowInfo.current.containerDpSize.width
    val sidebarStart = barInsets.calculateStartPadding(layoutDirection) + SidebarGap
    val sidebarTarget = if (settings.sidebarCollapsed) SidebarCollapsedWidth else SidebarWidth
    // Kolumny siatki liczą się od docelowej szerokości panelu, żeby nie zmieniały się w trakcie jego animacji
    val windowLayout = windowLayout(windowWidth, windowWidth - sidebarStart - sidebarTarget - barInsets.calculateEndPadding(layoutDirection))
    val wide = windowLayout.wide
    val sidebarWidth by animateDpAsState(sidebarTarget, spring(stiffness = Spring.StiffnessMediumLow), label = "sidebarWidth")

    LaunchedEffect(route) { hideOnScroll.show() }
    val showBottomBar = route.showsBottomBar() && !wide
    // Shorts przewija się pionowym pagerem, który chowałby paski przy każdym filmie, a na ekranie stylu
    // napisów pod paskiem stoi przypięty podgląd, nad którym zostawałaby pusta przerwa.
    // Na tablecie pasek stoi w miejscu, jak w wersji na komputer
    val barsHidden by animateFloatAsState(
        targetValue = if (shortsMinimal || (!wide && !hideOnScroll.visible && !route.isShorts() && route != SubtitleStyleRoute)) 1f else 0f,
        animationSpec = BarSpring,
        label = "barsHidden",
    )
    // Kanał, playlista i Shorts otwarte z ekranu filmu chowają go do mini-playera, żeby było je widać
    val navigateFromWatch: (NavKey) -> Unit = remember(watch, navigator) {
        { destination ->
            watch.setExpanded(false)
            navigator.navigate(destination)
        }
    }
    // Film otwiera się od razu (z playlistą w kolejce), Shorts w pionowym pagerze
    val openLink: (LinkMatch) -> Unit = { match ->
        when (val link = match.link) {
            is YouTubeLink.Video -> watch.open(link.id, link.startSeconds, link.playlistId)
            is YouTubeLink.Short -> navigateFromWatch(ShortsPlayerRoute(link.id))
            is YouTubeLink.Playlist -> navigateFromWatch(PlaylistRoute(link.id))
            is YouTubeLink.Channel -> navigateFromWatch(ChannelRoute(link.id))
            is YouTubeLink.Live -> watch.open(twitchVideoId(link.login))
        }
    }
    val contentActions = remember(watch, library, navigateFromWatch) {
        ContentActions(
            openVideo = { video -> if (video.isShort) navigateFromWatch(ShortsPlayerRoute(video.id)) else watch.play(video) },
            playList = watch::playList,
            playNext = watch::playNext,
            addToQueue = watch::addToQueue,
            openChannel = { id -> navigateFromWatch(ChannelRoute(id)) },
            openPlaylist = { id -> navigateFromWatch(PlaylistRoute(id)) },
            toggleFavorite = library::toggleFavorite,
            toggleSubscription = library::toggleSubscription,
            saveToPlaylist = library::openSave,
            download = downloads::open,
            toggleNotifications = library::toggleNotifications,
            toggleLiveFollow = library::toggleLiveFollow,
        )
    }
    // Ekran wskazany z zewnątrz, np. Pobrane z powiadomienia pobierania
    LaunchedEffect(launchRoutes) { launchRoutes.collect(navigateFromWatch) }
    val sessionExpired = stringResource(R.string.account_expired)
    val signInAgain = stringResource(R.string.drawer_sign_in)
    // Wygasła sesja: treści już wróciły do anonimowych, a komunikat proponuje zalogowanie
    LaunchedEffect(account) {
        account.expired.collect {
            if (snackbarHostState.showSnackbar(sessionExpired, actionLabel = signInAgain, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                navigateFromWatch(AccountRoute)
            }
        }
    }
    val resources = LocalResources.current
    LaunchedEffect(downloads) {
        downloads.messages.collect { message -> snackbarHostState.showSnackbar(resources.getString(message)) }
    }
    val watchProgress by watch.progress.collectAsStateWithLifecycle()
    val onPasteLink = rememberPasteLinkAction(onLink = openLink, snackbarHostState = snackbarHostState)
    val shortsLook = ShortsLook(settings.shortsMinimal, settings.shortsSubtitles, settings.subtitleStyle)
    val entryProvider = entryProvider {
        entry<HomeRoute>(metadata = TabRootMetadata) { HomeRoute(screenPadding(it, miniPlayerShown)) }
        entry<SubscriptionsRoute>(metadata = TabRootMetadata) { SubscriptionsScreenRoute(screenPadding(it, miniPlayerShown)) }
        entry<ExploreRoute>(metadata = TabRootMetadata) { ExploreScreenRoute(screenPadding(it, miniPlayerShown)) }
        entry<ShortsRoute>(metadata = TabRootMetadata) {
            ShortsScreenRoute(startId = null, screenPadding(it, miniPlayerShown, bars = !settings.shortsMinimal), shortsLook)
        }
        entry<ShortsPlayerRoute> {
            ShortsScreenRoute(it.videoId, screenPadding(it, miniPlayerShown, bars = !settings.shortsMinimal), shortsLook, it.downloaded)
        }
        entry<SearchRoute> {
            SearchScreenRoute(it.query, it.music, screenPadding(it, miniPlayerShown), onOpenLink = openLink)
        }
        entry<MusicRoute> { MusicScreenRoute(screenPadding(it, miniPlayerShown)) }
        entry<LiveTvRoute> {
            LiveTvScreenRoute(screenPadding(it, miniPlayerShown), { category -> navigator.navigate(LiveCategoryRoute(category.id, category.name)) }, openLink, watchExpanded)
        }
        entry<LiveCategoryRoute> {
            LiveTvScreenRoute(screenPadding(it, miniPlayerShown), onOpenCategory = {}, openLink, watchExpanded, it.id, it.name)
        }
        entry<ChannelRoute> { ChannelScreenRoute(it.channelId, screenPadding(it, miniPlayerShown)) }
        entry<PlaylistRoute> { PlaylistScreenRoute(it.playlistId, screenPadding(it, miniPlayerShown)) }
        entry<HistoryRoute> { HistoryScreenRoute(screenPadding(it, miniPlayerShown)) }
        entry<FavoritesRoute> { FavoritesScreenRoute(screenPadding(it, miniPlayerShown)) }
        entry<PlaylistsRoute> { PlaylistsScreenRoute(screenPadding(it, miniPlayerShown), onOpen = { id -> navigator.navigate(LocalPlaylistRoute(id)) }) }
        entry<LocalPlaylistRoute> { LocalPlaylistScreenRoute(it.playlistId, screenPadding(it, miniPlayerShown), onDeleted = navigator::goBack) }
        entry<DownloadsRoute> {
            DownloadsScreenRoute(screenPadding(it, miniPlayerShown), onOpenShort = { id -> navigateFromWatch(ShortsPlayerRoute(id, downloaded = true)) })
        }
        entry<AccountRoute> { AccountScreenRoute(screenPadding(it, miniPlayerShown), onSignIn = { navigator.navigate(LoginRoute) }) }
        entry<LoginRoute> { LoginScreenRoute(screenPadding(it, miniPlayerShown), onDone = navigator::goBack, onBack = navigator::goBack) }
        entry<AboutRoute> { AboutScreen(screenPadding(it, miniPlayerShown)) }
        entry<SettingsRoute> {
            SettingsRoute(
                contentPadding = screenPadding(it, miniPlayerShown),
                onOpenAccount = { navigator.navigate(AccountRoute) },
                onOpenAbout = { navigator.navigate(AboutRoute) },
                onOpenSubtitleStyle = { navigator.navigate(SubtitleStyleRoute) },
            )
        }
        entry<SubtitleStyleRoute> { SubtitleStyleScreenRoute(screenPadding(it, miniPlayerShown)) }
    }

    CompositionLocalProvider(
        LocalSnackbarHostState provides snackbarHostState,
        LocalTopBarSlot provides topBarSlot,
        LocalContentActions provides contentActions,
        LocalWatchProgress provides watchProgress,
        LocalLibraryState provides libraryState,
        LocalDownloads provides downloadStates,
        LocalWindowLayout provides windowLayout,
    ) {
        GlassScaffold(
            modifier = Modifier.nestedScroll(hideOnScroll.connection),
            chrome = {
                if (wide) {
                    // Widok minimalistyczny Shorts chowa panel i pasek tak samo jak paski na telefonie
                    AnimatedVisibility(!shortsMinimal, Modifier.align(Alignment.TopStart).then(hiddenUnderWatch), enter = fadeIn(), exit = fadeOut()) {
                        Sidebar(
                            selected = navigator.currentSection,
                            collapsed = settings.sidebarCollapsed,
                            account = (accountState as? AccountState.SignedIn)?.profile,
                            onOpen = navigator::openSection,
                            modifier = Modifier
                                .windowInsetsPadding(BarInsets)
                                .padding(start = SidebarGap, top = TopBarSpace - SidebarGap, bottom = SidebarGap)
                                .width(sidebarWidth)
                                .fillMaxHeight(),
                        )
                    }
                    AnimatedVisibility(!shortsMinimal, hiddenUnderWatch, enter = fadeIn(), exit = fadeOut()) {
                        WideTopBar(
                            route = route,
                            sidebarCollapsed = settings.sidebarCollapsed,
                            onToggleSidebar = onToggleSidebar,
                            onBack = navigator::goBack,
                            onPasteLink = onPasteLink,
                            // Kolejna fraza zastępuje wyniki poprzedniej, zamiast układać ekrany wyników na stosie
                            onSearch = { phrase ->
                                val results = SearchRoute(phrase, route.searchesMusic())
                                if (route is SearchRoute) navigator.replaceTop(results) else navigator.navigate(results)
                            },
                            onOpenLink = openLink,
                        )
                    }
                } else {
                    CollapsibleTopBar(
                        hidden = { barsHidden },
                        modifier = Modifier.align(Alignment.TopCenter).then(hiddenUnderWatch).then(barsGone),
                    ) {
                        VynoxTopBar(
                            route = route,
                            onMenu = { drawerOpen = true },
                            onBack = navigator::goBack,
                            onSearch = { navigator.navigate(SearchRoute(music = route.searchesMusic())) },
                            onPasteLink = onPasteLink,
                        )
                    }
                }
                Column(
                    if (wide) {
                        // Komunikaty stoją w dolnym rogu treści, obok mini-playera, a nie pod nim
                        Modifier
                            .align(Alignment.BottomStart)
                            .windowInsetsPadding(BarInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.End))
                            .padding(start = sidebarStart + sidebarWidth, end = if (miniPlayerShown) MiniTileWidth + MiniTileMargin else 0.dp)
                            .then(hiddenUnderWatch)
                    } else {
                        Modifier
                            .align(Alignment.BottomCenter)
                            .graphicsLayer { translationY = if (showBottomBar) bottomBarHeight * barsHidden else 0f }
                            .then(hiddenUnderWatch)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GlassSnackbarHost(snackbarHostState)
                    // Komunikaty pokazują się nad mini-playerem, a nie pod nim
                    if (miniPlayerShown && !wide) Spacer(Modifier.height(MiniPlayerHeight + MiniPlayerGap))
                    AnimatedVisibility(
                        visible = showBottomBar,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                    ) {
                        GlassBottomBar(
                            items = Tab.entries.map { it.barItem },
                            selectedIndex = navigator.currentTab.ordinal,
                            onSelect = { navigator.selectTab(Tab.entries[it]) },
                            modifier = Modifier.onSizeChanged { bottomBarHeight = it.height }.then(barsGone),
                            // Przy czterech zakładkach środka nie ma: wyróżniona zostaje Główna
                            highlightedIndex = Tab.HOME.ordinal,
                        )
                    }
                }
                WatchPanel(
                    state = watchState,
                    queue = queue,
                    player = player,
                    sponsor = sponsor,
                    subtitles = subtitles,
                    transcript = transcript,
                    settings = settings,
                    miniPlayerHidden = miniPlayerHidden,
                    miniPlayerBottom = {
                        // Mini-player dokuje nad dolnym paskiem i zjeżdża razem z nim, gdy pasek się chowa
                        // Wysokość paska obejmuje 12 dp odstępu nad szklaną pigułką
                        val bar = if (showBottomBar) bottomBarHeight * (1f - barsHidden) - with(density) { 12.dp.toPx() } else 0f
                        maxOf(bar, navigationBarHeight) + with(density) { (if (wide) MiniTileMargin else MiniPlayerGap).toPx() }
                    },
                    actions = WatchActions(
                        onExpandedChange = watch::setExpanded,
                        onClose = watch::close,
                        onRetry = watch::retry,
                        onPrevious = watch::previous,
                        onNext = watch::next,
                        onSkipTo = watch::skipTo,
                        onMove = watch::moveInQueue,
                        onRemove = watch::removeFromQueue,
                        onSkipSegment = watch::skipSegment,
                        onUndoSkip = watch::undoSkip,
                        onToggleSubtitles = watch::toggleSubtitles,
                        onSelectSubtitles = watch::selectSubtitles,
                        onRetrySubtitles = watch::retrySubtitles,
                        onSubtitlesEnabled = watch::setSubtitlesEnabled,
                        onOpenTranscript = watch::openTranscript,
                        onCloseTranscript = watch::closeTranscript,
                    ),
                )
            },
        ) {
            NavDisplay(
                entries = navigator.rememberEntries(entryProvider),
                // Ekrany zaczynają się za panelem bocznym
                modifier = if (wide) Modifier.padding(start = sidebarStart + sidebarWidth) else Modifier,
                onBack = navigator::goBack,
                transitionSpec = { if (isTabSwitch()) TabSwitch else Forward },
                popTransitionSpec = { if (isTabSwitch()) TabSwitch else Pop },
                predictivePopTransitionSpec = { if (isTabSwitch()) TabSwitch else Pop },
            )
            SaveToPlaylistSheet(saveTarget, onToggle = library::toggleInPlaylist, onCreate = library::createPlaylist, onDismiss = library::closeSave)
            DownloadSheet(
                target = downloadTarget,
                onChoose = downloads::choose,
                onToggleSubtitle = downloads::toggleSubtitle,
                onDownloadSubtitles = downloads::downloadSubtitles,
                onRemove = downloads::remove,
                onDismiss = downloads::close,
            )
            GlassDrawer(open = drawerOpen && !wide, onDismiss = { drawerOpen = false }) {
                DrawerContent(
                    account = (accountState as? AccountState.SignedIn)?.profile,
                    onNavigate = { destination ->
                        drawerOpen = false
                        navigator.navigate(destination)
                    },
                )
            }
            UpdatePrompt()
        }
    }
}

// Zmiana zakładki to przenikanie, a wejście w podstronę wsuwa ją z boku
private fun AnimatedContentTransitionScope<Scene<NavKey>>.isTabSwitch() =
    initialState.entries.last().metadata[TAB_ROOT] == true && targetState.entries.last().metadata[TAB_ROOT] == true

private val TabSwitch: ContentTransform = fadeIn(tween(220)) togetherWith fadeOut(tween(220))
private val Forward: ContentTransform =
    (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 5 } + fadeIn()) togetherWith fadeOut(tween(150))
private val Pop: ContentTransform =
    fadeIn(tween(200)) togetherWith (slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 5 } + fadeOut())

/** Odstępy treści od pływających pasków ([bars]: czy są na ekranie), mini-playera i krawędzi ekranu. */
@Composable
private fun screenPadding(route: NavKey, miniPlayer: Boolean, bars: Boolean = true): PaddingValues {
    val insets = BarInsets.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    // Na tablecie z lewej stoi panel boczny, dolnej wyspy nie ma, a mini-player siedzi w rogu nad treścią
    val wide = LocalWindowLayout.current.wide
    return PaddingValues(
        start = if (wide) 0.dp else insets.calculateStartPadding(layoutDirection),
        end = insets.calculateEndPadding(layoutDirection),
        top = insets.calculateTopPadding() + if (bars) TopBarSpace else 0.dp,
        bottom = insets.calculateBottomPadding() + (if (bars && !wide && route.showsBottomBar()) BottomBarSpace else 16.dp) +
            if (miniPlayer && !wide) MiniPlayerHeight + MiniPlayerGap else 0.dp,
    )
}

/** Górny pasek chowa się pod krawędź paska stanu ([hidden], 0..1). */
@Composable
private fun CollapsibleTopBar(hidden: () -> Float, modifier: Modifier = Modifier, bar: @Composable () -> Unit) {
    Box(
        modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            // Przycięcie tylko od góry, żeby nie obciąć cienia pod paskiem
            .drawWithContent { clipRect(left = -size.width, top = 0f, right = size.width * 2, bottom = size.height * 4) { this@drawWithContent.drawContent() } }
            // Pasek wysuwa się w górę, a obszar dotyku kurczy się razem z nim (bez przesuwania układu pod palcem)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val shift = (placeable.height * hidden()).roundToInt()
                layout(placeable.width, placeable.height - shift) { placeable.place(0, -shift) }
            },
    ) { bar() }
}

@Composable
private fun VynoxTopBar(
    route: NavKey,
    onMenu: () -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onPasteLink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = route.titleRes()
    if (title == null) {
        GlassTopBar(
            modifier = modifier,
            navigationIcon = { GlassIconButton(onMenu, painterResource(R.drawable.ic_menu), stringResource(R.string.action_menu), glass = false) },
            title = { Text(stringResource(R.string.app_name)) },
            actions = {
                GlassIconButton(onSearch, painterResource(R.drawable.ic_search), stringResource(R.string.action_search), glass = false)
                GlassIconButton(onPasteLink, painterResource(R.drawable.ic_paste_link), stringResource(R.string.action_paste_link), glass = false)
            },
        )
    } else {
        val slot = LocalTopBarSlot.current
        GlassTopBar(
            modifier = modifier,
            navigationIcon = { GlassIconButton(onBack, painterResource(R.drawable.ic_back), stringResource(R.string.action_back), glass = false) },
            title = {
                // Wyszukiwarka wstawia tu pole wyszukiwania; do tego czasu pasek zostaje pusty, bez mignięcia tytułu
                if (route is SearchRoute) {
                    slot.content?.invoke()
                } else {
                    Text(stringResource(title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            actions = {
                // Dział Muzyka ma własną wyszukiwarkę (utworów)
                if (route == MusicRoute) {
                    GlassIconButton(onSearch, painterResource(R.drawable.ic_search), stringResource(R.string.action_search), glass = false)
                }
            },
        )
    }
}

/** Czyta schowek tylko po dotknięciu przycisku: link YouTube się otwiera, inaczej krótki komunikat. */
@Composable
private fun rememberPasteLinkAction(onLink: (LinkMatch) -> Unit, snackbarHostState: SnackbarHostState): () -> Unit {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val noLinkMessage = stringResource(R.string.no_youtube_link)
    return {
        scope.launch {
            val clip = clipboard.getClipEntry()?.clipData
            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            val link = YouTubeLinkParser.find(text)
            if (link != null) onLink(link) else snackbarHostState.showSnackbar(noLinkMessage)
        }
    }
}

@Composable
private fun ColumnScope.DrawerContent(account: AccountProfile?, onNavigate: (NavKey) -> Unit) {
    val colors = VynoxTheme.colors
    Row(
        Modifier
            .clip(VynoxShapes.Small)
            .then(if (account != null) Modifier.clickable { onNavigate(AccountRoute) } else Modifier)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (account == null) {
            Icon(painterResource(R.drawable.ic_account), contentDescription = null, Modifier.size(48.dp), tint = colors.textSecondary)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.account_signed_out), style = MaterialTheme.typography.titleMedium)
                GlassButton(onClick = { onNavigate(AccountRoute) }, prominent = true) { Text(stringResource(R.string.drawer_sign_in)) }
            }
        } else {
            AsyncImage(account.avatarUrl, contentDescription = null, Modifier.size(48.dp).clip(VynoxShapes.Pill).background(colors.surface))
            Column {
                Text(account.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                account.handle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1) }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    MenuRow(R.drawable.ic_music, stringResource(R.string.nav_music), { onNavigate(MusicRoute) })
    MenuRow(R.drawable.ic_live, stringResource(R.string.nav_livetv), { onNavigate(LiveTvRoute) })
    MenuRow(R.drawable.ic_history, stringResource(R.string.title_history), { onNavigate(HistoryRoute) })
    MenuRow(R.drawable.ic_favorite, stringResource(R.string.title_favorites), { onNavigate(FavoritesRoute) })
    MenuRow(R.drawable.ic_playlists, stringResource(R.string.title_playlists), { onNavigate(PlaylistsRoute) })
    MenuRow(R.drawable.ic_download, stringResource(R.string.title_downloads), { onNavigate(DownloadsRoute) })
    Spacer(Modifier.weight(1f))
    MenuRow(R.drawable.ic_settings, stringResource(R.string.title_settings), { onNavigate(SettingsRoute) })
    MenuRow(R.drawable.ic_info, stringResource(R.string.title_about), { onNavigate(AboutRoute) })
    Text(
        stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
        Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary,
    )
}
