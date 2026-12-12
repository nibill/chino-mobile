package cloud.nalet.chino.mobile.ui.auth

/*
 * The account lock's words, as the specification's chapter 3 (section 3.9)
 * and chapter 16 (section 16.9) have them, used exactly.
 */

/** The dialog's title. */
const val ENTER_CODE_TITLE = "enter code"

/** The field's label. */
const val CODE_LABEL = "Code"

/** The hint under the field. */
const val CODE_HINT = "4 to 8 digits."

/** The emphasized button. */
const val UNLOCK = "unlock"

/** The quiet button. */
const val CANCEL = "cancel"

/** The quiet button while the tries are stopped. */
const val CLOSE = "close"

/** The quieter line under the field. */
const val FORGOT_IT_LINE = "Forgot it? Set a new one in chino in a browser, or ask an admin of this server."

/** The error banner when the server can't be reached. */
const val CODE_UNREACHABLE = "The server checks this code, and it can't be reached."

/** The banner's action, which sends the code still in the field. */
const val TRY_AGAIN = "try again"

/** Under an account's name on who's watching, where it has a code and the
 *  server can't be reached. */
const val NEEDS_THE_SERVER = "needs the server"

/** The dialog, for a screen reader: whose code is asked. */
fun enterCodeFor(name: String): String = "Enter the code for $name"

/** The field's error after a wrong code: "That isn't the code. 4 tries
 *  left.", down to "1 try left." */
fun wrongCodeSentence(triesLeft: Int): String =
    "That isn't the code. $triesLeft ${if (triesLeft == 1) "try" else "tries"} left."

/**
 * The sentence while the tries are stopped, for [secondsLeft]: the seconds
 * the server said rounded up to minutes - "Try again in 15 minutes." - "in 1
 * minute" at 60 seconds, "in less than a minute" under them.
 */
fun lockedSentence(secondsLeft: Int): String = "Too many wrong codes. Try again in " + when {
    secondsLeft < 60 -> "less than a minute."
    else -> {
        val minutes = (secondsLeft + 59) / 60
        if (minutes == 1) "1 minute." else "$minutes minutes."
    }
}
