package cloud.nalet.chino.mobile.ui.auth

import kotlin.test.Test
import kotlin.test.assertEquals

/** Sign in is headed "sign in to", then the server's host on a line of its
 *  own, so the person sees where they sign in before a page opens (3.4.1,
 *  figure 3.5). The host may break after a dot, never inside a label. */
class SignInHeadingTest {
    @Test
    fun change3_C6_theHostStandsOnALineOfItsOwnInLowercase() {
        assertEquals("sign in to\nmedia.\u200Bexample.\u200Borg", signInHeading("https://Media.Example.ORG/api"))
        assertEquals("sign in to\nmedia.\u200Bexample.\u200Borg:8443", signInHeading("https://media.example.org:8443"))
    }

    @Test
    fun change3_C6_aHostBreaksAfterADotNeverAtAHyphen() {
        // A zero-width space after each dot; a word joiner after a hyphen,
        // where a line could otherwise end inside the label.
        assertEquals("films.\u200Bhome-\u2060server.\u200Bexample.\u200Borg", breakableHost("films.home-server.example.org"))
    }

    @Test
    fun change3_C6_withoutAHostTheHeadingIsSignInAlone() {
        assertEquals("sign in", signInHeading(null))
        assertEquals("sign in", signInHeading("https://"))
    }
}
