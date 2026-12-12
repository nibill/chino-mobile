package cloud.nalet.chino.mobile.ui.auth

import androidx.compose.runtime.Composable
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.auth.Account
import cloud.nalet.chino.mobile.data.auth.learnLockAndCap
import cloud.nalet.chino.mobile.ui.components.QuestionDialog
import cloud.nalet.chino.mobile.ui.components.QuestionText
import cloud.nalet.chino.mobile.data.downloads.DeviceKind
import cloud.nalet.chino.mobile.ui.downloads.toItsEnd

/**
 * The accounts beside [opened] that have an age limit, where the app asks
 * [opened]'s person once to set a code (change 3.C17 of the specification,
 * chino, section 3.5.6): [opened] has neither a rating cap nor a code, as
 * the server said last, was not asked on this phone before, and another
 * account on the phone has a rating cap - or, where
 * [ONLY_A_RATING_CAP_ASKS_FOR_A_CODE] is off, other limits. Null where
 * nothing is asked; an account the server was never asked about asks
 * nothing.
 */
fun limitedBeside(accounts: List<Account>, opened: String): List<Account>? {
    val account = accounts.firstOrNull { it.id == opened } ?: return null
    if (account.askedForCode || account.lockSet != false || account.capped != false) return null
    if (!ONLY_A_RATING_CAP_ASKS_FOR_A_CODE && account.limited == true) return null
    val limited = accounts.filter { other ->
        other.id != opened && (other.capped == true || (!ONLY_A_RATING_CAP_ASKS_FOR_A_CODE && other.limited == true))
    }
    return limited.takeIf { it.isNotEmpty() }
}

/**
 * Whether the app asks [opened]'s person, once, to set a code before home
 * ([limitedBeside]); what it learns of [opened] first where the server was
 * never asked as it (a new account, added just now). Asked or not, it is
 * the last time on this phone: the request is kept as made as it shows.
 * Runs to its end once started.
 */
suspend fun askOnceForCode(container: AppContainer, opened: String): List<Account>? = toItsEnd {
    val store = container.accountStore
    val here = store.snapshotBlocking().accounts.firstOrNull { it.id == opened } ?: return@toItsEnd null
    if (here.askedForCode) return@toItsEnd null
    if (here.lockSet == null || here.capped == null) container.learnLockAndCap(opened)
    val limited = limitedBeside(store.snapshotBlocking().accounts, opened) ?: return@toItsEnd null
    store.markAskedForCode(opened)
    limited
}

/**
 * The request to set a code (change 3.C17, section 3.5.6), the design
 * system's dialog before home: **set a code**, its title; whose age limit
 * is at stake on this [device]; **not now**, the quiet button, and **set a
 * code**, the emphasized one ([onSetACode]: the dialog of section 16.5.7
 * for a new code).
 */
@Composable
fun CodeRequestDialog(limited: List<Account>, device: DeviceKind, onNotNow: () -> Unit, onSetACode: () -> Unit) {
    QuestionDialog(
        title = SET_A_CODE,
        action = SET_A_CODE,
        onAction = onSetACode,
        onDismiss = onNotNow,
        dismissLabel = NOT_NOW,
        danger = false,
    ) {
        QuestionText(codeRequestSentence(limited.map { it.displayName }, device.word))
    }
}
