package cloud.nalet.chino.mobile.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.LocalAppRestart
import cloud.nalet.chino.mobile.data.auth.LocalSignInLauncher
import cloud.nalet.chino.mobile.ui.addons.TRY_AGAIN
import cloud.nalet.chino.mobile.ui.components.PrimaryButton
import cloud.nalet.chino.mobile.ui.components.QuietButton
import cloud.nalet.chino.mobile.ui.onboarding.AddServerScreen
import cloud.nalet.chino.mobile.ui.onboarding.CHANGE_SERVER
import cloud.nalet.chino.mobile.ui.shell.LogoMark
import cloud.nalet.chino.mobile.ui.shell.MainShellScreen
import cloud.nalet.chino.mobile.ui.theme.ChinoHeading
import kotlinx.coroutines.launch

/**
 * Sign in (3.4, figure 3.5). Tap → host platform's [SignInLauncher]
 * fires (Chrome Custom Tab → Keycloak code+PKCE → redirect) → tokens land
 * → AuthScreenModel runs userinfo + persists the Account → we navigate to
 * the main shell.
 *
 * Mirrors the web's react-oidc-context auto-redirect behaviour, except the
 * button press is explicit so the user can see what they're signing into
 * before the browser tab opens. Future polish: auto-trigger on first
 * composition if we want one-tap-fewer.
 */
class AuthScreen : Screen {
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val nav = LocalNavigator.currentOrThrow
        val container = LocalAppContainer.current
        val launcher = LocalSignInLauncher.current
        val model = remember { AuthScreenModel(container) }
        val state by model.state.collectAsState()
        val serverChanged by model.serverChanged.collectAsState()
        val restart = LocalAppRestart.current
        val scope = rememberCoroutineScope()

        // The server names another sign-in than the app had stored: the graph
        // is rebuilt on the new settings before anyone signs in (as after
        // Add-Server's connect; where the host's restart is a no-op, a fresh
        // screen at least).
        LaunchedEffect(serverChanged) {
            if (serverChanged) {
                restart()
                nav.replaceAll(AuthScreen())
            }
        }

        LaunchedEffect(state) {
            if (state is AuthUiState.Authenticated) {
                nav.replaceAll(MainShellScreen())
            }
        }

        Scaffold { padding ->
            Surface(
                modifier = Modifier.fillMaxSize().padding(padding),
                color = MaterialTheme.colorScheme.background,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                    ) {
                        LogoMark(sizeDp = 56)
                        // The server's name in the heading, so the person
                        // sees where they sign in before a page opens.
                        Text(
                            text = signInHeading(container.serverConfig?.baseUrl),
                            // The size and weight it had; the heading face.
                            fontSize = MaterialTheme.typography.displaySmall.fontSize,
                            lineHeight = MaterialTheme.typography.displaySmall.lineHeight,
                            fontWeight = FontWeight.Bold,
                            style = ChinoHeading,
                            textAlign = TextAlign.Center,
                            color = Color.White,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = SIGN_IN_SENTENCE,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        val signIn = { scope.launch { model.signIn(launcher) }; Unit }
                        val changeServer = { nav.push(AddServerScreen(changeServer = true)) }
                        when (val s = state) {
                            // Busy while the server is asked for its sign-in
                            // again (4 seconds at most) and while the page is
                            // open.
                            AuthUiState.Checking, AuthUiState.Signing -> {
                                SignInButton(busy = true, onClick = signIn)
                                QuietButton(label = CHANGE_SERVER, onClick = changeServer)
                            }
                            AuthUiState.Idle -> {
                                SignInButton(busy = false, onClick = signIn)
                                QuietButton(label = CHANGE_SERVER, onClick = changeServer)
                            }
                            AuthUiState.Authenticated -> Unit
                            is AuthUiState.Error -> {
                                Text(
                                    text = s.message,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                )
                                PrimaryButton(label = TRY_AGAIN, onClick = signIn, modifier = Modifier.fillMaxWidth())
                                QuietButton(label = CHANGE_SERVER, onClick = changeServer)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** sign in, the screen's primary button across the width. */
@Composable
private fun SignInButton(busy: Boolean, onClick: () -> Unit) {
    PrimaryButton(label = SIGN_IN, onClick = onClick, busy = busy, modifier = Modifier.fillMaxWidth())
}

/** The sentence under sign in's heading (3.4, figure 3.5); its button is
 *  [SIGN_IN]. */
internal const val SIGN_IN_SENTENCE = "The server's sign-in page opens in your browser."

/** The sign-in screen's heading: "sign in to" the host of the server it
 *  signs in to ([serverBaseUrl]), where one is known; else "sign in". */
internal fun signInHeading(serverBaseUrl: String?): String =
    serverBaseUrl
        ?.substringAfter("://")
        ?.substringBefore("/")
        ?.takeIf { it.isNotBlank() }
        ?.let { "$SIGN_IN to $it" }
        ?: SIGN_IN
