package pl.vynox.app.gallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dagger.hilt.android.AndroidEntryPoint
import pl.vynox.app.ui.theme.enableDarkEdgeToEdge

/** Galeria komponentów szkła; istnieje tylko w buildzie debug (osobna ikona „Vynox Galeria”). */
@AndroidEntryPoint
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableDarkEdgeToEdge()
        setContent { GalleryRoute() }
    }
}
