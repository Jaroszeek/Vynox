package pl.vynox.app.domain.model

import kotlin.math.abs

// Segmenty zgłoszone dla innej wersji filmu (np. po skróceniu) mają inny czas trwania i trafiałyby w treść
private const val DURATION_TOLERANCE_MS = 2_000L

// Po skoku pozycja leży tuż przed końcem segmentu; bez marginesu segment pomijałby się w kółko
private const val END_MARGIN_MS = 500L

/** Fragment filmu oznaczony przez społeczność SponsorBlock. */
data class SponsorSegment(
    val startMs: Long,
    val endMs: Long,
    val category: SponsorCategory,
    val uuid: String,
    /** Długość filmu, dla której zgłoszono segment; null, gdy nieznana. */
    val videoDurationMs: Long?,
) {
    fun contains(positionMs: Long) = positionMs >= startMs && positionMs < endMs - END_MARGIN_MS

    /** Segment pasuje do odtwarzanej wersji filmu ([durationMs] ≤ 0: długość jeszcze nieznana). */
    fun matches(durationMs: Long) = videoDurationMs == null || durationMs <= 0 || abs(videoDurationMs - durationMs) <= DURATION_TOLERANCE_MS
}

/** Segment w [positionMs] obsługiwany akcją [action] (z ustawień kategorii), z pominięciem cofniętych ([undone], UUID). */
fun List<SponsorSegment>.activeAt(
    positionMs: Long,
    durationMs: Long,
    actions: Map<SponsorCategory, SegmentAction>,
    action: SegmentAction,
    undone: Set<String> = emptySet(),
): SponsorSegment? = firstOrNull {
    it.contains(positionMs) && it.matches(durationMs) && (actions[it.category] ?: it.category.defaultAction) == action && it.uuid !in undone
}
