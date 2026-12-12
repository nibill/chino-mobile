package cloud.nalet.chino.mobile.data.auth

import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.api.ApiStatusException
import kotlinx.coroutines.CancellationException

/** What the server said of an account's code and its rating cap. */
data class LockAndCap(
    /** The account has a code. */
    val lockSet: Boolean,
    /** The account has a rating cap; null where the server says nothing of
     *  rights (one older than them). */
    val capped: Boolean?,
)

/** What [learnLockAndCap] learned: the answer, or why there is none. */
sealed interface Learned {
    data class Answer(val lockAndCap: LockAndCap) : Learned

    /** The server didn't answer, or failed: what was kept stands. */
    data object NoAnswer : Learned

    /** The account's sign-in is refused, or it has none left to renew. */
    data object SignInRefused : Learned
}

/**
 * Asks the server, as [accountId] - with its own token, renewed where it
 * must be, whoever is signed in - whether the account has a code and a
 * rating cap (`GET /api/v1/me`), and keeps the answer with the account for
 * when the server can't be reached (people.md, In the apps). A server older
 * than the lock says nothing of a code: none, then. Where no answer came,
 * what was kept stands.
 */
suspend fun AppContainer.learnLockAndCap(accountId: String): Learned {
    val bearer = try {
        tokenManager.validAccessTokenOf(accountId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return Learned.NoAnswer
    } ?: return Learned.SignInRefused
    val me = try {
        chinoApi.me(bearer)
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiStatusException) {
        return if (e.status == 401) Learned.SignInRefused else Learned.NoAnswer
    } catch (e: Exception) {
        return Learned.NoAnswer
    }
    // An answer for another account than asked is no answer for this one.
    if (me.sub != accountId) return Learned.NoAnswer
    val learned = LockAndCap(lockSet = me.lock?.set == true, capped = me.rights?.let { it.maxRating != null })
    accountStore.keepLockAndCap(accountId, learned.lockSet, learned.capped)
    return Learned.Answer(learned)
}
