package pl.vynox.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PACKAGE = "pl.vynox.app"
private const val FEED_TIMEOUT_MS = 30_000L

/** Profil bazowy: start aplikacji z wczytaniem Głównej oraz pierwsze przewijanie listy filmów. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    // Tylko start trafia do profilu startowego, który układa kod w pliku dex
    @Test
    fun startup() = rule.collect(PACKAGE, includeInStartupProfile = true) {
        startAndWaitForFeed()
    }

    @Test
    fun scrollHome() = rule.collect(PACKAGE) {
        startAndWaitForFeed()
        val x = device.displayWidth / 2
        val (bottom, top) = device.displayHeight * 4 / 5 to device.displayHeight / 5
        repeat(4) {
            device.swipe(x, bottom, x, top, 10)
            device.waitForIdle()
        }
        device.swipe(x, top, x, bottom, 10)
        device.waitForIdle()
    }
}

private fun MacrobenchmarkScope.startAndWaitForFeed() {
    pressHome()
    startActivityAndWait()
    // Karty mają podpis „kanał • wyświetlenia • kiedy” (w obu językach), szkielety ładowania nie.
    // Bez wyjątku po czasie: chwilowy zanik sieci w emulatorze przerywałby całe zbieranie, a profil
    // z poprzednich przebiegów zostaje (sprawdzaj w wyniku, że są w nim karty z ContentCards).
    device.wait(Until.hasObject(By.textContains("•")), FEED_TIMEOUT_MS)
}
