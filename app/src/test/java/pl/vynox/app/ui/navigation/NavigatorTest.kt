package pl.vynox.app.ui.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigatorTest {

    private fun navigator() = Navigator(
        stacks = Tab.entries.associateWith { mutableListOf<NavKey>(it.root) },
        currentTab = mutableStateOf(Tab.HOME),
    )

    @Test
    fun eachTabKeepsItsOwnStack() {
        val navigator = navigator()
        navigator.navigate(HistoryRoute)
        navigator.selectTab(Tab.SUBSCRIPTIONS)
        navigator.navigate(SettingsRoute)
        navigator.selectTab(Tab.HOME)

        assertEquals(HistoryRoute, navigator.currentRoute)
        assertEquals(listOf(SubscriptionsRoute, SettingsRoute), navigator.stacks.getValue(Tab.SUBSCRIPTIONS))
    }

    @Test
    fun backPopsWithinTabThenReturnsHome() {
        val navigator = navigator()
        navigator.selectTab(Tab.SHORTS)
        navigator.navigate(AboutRoute)
        assertEquals(listOf(Tab.HOME, Tab.SHORTS), navigator.tabsInUse)

        navigator.goBack()
        assertEquals(ShortsRoute, navigator.currentRoute)
        navigator.goBack()
        assertEquals(Tab.HOME, navigator.currentTab)
        assertEquals(listOf(Tab.HOME), navigator.tabsInUse)
    }

    @Test
    fun reselectingTabReturnsToItsRoot() {
        val navigator = navigator()
        navigator.navigate(SearchRoute("lofi"))
        navigator.navigate(SettingsRoute)
        navigator.selectTab(Tab.HOME)

        assertEquals(listOf<NavKey>(HomeRoute), navigator.stacks.getValue(Tab.HOME))
    }

    @Test
    fun sidebarSectionReplacesWhatLayAboveTabRoot() {
        val navigator = navigator()
        navigator.openSection(HistoryRoute)
        navigator.navigate(ChannelRoute("UC1"))
        assertEquals(HistoryRoute, navigator.currentSection)

        navigator.openSection(SettingsRoute)
        assertEquals(listOf(HomeRoute, SettingsRoute), navigator.stacks.getValue(Tab.HOME))
        navigator.navigate(AccountRoute)
        assertEquals(AccountRoute, navigator.currentSection)
    }

    @Test
    fun sidebarTabKeepsItsPlaceUnlessSectionLiesOnIt() {
        val navigator = navigator()
        navigator.navigate(ChannelRoute("UC1"))
        navigator.openSection(SubscriptionsRoute)
        navigator.openSection(DownloadsRoute)

        navigator.openSection(HomeRoute)
        assertEquals(ChannelRoute("UC1"), navigator.currentRoute)
        assertEquals(HomeRoute, navigator.currentSection)

        navigator.openSection(SubscriptionsRoute)
        assertEquals(SubscriptionsRoute, navigator.currentRoute)
        navigator.openSection(SubscriptionsRoute)
        assertEquals(listOf<NavKey>(SubscriptionsRoute), navigator.stacks.getValue(Tab.SUBSCRIPTIONS))
    }

    @Test
    fun replaceTopSwapsSearchResults() {
        val navigator = navigator()
        navigator.replaceTop(SearchRoute("lofi"))
        navigator.replaceTop(SearchRoute("jazz"))

        assertEquals(listOf(HomeRoute, SearchRoute("jazz")), navigator.stacks.getValue(Tab.HOME))
    }
}
