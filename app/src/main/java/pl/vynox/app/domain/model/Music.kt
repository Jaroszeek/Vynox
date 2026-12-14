package pl.vynox.app.domain.model

/** Półka działu Muzyka: tytuł od YouTube Music oraz utwory i teledyski (filmy) albo albumy i playlisty. */
data class MusicShelf(val title: String, val items: List<YouTubeItem>)
