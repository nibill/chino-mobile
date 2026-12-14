package cloud.nalet.chino.mobile.data.auth

import kotlin.test.Test
import kotlin.test.assertEquals

/** Back from the sign-in page without signing in, the screen is as it was
 *  (3.4.1): a page the person closed is no failure. One that failed says
 *  why. */
class SignInFailureTest {
    @Test
    fun change3_C6_aPageThePersonClosedIsNoFailure() {
        assertEquals(SignInResult.Cancelled, signInFailure(cancelled = true, description = "User cancelled flow", error = null))
    }

    @Test
    fun change3_C6_aPageThatFailedSaysWhy() {
        assertEquals(SignInResult.Error("Network error"), signInFailure(cancelled = false, description = "Network error", error = null))
        assertEquals(SignInResult.Error("access_denied"), signInFailure(cancelled = false, description = " ", error = "access_denied"))
        assertEquals(SignInResult.Error("authorization failed"), signInFailure(cancelled = false, description = null, error = null))
    }
}
