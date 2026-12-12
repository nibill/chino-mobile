package cloud.nalet.chino.mobile.ui.auth

/*
 * The account lock's rules that still wait for the owner's word. Each is the
 * lead's recommendation, built as one switch here, so that a change of mind
 * is this one edit; each pull request that builds one lists it under
 * "Awaiting the owner's word".
 */

/**
 * Owner's question 1. Without a connection, the app started anew on a phone
 * with two accounts or more opens the account that was open last, on its
 * downloads, and who's watching keeps it: it can be chosen again there
 * without its code, while another account with a code can't be switched to.
 * Off: such a start opens who's watching, where no account with a code can
 * be chosen without the server, the one that was open neither.
 */
const val WITHOUT_THE_SERVER_THE_OPEN_ACCOUNT_STAYS: Boolean = true

/**
 * Owner's question 6. A title that plays in picture in picture or in the
 * background keeps the app from being away: the 15 minutes after which it
 * opens on who's watching count from when it stopped playing. Off: they
 * count from when the app left the front.
 */
const val PLAYING_IS_NOT_AWAY: Boolean = true

/**
 * Owner's question 2. forgot code? signs the person in again with their
 * password; a sign-in that comes back as another account is refused - its
 * tokens are dropped, the account stays as it was - says whose sign-in is
 * needed, and offers sign in again. Off: it is dropped and the dialog
 * closes, saying nothing more than the specification does.
 */
const val FORGOTTEN_CODE_NEEDS_THE_SAME_ACCOUNT: Boolean = true

/**
 * Owner's question 3. The group account lock has the settings' own states:
 * the design system's small loader while the server is asked, and its
 * empty state for an error, with try again, where it didn't answer. It is
 * not shown where the server keeps no codes. Off: the group shows what the
 * server said last, kept with the account, and nothing while it was never
 * asked.
 */
const val ACCOUNT_LOCK_GROUP_HAS_ITS_STATES: Boolean = true

/**
 * Owner's question 5. The request to set a code shows where another account
 * on the device has a rating cap, as section 3.5.6 says. Off: also where
 * another account's rights are limited otherwise - a list of libraries,
 * downloads off - for which the specification has no words yet.
 */
const val ONLY_A_RATING_CAP_ASKS_FOR_A_CODE: Boolean = true
