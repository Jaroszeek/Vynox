package pl.vynox.app.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Od tej szerokości okna panel boczny i siatka kart zamiast układu telefonu (próg z wersji na komputer). */
val WideLayoutWidth = 860.dp

/** Od tej szerokości okna ekran filmu ma dwie kolumny. */
val TwoPaneWidth = 1100.dp

/** Margines kart od krawędzi listy. */
val CardMargin = 16.dp

/** Odstęp między kartami w wierszu siatki. */
val CardGap = 18.dp

private val MinCardWidth = 290.dp

/** Układ zależny od szerokości okna (specyfikacja 5.11); domyślny to układ telefonu. */
@Immutable
data class WindowLayout(
    /** Panel boczny, wyszukiwarka w górnym pasku i mini-player w rogu. */
    val wide: Boolean = false,
    /** Ekran filmu w dwóch kolumnach. */
    val twoPane: Boolean = false,
    /** Kolumny siatki kart na listach filmów. */
    val cardColumns: Int = 1,
)

val LocalWindowLayout = staticCompositionLocalOf { WindowLayout() }

/** [contentWidth]: szerokość miejsca na ekrany, czyli okno bez panelu bocznego. */
fun windowLayout(windowWidth: Dp, contentWidth: Dp): WindowLayout {
    if (windowWidth < WideLayoutWidth) return WindowLayout()
    // Tyle kart, ile się mieści przy szerokości co najmniej 290 dp
    val columns = ((contentWidth - CardMargin * 2 + CardGap) / (MinCardWidth + CardGap)).toInt()
    return WindowLayout(wide = true, twoPane = windowWidth >= TwoPaneWidth, cardColumns = columns.coerceAtLeast(1))
}
