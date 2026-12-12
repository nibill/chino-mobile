package cloud.nalet.chino.mobile.data.auth

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Change 3.C16 on iOS: add account, and every sign-in while the phone holds
 *  an account, asks for the password - its authorize URL has
 *  `prompt=login` - since Safari's shared sign-in may be another person's.
 *  The first sign-in has none. */
class IosAuthorizeUrlTest {
    private fun url(askPassword: Boolean) = authorizeUrl(
        base = "https://id.example.org/realms/m/protocol/openid-connect/auth",
        clientId = "chino-mobile",
        redirectUri = OAuthRedirect.URI,
        challenge = "abc",
        state = "xyz",
        askPassword = askPassword,
    )

    @Test
    fun change3_C16_aSignInBesideAnotherAccountAsksForThePassword() {
        assertTrue("&prompt=login" in url(askPassword = true), url(askPassword = true))
        assertFalse("prompt=" in url(askPassword = false))
        assertTrue(url(askPassword = true).startsWith("https://id.example.org/realms/m/protocol/openid-connect/auth?client_id=chino-mobile&"))
    }
}
