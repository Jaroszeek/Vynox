package pl.vynox.app.ui.screens.account

import android.annotation.SuppressLint
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import pl.vynox.app.data.account.YOUTUBE_ORIGIN
import pl.vynox.app.data.account.isAfterLogin
import pl.vynox.app.data.account.loginUrl

@Composable
fun LoginScreenRoute(contentPadding: PaddingValues, onDone: () -> Unit, onBack: () -> Unit) {
    val viewModel: AccountViewModel = hiltViewModel()
    LoginScreen(
        contentPadding = contentPadding,
        isComplete = viewModel::canSignIn,
        onSignedIn = { cookies ->
            viewModel.signIn(cookies)
            onDone()
        },
        onBack = onBack,
    )
}

/**
 * Logowanie na stronie Google w WebView. Aplikacja nie wstrzykuje JavaScriptu ani nie podgląda
 * pól formularza: po wyborze kanału na YouTube czyta tylko ciasteczka youtube.com, a resztę
 * (zapis sesji, wyczyszczenie danych WebView) robi [pl.vynox.app.data.account.AccountRepository].
 */
// Strona logowania Google nie działa bez JavaScriptu (to jej skrypty, nie nasze)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(
    contentPadding: PaddingValues,
    isComplete: (String?) -> Boolean,
    onSignedIn: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val language = LocalConfiguration.current.locales[0].language
    val complete by rememberUpdatedState(isComplete)
    val signedIn by rememberUpdatedState(onSignedIn)
    var webView by remember { mutableStateOf<WebView?>(null) }
    // Wstecz cofa najpierw strony logowania, a dopiero potem zamyka ekran
    BackHandler { webView?.takeIf { it.canGoBack() }?.goBack() ?: onBack() }
    AndroidView(
        modifier = modifier.fillMaxSize().padding(contentPadding).imePadding(),
        factory = { context ->
            WebView(context).apply {
                // Treść ekranu jest nagrywana do warstwy pod efekt szkła, a WebView rysowany wprost
                // w takiej warstwie gubi dolną część strony; własna warstwa sprzętowa to omija
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // Google bywa nieufny wobec wbudowanych przeglądarek oznaczonych „wv”
                settings.userAgentString = settings.userAgentString.replace("; wv", "")
                var finished = false
                fun check(url: String?) {
                    if (finished || url == null || !isAfterLogin(url)) return
                    val cookies = CookieManager.getInstance().getCookie(YOUTUBE_ORIGIN)
                    if (!complete(cookies)) return
                    finished = true
                    stopLoading()
                    signedIn(cookies)
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) = check(url)

                    // YouTube przechodzi między stronami także bez przeładowania
                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) = check(url)
                }
                // Każde logowanie od zera: bez resztek po poprzedniej sesji
                CookieManager.getInstance().removeAllCookies { loadUrl(loginUrl(language)) }
                webView = this
            }
        },
        onRelease = { view ->
            view.stopLoading()
            view.destroy()
        },
    )
}
