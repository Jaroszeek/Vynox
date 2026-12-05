package pl.vynox.app.domain.model

import kotlinx.serialization.Serializable

/** Wygląd napisów z ustawień; wartości domyślne to preset „Klasyczne”. */
@Serializable
data class SubtitleStyle(
    /** Mnożnik wielkości, którą Vynox liczy od obrazu filmu. */
    val size: Float = 1f,
    val font: SubtitleFont = SubtitleFont.MANROPE,
    /** Kolor tekstu jako RGB; krycie jest osobno w [opacity]. */
    val color: Int = WHITE,
    val opacity: Float = 1f,
    val edge: SubtitleEdge = SubtitleEdge.OUTLINE,
    /** Krycie jednolitego tła za tekstem; 0 oznacza brak tła. */
    val background: Float = 0f,
    /** Położenie w pionie: 0 to dół obrazu, 1 to góra. */
    val position: Float = 0f,
) {
    companion object {
        const val WHITE = 0xFFFFFF
        val SIZE_RANGE = 0.5f..2f

        // Poniżej połowy krycia tekst przestaje być czytelny na ruchomym obrazie
        val OPACITY_RANGE = 0.5f..1f
    }
}

enum class SubtitleFont { MANROPE, SYSTEM, SERIF, MONOSPACE }

/** Krawędź liter; nazwy i znaczenie jak w systemowych ustawieniach napisów Androida. */
enum class SubtitleEdge { NONE, OUTLINE, SHADOW, RAISED, DEPRESSED }

/** Gotowe zestawy wyglądu. Położenia w pionie nie ruszają: to wybór użytkownika, nie część stylu. */
enum class SubtitlePreset(private val style: SubtitleStyle) {
    CLASSIC(SubtitleStyle()),
    LARGE(SubtitleStyle(size = 1.4f)),
    BOXED(SubtitleStyle(edge = SubtitleEdge.NONE, background = 0.75f)),
    HIGH_CONTRAST(SubtitleStyle(size = 1.15f, color = 0xFFFF00, background = 1f)),
    ;

    fun applyTo(current: SubtitleStyle): SubtitleStyle = style.copy(position = current.position)

    companion object {
        /** Preset, któremu odpowiada [style]; null, gdy użytkownik zmienił coś ręcznie. */
        fun of(style: SubtitleStyle): SubtitlePreset? = entries.firstOrNull { it.style == style.copy(position = 0f) }
    }
}
