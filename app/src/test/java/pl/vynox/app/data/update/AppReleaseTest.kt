package pl.vynox.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppReleaseTest {

    private fun release(tag: String, asset: String? = "vynox.apk", draft: Boolean = false, prerelease: Boolean = true, body: String = "") = """
        {"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"body":"$body","assets":[
          {"name":"notes.txt","size":10,"url":"https://api.github.com/assets/0"}
          ${asset?.let { """,{"name":"$it","size":7600000,"url":"https://api.github.com/assets/$tag"}""" }.orEmpty()}
        ]}
    """

    @Test
    fun versionCodeOrdersLikeTheVersion() {
        assertEquals(2400, versionCodeOf("0.24.0"))
        assertEquals(2401, versionCodeOf("v0.24.1"))
        assertEquals(10203, versionCodeOf("v1.2.3"))
        // Stary schemat (numer etapu) jest niższy od każdej wersji w nowym
        assertTrue(versionCodeOf("0.24.0")!! > 23)
        listOf("", "v1.2", "1.2.3-beta", "v0.100.0", "preview-stage-1").forEach { assertNull(it, versionCodeOf(it)) }
    }

    @Test
    fun newestInstallableReleaseWins() {
        val list = "[" + listOf(
            release("v0.26.0", draft = true),
            release("v0.25.1", asset = null),
            release("preview"),
            release("v0.24.1", body = "## Zmiany\\n- **Szybszy** start\\n\\n\\n\\n* `kod`"),
            release("v0.25.0"),
            release("v0.24.0", prerelease = false),
        ).joinToString(",") + "]"

        val latest = latestRelease(list)!!

        assertEquals("0.25.0", latest.version)
        assertEquals(2500, latest.versionCode)
        assertEquals("https://api.github.com/assets/v0.25.0", latest.apkUrl)
        assertEquals(7_600_000, latest.apkSize)
    }

    @Test
    fun nothingToInstall() {
        assertNull(latestRelease("[]"))
        assertNull(latestRelease("[" + release("v0.25.0", asset = "vynox.zip") + "]"))
        // Odpowiedź z błędem zamiast listy wydań
        assertNull(latestRelease("""{"message":"Not Found"}"""))
    }

    @Test
    fun notesBecomePlainText() {
        assertEquals("Zmiany\n• Szybszy start\n\n• kod", plainNotes("## Zmiany\n- **Szybszy** start\n\n\n\n* `kod`\n"))
    }

    @Test
    fun automaticCheckAtMostOnceAnHour() {
        val now = 10 * UPDATE_CHECK_INTERVAL_MS
        assertTrue(isUpdateCheckDue(null, now))
        assertTrue(isUpdateCheckDue(now - UPDATE_CHECK_INTERVAL_MS, now))
        assertFalse(isUpdateCheckDue(now - UPDATE_CHECK_INTERVAL_MS + 1, now))
        // Zegar cofnięty przed ostatnie sprawdzenie
        assertTrue(isUpdateCheckDue(now + 1, now))
    }
}
