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
