package pl.vynox.app.ui.theme

import androidx.compose.ui.graphics.Color
import pl.vynox.app.domain.model.SponsorCategory

/** Kolory kategorii SponsorBlock jak w oficjalnych klientach, żeby segmenty na pasku dało się od razu rozpoznać. */
val SponsorCategory.color: Color
    get() = when (this) {
        SponsorCategory.SPONSOR -> Color(0xFF00D400)
        SponsorCategory.SELF_PROMO -> Color(0xFFFFFF00)
        SponsorCategory.INTERACTION -> Color(0xFFCC00FF)
        SponsorCategory.INTRO -> Color(0xFF00FFFF)
        SponsorCategory.OUTRO -> Color(0xFF0202ED)
        SponsorCategory.PREVIEW -> Color(0xFF008FD6)
        SponsorCategory.MUSIC_OFFTOPIC -> Color(0xFFFF9900)
        SponsorCategory.FILLER -> Color(0xFF7300FF)
    }
