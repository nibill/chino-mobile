package cloud.nalet.chino.mobile.data.api

import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.CancellationException

/**
 * What chino-api answered to a code, checked (`POST /v1/me/lock/check`) or
 * set (`PUT /v1/me/lock`): its answers of ADR-0023, part 4, by status and
 * code (people.md, What chino-api keeps and checks). The app keeps no code:
 * the answer says nothing of it either.
 */
sealed interface LockAnswer {
    /** 204: the code is right, or it is set, changed or removed. */
    data object Done : LockAnswer

    /** 409 `no_code`: the account has no code, and is chosen without one. */
    data object NoCode : LockAnswer

    /** 403 `wrong_code`: not the account's code; [triesLeft], 4 to 1, before
     *  the tries stop. */
    data class Wrong(val triesLeft: Int) : LockAnswer

    /** 429 `locked`: no try is taken for [retryAfterSeconds], whatever is
     *  sent. */
    data class Locked(val retryAfterSeconds: Int) : LockAnswer

    /** 403 `current_needed`: a code is set, and changing it takes the current
     *  one or a sign-in at most 5 minutes old. Not a try. */
    data object CurrentNeeded : LockAnswer

    /** 400 `code_form`: not 4 to 8 digits. Not a try. */
    data object CodeForm : LockAnswer

    /** 503 with `Retry-After`: the server's checks of codes are all taken;
     *  nothing was tried. Sent once more after a second, then as
     *  [NoAnswer]. */
    data object Busy : LockAnswer

    /** The server keeps no codes: a chino-api older than the lock (404), or
     *  one without its database (503 "no database"). */
    data object KeepsNoCodes : LockAnswer

    /** 401: the account's sign-in is refused (chapter 17, 17.C11). */
    data object SignInRefused : LockAnswer

    /** No answer, a server error, or an answer the app can't read. */
    data object NoAnswer : LockAnswer
}

/** The answer of the lock's request [send], read by status and code. */
internal suspend fun lockAnswer(send: suspend () -> HttpResponse): LockAnswer = try {
    send()
    LockAnswer.Done
} catch (e: CancellationException) {
    throw e
} catch (e: ApiStatusException) {
    e.lockAnswer()
} catch (e: Exception) {
    LockAnswer.NoAnswer
}

/** A refusal of the lock's routes as a [LockAnswer]: by its status and its
 *  `error`, never by its words, but for the one line chino-api has no code
 *  for, the 503 of a server without its database. */
internal fun ApiStatusException.lockAnswer(): LockAnswer {
    val code = serverMessage
    return when {
        status == 403 && code == "wrong_code" -> values["triesLeft"]?.toIntOrNull()?.let { LockAnswer.Wrong(it) } ?: LockAnswer.NoAnswer
        status == 403 && code == "current_needed" -> LockAnswer.CurrentNeeded
        status == 429 && code == "locked" -> LockAnswer.Locked(
            (values["retryAfterSeconds"]?.toIntOrNull() ?: retryAfter?.toIntOrNull() ?: LOCKED_FOR_SECONDS).coerceAtLeast(1),
        )
        status == 409 && code == "no_code" -> LockAnswer.NoCode
        status == 400 && code == "code_form" -> LockAnswer.CodeForm
        status == 401 -> LockAnswer.SignInRefused
        status == 404 -> LockAnswer.KeepsNoCodes
        status == 503 && retryAfter != null -> LockAnswer.Busy
        status == 503 && code?.startsWith(NO_DATABASE) == true -> LockAnswer.KeepsNoCodes
        else -> LockAnswer.NoAnswer
    }
}

/** How long the tries stop, where a 429 says no time: chino-api's 15
 *  minutes. */
private const val LOCKED_FOR_SECONDS = 15 * 60

/** How chino-api's line starts on a server without its database, which
 *  keeps no codes. */
private const val NO_DATABASE = "no database"
