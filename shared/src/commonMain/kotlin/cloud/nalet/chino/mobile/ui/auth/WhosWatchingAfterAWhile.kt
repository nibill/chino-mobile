package cloud.nalet.chino.mobile.ui.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.Navigator
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.ui.onboarding.AddServerScreen
import cloud.nalet.chino.mobile.ui.player.PlayerScreen

/**
 * Where an account on the phone has a code, the app opens on who's watching
 * every time it comes back to the front after [AWAY_MS] or more away
 * (change 3.C16 of the specification, chino, section 3.5.5), so that an
 * account left open does not stay open. The account that was open stays the
 * active one until another is chosen - a cast and a download that run go on
 * - and choosing it again asks its code. A title playing in picture in
 * picture or in the background is not away ([PLAYING_IS_NOT_AWAY]). The
 * lifecycle is the app's: the activity's on Android, the hosting view
 * controller's on iOS.
 */
@Composable
fun WhosWatchingAfterAWhile(navigator: Navigator) {
    val container = LocalAppContainer.current
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { container.awayClock.left() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        val away = container.awayClock.cameBack() ?: return@LifecycleEventEffect
        if (away < AWAY_MS) return@LifecycleEventEffect
        val accounts = container.accountStore.snapshotBlocking().accounts
        if (!lockHolds(accounts)) return@LifecycleEventEffect
        if (alreadyAsks(navigator.items)) return@LifecycleEventEffect
        navigator.replaceAll(AccountPickerScreen())
    }
}

/**
 * Where the account open now was opened without the server's word on its
 * code - the server couldn't be reached, and the account open last stayed
 * open ([WITHOUT_THE_SERVER_THE_OPEN_ACCOUNT_STAYS]) - the server's next
 * answer sends the app to who's watching (change 3.C16 of the
 * specification, chino, section 3.5.5), whichever request of the app's it
 * answers: the shell's own looks at the server too, so nothing waits for
 * the person to do something. Choosing the account there asks its code; it
 * stays the active one until another is chosen. While the player is open
 * the return waits, and comes as it closes ([PLAYING_IS_NOT_AWAY]).
 */
@Composable
fun WhosWatchingOnceTheServerAnswers(navigator: Navigator) {
    val container = LocalAppContainer.current
    val store = container.accountStore
    val withoutItsCode by store.openWithoutItsCode.collectAsState(initial = remember { store.snapshotBlocking().openWithoutItsCode })
    val answers by container.serverReach.answers.collectAsState()
    val items = navigator.items
    val back = withoutItsCode &&
        answers > container.answersAsOpenedWithoutItsCode &&
        !onWhosWatching(items) &&
        !alreadyAsks(items) &&
        !(PLAYING_IS_NOT_AWAY && items.lastOrNull() is PlayerScreen)
    LaunchedEffect(back) {
        if (back) navigator.replaceAll(AccountPickerScreen())
    }
}

/** Whether the screens [items] are who's watching alone. */
private fun onWhosWatching(items: List<Screen>): Boolean = items.size == 1 && items.single() is AccountPickerScreen

/** Whether the screens [items] ask already who is there: sign in, or
 *  connect to a server, with no account's screen under them - change
 *  server opened over the shell does not, and Back from it goes into the
 *  account. Who's watching itself opens anew - a code half typed before the
 *  app left is gone with its dialog. */
internal fun alreadyAsks(items: List<Screen>): Boolean =
    items.isNotEmpty() && items.all { it is AuthScreen || it is AddServerScreen }
