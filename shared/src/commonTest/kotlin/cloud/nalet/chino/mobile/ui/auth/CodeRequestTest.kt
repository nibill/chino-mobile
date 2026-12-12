package cloud.nalet.chino.mobile.ui.auth

import cloud.nalet.chino.mobile.data.auth.Account
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Change 3.C17 (the specification, chino, section 3.5.6): when the app asks
 * once to set a code, and in which words.
 */
class CodeRequestTest {
    private fun a(id: String, capped: Boolean? = false, lock: Boolean? = false, asked: Boolean = false, limited: Boolean? = false) =
        Account(id, id.replaceFirstChar { it.uppercase() }, "", "t", null, 0, 0, lockSet = lock, capped = capped, limited = limited, askedForCode = asked)

    @Test
    fun change3_C17_anAccountWithoutCapOrCodeBesideACappedOneIsAsked() {
        assertEquals(listOf("mia"), limitedBeside(listOf(a("alex"), a("mia", capped = true)), "alex")?.map { it.id })
        assertEquals(listOf("mia", "sam"), limitedBeside(listOf(a("alex"), a("mia", capped = true), a("sam", capped = true)), "alex")?.map { it.id })
    }

    @Test
    fun change3_C17_onceForEachAccountOnEachDevice() {
        assertNull(limitedBeside(listOf(a("alex", asked = true), a("mia", capped = true)), "alex"))
    }

    @Test
    fun change3_C17_notWhereTheAccountHasACapOrACodeOrNoCappedAccountIsBeside() {
        assertNull(limitedBeside(listOf(a("alex", lock = true), a("mia", capped = true)), "alex"))
        assertNull(limitedBeside(listOf(a("alex", capped = true), a("mia", capped = true)), "alex"))
        assertNull(limitedBeside(listOf(a("alex"), a("mia")), "alex"))
        assertNull(limitedBeside(listOf(a("alex")), "alex"))
        // What the server never said asks nothing.
        assertNull(limitedBeside(listOf(a("alex", capped = null), a("mia", capped = true)), "alex"))
        assertNull(limitedBeside(listOf(a("alex", lock = null), a("mia", capped = true)), "alex"))
    }

    @Test
    fun change3_C17_otherLimitsCountOnlyByTheOwnersRule() {
        val beside = limitedBeside(listOf(a("alex"), a("mia", limited = true)), "alex")
        assertEquals(if (ONLY_A_RATING_CAP_ASKS_FOR_A_CODE) null else listOf("mia"), beside?.map { it.id })
    }

    @Test
    fun change3_C17_theWordsForOneAndForSeveralOnAPhoneAndATablet() {
        assertEquals(
            "Mia's account on this phone has an age limit. Without a code on your account, anyone using this phone can switch to it.",
            codeRequestSentence(listOf("Mia"), "phone"),
        )
        assertEquals(
            "2 accounts on this tablet have an age limit. Without a code on your account, anyone using this tablet can switch to it.",
            codeRequestSentence(listOf("Mia", "Sam"), "tablet"),
        )
        assertEquals("not now", NOT_NOW)
        assertEquals("set a code", SET_A_CODE)
    }
}
