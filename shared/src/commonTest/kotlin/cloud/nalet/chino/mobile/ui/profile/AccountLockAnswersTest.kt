package cloud.nalet.chino.mobile.ui.profile

import cloud.nalet.chino.mobile.data.api.LockAnswer
import cloud.nalet.chino.mobile.data.auth.Learned
import cloud.nalet.chino.mobile.data.auth.LockAndCap
import cloud.nalet.chino.mobile.ui.auth.CODES_DIFFER
import cloud.nalet.chino.mobile.ui.auth.CODE_FORM_ERROR
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Change 16.C21 (the specification, chino, section 16.5.7): what the
 * dialogs of the group account lock say before a code is sent, and what
 * each answer of the server makes of them.
 */
class AccountLockAnswersTest {
    @Test
    fun change16_C21_aCodeHas4To8DigitsAndTheTwoNewOnesAgree() {
        assertEquals(CodeErrors(), codeErrors(LockDialogKind.Set, "", "4826", "4826"))
        assertEquals(CodeErrors(), codeErrors(LockDialogKind.Set, "", "12345678", "12345678"))
        assertEquals(CodeErrors(new = CODE_FORM_ERROR), codeErrors(LockDialogKind.Set, "", "482", "482"))
        assertEquals(CodeErrors(new = CODE_FORM_ERROR), codeErrors(LockDialogKind.Set, "", "123456789", "123456789"))
        assertEquals(CodeErrors(again = CODES_DIFFER), codeErrors(LockDialogKind.Set, "", "4826", "4827"))
        // The current code is asked by change and remove alone.
        assertEquals(CodeErrors(current = CODE_FORM_ERROR), codeErrors(LockDialogKind.Change, "1", "4826", "4826"))
        assertEquals(CodeErrors(current = CODE_FORM_ERROR), codeErrors(LockDialogKind.Remove, "", "", ""))
        assertEquals(CodeErrors(), codeErrors(LockDialogKind.Remove, "4826", "", ""))
    }

    @Test
    fun change16_C21_eachAnswerIsItsState() {
        assertNull(afterChange(LockDialogKind.Change, LockAnswer.Done))
        assertEquals(
            Changing.Typing(CodeErrors(current = "That isn't the code. 1 try left.")),
            afterChange(LockDialogKind.Change, LockAnswer.Wrong(1)),
        )
        assertEquals(Changing.Locked(900), afterChange(LockDialogKind.Remove, LockAnswer.Locked(900)))
        assertEquals(Changing.SignInNeeded(), afterChange(LockDialogKind.Set, LockAnswer.CurrentNeeded))
        assertEquals(Changing.SignInNeeded(), afterChange(LockDialogKind.Set, LockAnswer.SignInRefused))
        assertEquals(Changing.Typing(CodeErrors(new = CODE_FORM_ERROR)), afterChange(LockDialogKind.Set, LockAnswer.CodeForm))
        assertEquals(Changing.Typing(CodeErrors(current = CODE_FORM_ERROR)), afterChange(LockDialogKind.Remove, LockAnswer.CodeForm))
        assertEquals(Changing.Failed("Couldn't set the code. Can't reach the server."), afterChange(LockDialogKind.Set, LockAnswer.NoAnswer))
        assertEquals(Changing.Failed("Couldn't change the code. Can't reach the server."), afterChange(LockDialogKind.Change, LockAnswer.Busy))
        assertEquals(Changing.Failed("Couldn't remove the code. Can't reach the server."), afterChange(LockDialogKind.Remove, LockAnswer.NoAnswer))
    }

    @Test
    fun change16_C21_theGroupFollowsTheServerAndIsHiddenWhereItKeepsNoCodes() {
        assertEquals(LockGroup.Known(true), lockGroupAfter(Learned.Answer(LockAndCap(lockSet = true, capped = false)), kept = null))
        assertEquals(LockGroup.Known(false), lockGroupAfter(Learned.Answer(LockAndCap(lockSet = false, capped = null)), kept = true))
        assertEquals(LockGroup.Hidden, lockGroupAfter(Learned.Answer(LockAndCap(lockSet = false, capped = null, keepsCodes = false)), kept = null))
        // Owner's question 3: without an answer, the settings' couldn't-load state.
        assertEquals(LockGroup.CouldntLoad, lockGroupAfter(Learned.NoAnswer, kept = true))
    }
}
