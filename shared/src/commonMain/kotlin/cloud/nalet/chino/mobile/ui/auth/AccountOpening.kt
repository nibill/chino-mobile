package cloud.nalet.chino.mobile.ui.auth

import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.ui.downloads.leaveCastingOf
import cloud.nalet.chino.mobile.ui.downloads.toItsEnd

/** How an account comes to be opened: each way one becomes the active
 *  account on this phone. */
enum class OpenedBy {
    /** Chosen on who's watching. */
    Pick,

    /** Signed in just now: the first sign-in, add account, sign in again. */
    SignIn,
}

/**
 * The one place where an account becomes the active one on this phone
 * (change 3.C20 of the specification, chino, section 3.5.5): a pick on
 * who's watching and the end of a sign-in alike. Nothing else makes an
 * account the active one: when the open account goes - signed out, removed,
 * its sign-in refused - nobody is active after it, and the app opens on
 * who's watching, or on sign in where no account is left.
 *
 * The account casting until now stops, its last position written first,
 * and a toast says so - the switch asks nothing of that. Runs to its end
 * once started.
 */
suspend fun openAccount(container: AppContainer, target: String, by: OpenedBy) = toItsEnd {
    val from = container.accountStore.snapshotBlocking().activeAccount?.id
    accountLeavingFor(from, target)?.let { leaveCastingOf(container, it) }
    container.accountStore.setActive(target)
}
