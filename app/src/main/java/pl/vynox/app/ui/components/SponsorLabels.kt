package pl.vynox.app.ui.components

import androidx.annotation.StringRes
import pl.vynox.app.R
import pl.vynox.app.domain.model.SponsorCategory

/** Nazwa kategorii SponsorBlock w języku aplikacji (ustawienia, przycisk „Pomiń”, komunikat o pominięciu). */
@StringRes
fun SponsorCategory.labelRes(): Int = when (this) {
    SponsorCategory.SPONSOR -> R.string.sb_sponsor
    SponsorCategory.SELF_PROMO -> R.string.sb_selfpromo
    SponsorCategory.INTERACTION -> R.string.sb_interaction
    SponsorCategory.INTRO -> R.string.sb_intro
    SponsorCategory.OUTRO -> R.string.sb_outro
    SponsorCategory.PREVIEW -> R.string.sb_preview
    SponsorCategory.MUSIC_OFFTOPIC -> R.string.sb_music_offtopic
    SponsorCategory.FILLER -> R.string.sb_filler
}
