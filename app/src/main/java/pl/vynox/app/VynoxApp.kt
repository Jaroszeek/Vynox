package pl.vynox.app

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.cast.Cast
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import pl.vynox.app.data.notifications.NewVideoAlerts
import javax.inject.Inject

@HiltAndroidApp
class VynoxApp : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var okHttpClient: OkHttpClient

    @Inject
    lateinit var newVideoAlerts: NewVideoAlerts

    // Cast musi być gotowy przed przyciskiem Cast i odtwarzaczem w usłudze; ładuje się w tle,
    // a bez Usług Google przycisk się po prostu nie pokaże
    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        Cast.getSingletonInstance(this).initialize()
        newVideoAlerts.start()
    }

    // Miniatury idą przez wspólny klient OkHttp (jedna pula połączeń z NewPipe i odtwarzaczem)
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient })) }
        .build()
}
