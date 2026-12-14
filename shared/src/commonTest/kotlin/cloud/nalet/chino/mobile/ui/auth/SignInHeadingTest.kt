package cloud.nalet.chino.mobile.ui.auth

import kotlin.test.Test
import kotlin.test.assertEquals

/** Sign in is headed with the server's host, so the person sees where they
 *  sign in before a page opens (3.4.1, figure 3.5). */
class SignInHeadingTest {
    @Test
    fun change3_C6_theHeadingNamesTheServersHost() {
        assertEquals("sign in to media.example.org", signInHeading("https://media.example.org/api"))
        assertEquals("sign in to media.example.org:8443", signInHeading("https://media.example.org:8443"))
    }

    @Test
    fun change3_C6_withoutAHostTheHeadingIsSignInAlone() {
        assertEquals("sign in", signInHeading(null))
        assertEquals("sign in", signInHeading("https://"))
    }
}
