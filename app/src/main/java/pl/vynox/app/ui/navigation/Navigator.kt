package pl.vynox.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator

/**
 * Stan nawigacji: osobny stos ekranów dla każdej zakładki (przełączanie zakładek nie gubi miejsca,
 * w którym byłeś) i wyjście z aplikacji zawsze przez Główną. Wzorzec z oficjalnego przepisu Navigation 3.
 */
@Stable
class Navigator(
    val stacks: Map<Tab, MutableList<NavKey>>,
    currentTab: MutableState<Tab>,
) {
    var currentTab by currentTab
        private set

    val currentRoute: NavKey get() = stacks.getValue(currentTab).last()

    /** Zakładki, których ekrany są w NavDisplay; Główna leży zawsze pod spodem. */
    val tabsInUse: List<Tab> get() = if (currentTab == Tab.HOME) listOf(Tab.HOME) else listOf(Tab.HOME, currentTab)

    /** Ponowne dotknięcie aktywnej zakładki wraca do jej pierwszego ekranu. */
    fun selectTab(tab: Tab) {
        if (tab == currentTab) {
            val stack = stacks.getValue(tab)
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
        } else {
            currentTab = tab
        }
    }

    fun navigate(route: NavKey) {
        stacks.getValue(currentTab).add(route)
    }

    fun goBack() {
        val stack = stacks.getValue(currentTab)
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else currentTab = Tab.HOME
    }
}

@Composable
fun rememberNavigator(): Navigator {
    val currentTab = rememberSaveable { mutableStateOf(Tab.HOME) }
    val stacks = Tab.entries.associateWith { rememberNavBackStack(it.root) }
    return remember { Navigator(stacks, currentTab) }
}

/** Wpisy dla NavDisplay: każdy stos ma własny stan zapisu i ViewModeli, więc zakładki nie dzielą stanu. */
@Composable
fun Navigator.rememberEntries(entryProvider: (NavKey) -> NavEntry<NavKey>): List<NavEntry<NavKey>> {
    val decorated = stacks.mapValues { (_, stack) ->
        rememberDecoratedNavEntries(
            backStack = stack,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider,
        )
    }
    return tabsInUse.flatMap { decorated.getValue(it) }
}
