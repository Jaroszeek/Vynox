package pl.vynox.app.domain.model

/** Półki zakładki „Odkryj” w kolejności na ekranie; [rows]: ile rzędów filmów ma półka (ważniejsze mają trzy). */
enum class ExploreShelf(val rows: Int = 1) {
    /** Podobne do ostatnio oglądanych. */
    FOR_YOU(rows = 3),

    /** Propozycje z konta YouTube; bez zalogowania półki nie ma. */
    YOUTUBE(rows = 3),

    /** Najnowsze filmy kanałów, które oglądamy i subskrybujemy. */
    NEW(rows = 3),

    /** Filmy z ostatniego tygodnia z największą liczbą wyświetleń. */
    BREAKOUT,
    TRAVEL,
    SPACE,
    SCIENCE,
    TECH,
    HISTORY,
    STORIES,
    OUTDOORS,
    CARS,
    FOOD,
    BUILDS,
}
