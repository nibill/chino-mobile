package cloud.nalet.chino.mobile.ui.auth

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.Navigator
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.ui.onboarding.AddServerScreen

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

/** Whether the screens [items] ask already who is there: sign in, or
 *  connect to a server. Who's watching itself opens anew - a code half
 *  typed before the app left is gone with its dialog. */
internal fun alreadyAsks(items: List<Screen>): Boolean {
    val top = items.lastOrNull() ?: return false
    return top is AuthScreen || top is AddServerScreen
}
