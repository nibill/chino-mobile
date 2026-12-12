package cloud.nalet.chino.mobile.ui.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.downloads.DownloadsSummary
import cloud.nalet.chino.mobile.data.downloads.SIGN_OUT_TITLE
import cloud.nalet.chino.mobile.data.downloads.yourDownloadsGoSentence
import cloud.nalet.chino.mobile.ui.downloads.DownloadsGoQuestion
import cloud.nalet.chino.mobile.ui.downloads.LocalDeviceKind
import cloud.nalet.chino.mobile.ui.downloads.asksBeforeLeaving
import cloud.nalet.chino.mobile.ui.downloads.downloadsOf
import cloud.nalet.chino.mobile.ui.downloads.signOutOfThisPhone
import cloud.nalet.chino.mobile.ui.downloads.withCastingSentence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Signing out the account signed in, the same wherever it is pressed - the
 * avatar's menu, the account page, settings (the specification, chino,
 * section 16.5.5): asked first where its downloads go or its cast stops
 * ([SignOutQuestion]), then out, to who's watching where other accounts
 * remain on the phone and to sign in where none does.
 */
class SignOut internal constructor(
    private val container: AppContainer,
    private val nav: Navigator,
    private val scope: CoroutineScope,
    private val account: () -> String?,
    /** The accounts whose sign-out runs, pressed here or anywhere else. */
    private val inFlight: () -> Set<String>,
) {
    /** This one started, and runs until the screen goes. */
    private var started by mutableStateOf(false)

    /** A sign-out runs to its end once started (the TV's last position
     *  written first, up to a few seconds): busy until the screen goes, and
     *  no second one meanwhile for the account - not here, and not where
     *  another screen offers sign out. */
    val running: Boolean
        get() = started || account()?.let { it in inFlight() } == true

    /** The question's account, and the downloads that go with it; null while
     *  nothing is asked. */
    internal var asked by mutableStateOf<Pair<String, DownloadsSummary>?>(null)
        private set

    /** "Sign out" pressed. */
    fun press() {
        if (running) return
        val id = account() ?: return
        val summary = downloadsOf(container, id)
        if (asksBeforeLeaving(summary, container, id)) asked = id to summary else run(id, castingSaid = false)
    }

    internal fun cancel() {
        asked = null
    }

    internal fun run(id: String, castingSaid: Boolean) {
        if (started) return
        // The account's one sign-out: none starts while another runs.
        var claimed = false
        container.signOutsRunning.update { if (id in it) it else it + id.also { claimed = true } }
        if (!claimed) return
        started = true
        scope.launch {
            try {
                signOutOfThisPhone(container, id, castingSaid)
                val remaining = container.accountStore.snapshotBlocking().accounts
                if (remaining.isEmpty()) nav.replaceAll(AuthScreen()) else nav.replaceAll(AccountPickerScreen())
            } finally {
                container.signOutsRunning.update { it - id }
            }
        }
    }
}

/** The sign-out of the screen that calls it, for the account signed in. */
@Composable
fun rememberSignOut(): SignOut {
    val container = LocalAppContainer.current
    val nav = LocalNavigator.currentOrThrow
    val scope = rememberCoroutineScope()
    val active by container.accountStore.activeAccount.collectAsState(initial = null)
    val id by rememberUpdatedState(active?.id)
    val running by container.signOutsRunning.collectAsState()
    return remember(container, nav, scope) { SignOut(container, nav, scope, account = { id }, inFlight = { running }) }
}

/** The question before a sign-out that deletes downloads or stops a cast,
 *  while it is asked. It stays, its danger button busy, until the sign-out is
 *  done and the screen goes. */
@Composable
fun SignOutQuestion(signOut: SignOut) {
    val (id, summary) = signOut.asked ?: return
    val container = LocalAppContainer.current
    // While it casts: casting stops too, the question says.
    val casting = container.castingDeviceOf(id) != null
    DownloadsGoQuestion(
        title = SIGN_OUT_TITLE,
        sentence = withCastingSentence(if (summary.isEmpty) "" else yourDownloadsGoSentence(summary, LocalDeviceKind.current), container, id),
        onConfirm = { signOut.run(id, castingSaid = casting) },
        onDismiss = signOut::cancel,
        busy = signOut.running,
    )
}
