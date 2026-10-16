package pl.vynox.app.ui.screens.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import pl.vynox.app.R
import pl.vynox.app.core.AppError
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.domain.model.AccountProfile
import pl.vynox.app.domain.model.AccountState
import pl.vynox.app.ui.components.messageRes
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import javax.inject.Inject

/** Konto Google dla ekranów konta, logowania i menu bocznego; stan żyje w [AccountRepository]. */
@HiltViewModel
class AccountViewModel @Inject constructor(private val accounts: AccountRepository) : ViewModel() {
    val state: StateFlow<AccountState> = accounts.state

    /** Sesja wygasła po stronie YouTube: korzeń proponuje ponowne logowanie. */
    val expired: SharedFlow<Unit> = accounts.expired

    fun canSignIn(cookies: String?) = accounts.canSignIn(cookies)

    fun signIn(cookies: String) = accounts.signIn(cookies)

    fun signOut() = accounts.signOut()
}

@Composable
fun AccountScreenRoute(contentPadding: PaddingValues, onSignIn: () -> Unit) {
    val viewModel: AccountViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    AccountScreen(state, contentPadding, onSignIn, viewModel::signOut)
}

/** Bez konta: co daje logowanie i uczciwe ostrzeżenie; po zalogowaniu kanał i „Wyloguj”. */
@Composable
fun AccountScreen(state: AccountState, contentPadding: PaddingValues, onSignIn: () -> Unit, onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            when (state) {
                AccountState.Loading -> Unit
                AccountState.SigningIn -> SigningIn()
                is AccountState.SignedIn -> SignedIn(state.profile, onSignOut)
                AccountState.SignedOut -> SignedOut(error = null, onSignIn)
                is AccountState.Failed -> SignedOut(state.error, onSignIn)
            }
        }
    }
}

@Composable
private fun SignedOut(error: AppError?, onSignIn: () -> Unit) {
    val colors = VynoxTheme.colors
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(R.drawable.ic_account), contentDescription = null, Modifier.size(64.dp), tint = colors.textSecondary)
        Text(stringResource(R.string.account_intro), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = colors.accent)
                    Text(stringResource(R.string.account_warning_title), style = MaterialTheme.typography.titleSmall)
                }
                Text(stringResource(R.string.account_warning), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            }
        }
        error?.let {
            Text(
                stringResource(R.string.account_sign_in_failed, stringResource(it.messageRes())),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
                textAlign = TextAlign.Center,
            )
        }
        GlassButton(onClick = onSignIn, prominent = true) { Text(stringResource(R.string.settings_sign_in)) }
    }
}

@Composable
private fun SigningIn() {
    Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(36.dp), color = VynoxTheme.colors.accent)
        Text(stringResource(R.string.account_signing_in), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SignedIn(profile: AccountProfile, onSignOut: () -> Unit) {
    val colors = VynoxTheme.colors
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(profile.avatarUrl, contentDescription = null, Modifier.size(96.dp).clip(VynoxShapes.Pill).background(colors.surface))
        Text(profile.name, style = MaterialTheme.typography.titleLarge)
        profile.handle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary) }
        Text(stringResource(R.string.account_sign_out_info), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, textAlign = TextAlign.Center)
        GlassButton(onClick = onSignOut) { Text(stringResource(R.string.account_sign_out)) }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 560)
@Composable
private fun AccountScreenSignedOutPreview() {
    VynoxTheme { AccountScreen(AccountState.SignedOut, PaddingValues(vertical = 16.dp), {}, {}) }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 360)
@Composable
private fun AccountScreenSignedInPreview() {
    VynoxTheme { AccountScreen(AccountState.SignedIn(AccountProfile("Vynox", "@vynox", null)), PaddingValues(vertical = 16.dp), {}, {}) }
}
