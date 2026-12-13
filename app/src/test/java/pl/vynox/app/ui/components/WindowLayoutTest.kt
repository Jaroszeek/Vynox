package pl.vynox.app.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.key

class WindowLayoutTest {

    private fun video(id: String) = Video(id, "t", null, null, null, null, null, null, null, null, isLive = false, isShort = false)

    @Test
    fun phoneKeepsSingleColumn() {
        assertEquals(WindowLayout(), windowLayout(411.dp, 411.dp))
        assertEquals(WindowLayout(), windowLayout(800.dp, 800.dp))
    }

    @Test
    fun tabletFitsCardsOfAtLeast290Dp() {
        // 1280 dp z rozwiniętym panelem (232 dp) i ze zwiniętym (72 dp)
        assertEquals(WindowLayout(wide = true, twoPane = true, cardColumns = 3), windowLayout(1280.dp, 1048.dp))
        assertEquals(WindowLayout(wide = true, twoPane = true, cardColumns = 3), windowLayout(1280.dp, 1208.dp))
        // Na progu dwie karty miałyby po 289 dp, więc zostaje jedna kolumna
        assertEquals(WindowLayout(wide = true, twoPane = false, cardColumns = 1), windowLayout(860.dp, 628.dp))
        assertEquals(WindowLayout(wide = true, twoPane = false, cardColumns = 2), windowLayout(900.dp, 668.dp))
        assertEquals(4, windowLayout(1600.dp, 1368.dp).cardColumns)
    }

    @Test
    fun cardRowsKeepChannelsOnTheirOwnRow() {
        val channel = ChannelSummary("UC1", "c", null, null, isVerified = false)
        val items = listOf(video("a"), video("b"), video("c"), channel, video("d"))

        assertEquals(listOf(listOf("va", "vb"), listOf("vc"), listOf("cUC1"), listOf("vd")), items.cardRows(2).map { row -> row.map { it.key } })
    }
}
