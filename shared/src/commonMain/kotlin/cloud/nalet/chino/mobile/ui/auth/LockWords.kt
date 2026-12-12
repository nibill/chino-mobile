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

// Chapter 3, section 3.5.6: the request to set a code.

/** The request's quiet button. */
const val NOT_NOW = "not now"

/**
 * The request's sentence, for the accounts of [limited] by name, on this
 * [device] ("phone", "tablet"): "Mia's account on this phone has an age
 * limit. Without a code on your account, anyone using this phone can switch
 * to it.", and with several "2 accounts on this phone have an age limit.
 * ..."
 */
fun codeRequestSentence(limited: List<String>, device: String): String {
    val first = if (limited.size == 1) "${limited.single()}'s account on this $device has an age limit." else "${limited.size} accounts on this $device have an age limit."
    return "$first Without a code on your account, anyone using this $device can switch to it."
}

// Chapter 16, section 16.5.7 and 16.9: the account page's group.

/** The group's title. */
const val ACCOUNT_LOCK_TITLE = "account lock"

/** The group without a code. */
const val NO_CODE_SENTENCE = "No code. On a device with several accounts, anyone can switch to this account."

/** The group with a code. */
const val A_CODE_SENTENCE = "A code is asked before this account opens on a device with several accounts."

const val SET_A_CODE = "set a code"
const val CHANGE_CODE = "change code"
const val REMOVE_CODE = "remove code"

/** set a code's confirming button. */
const val SET_CODE = "set code"

const val NEW_CODE = "New code"
const val NEW_CODE_AGAIN = "New code again"
const val CURRENT_CODE = "Current code"

/** Two new codes that differ, the second field's error. */
const val CODES_DIFFER = "The two codes differ."

/** The quiet button in change code and remove code. */
const val FORGOT_CODE = "forgot code?"

/** What forgot code? says, and what a new code sent too late says. */
const val SIGN_IN_AGAIN_TO_SET = "Sign in again to set a new code."

const val SIGN_IN = "sign in"

const val CODE_SET_TOAST = "Code set"
const val CODE_CHANGED_TOAST = "Code changed"
const val CODE_REMOVED_TOAST = "Code removed"

const val COULDNT_SET = "Couldn't set the code."
const val COULDNT_CHANGE = "Couldn't change the code."
const val COULDNT_REMOVE = "Couldn't remove the code."

/** The sign-in that failed, as chapter 3's banner says it. */
const val COULDNT_SIGN_YOU_IN = "Couldn't sign you in."

/**
 * A forgot code? sign-in that came back as another account (owner's
 * question 2, [FORGOTTEN_CODE_NEEDS_THE_SAME_ACCOUNT]): whose sign-in is
 * needed. Not yet in the specification's words.
 */
fun anotherAccountsSignIn(name: String): String = "$ANOTHER_ACCOUNTS_SIGN_IN Sign in as $name to set a new code."

/** A forgot code? sign-in that came back as another account, where it is
 *  dropped and nothing more is offered ([FORGOTTEN_CODE_NEEDS_THE_SAME_ACCOUNT]
 *  off). Not yet in the specification's words. */
const val ANOTHER_ACCOUNTS_SIGN_IN = "That was another account's sign-in, so nothing changed."

/** The group's state while its answer is asked (owner's question 3). Not
 *  yet in the specification's words. */
const val COULDNT_LOAD_LOCK = "couldn't load the account lock"
