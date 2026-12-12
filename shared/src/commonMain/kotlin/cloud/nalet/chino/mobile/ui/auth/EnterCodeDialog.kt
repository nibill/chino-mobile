package cloud.nalet.chino.mobile.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.auth.Account
import cloud.nalet.chino.mobile.ui.components.Avatar
import cloud.nalet.chino.mobile.ui.components.CODE_MIN
import cloud.nalet.chino.mobile.ui.components.CodeField
import cloud.nalet.chino.mobile.ui.components.ErrorBanner
import cloud.nalet.chino.mobile.ui.components.QuestionDialog
import cloud.nalet.chino.mobile.ui.components.QuestionText
import cloud.nalet.chino.mobile.ui.theme.ChinoDim
import cloud.nalet.chino.mobile.ui.theme.ChinoFg
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the dialog [EnterCodeDialog] is. */
sealed interface CodeAsking {
    /** The code is typed. [wrong]: the tries left after the last wrong code,
     *  said as the field's error. [form]: the last code was no code. */
    data class Typing(val wrong: Int? = null, val form: Boolean = false) : CodeAsking

    /** The server checks it: unlock is busy, the field waits. */
    data object Checking : CodeAsking

    /** No try is taken for [secondsLeft]: the field and unlock go. */
    data class Locked(val secondsLeft: Int) : CodeAsking

    /** The server can't be reached: the banner, with try again. */
    data object Unreachable : CodeAsking
}

/** What [answer] makes of the dialog, and whether the code typed goes from
 *  the field: every answer empties it but no answer, whose try again sends
 *  the code still in it. Null: the account opened, or it signs in again -
 *  the dialog closes. */
internal fun afterAnswer(answer: Unlock): Pair<CodeAsking, Boolean>? = when (answer) {
    Unlock.Opened, Unlock.SignInRefused -> null
    is Unlock.Wrong -> CodeAsking.Typing(wrong = answer.triesLeft) to true
    is Unlock.Locked -> CodeAsking.Locked(answer.seconds) to true
    Unlock.CodeForm -> CodeAsking.Typing(form = true) to true
    Unlock.NoAnswer -> CodeAsking.Unreachable to false
}

/**
 * The question before an account with a code opens (change 3.C16 of the
 * specification, chino, section 3.5.5): the design system's dialog over
 * who's watching. **enter code**, the account's avatar and name under it;
 * the field **Code**, digits only, each a dot, with the hint “4 to 8
 * digits.”, the number keyboard up with the dialog; the quieter line for a
 * code forgotten; **cancel** and **unlock**, the emphasized button, which
 * can be pressed from four digits and is busy while the server checks.
 *
 * The server checks the code ([unlockAccount]) and the account opens only
 * then ([onOpened]). A wrong code empties the field and says the tries
 * left; after too many the field and unlock go for the minutes the server
 * says, counted down each second, and cancel reads close; without an answer
 * the error banner with try again. The code lives in this dialog's state
 * alone - never in what is saved for the screen - and goes as it closes.
 * [onSignInRefused]: the account's sign-in is refused, and it signs in
 * again.
 */
@Composable
fun EnterCodeDialog(
    account: Account,
    onOpened: () -> Unit,
    onSignInRefused: () -> Unit,
    onDismiss: () -> Unit,
) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var code by remember(account.id) { mutableStateOf("") }
    var asking by remember(account.id) { mutableStateOf<CodeAsking>(CodeAsking.Typing()) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    val checking = asking == CodeAsking.Checking
    val locked = asking as? CodeAsking.Locked
    val unlock: () -> Unit = unlock@{
        if (checking || locked != null || code.length < CODE_MIN) return@unlock
        val typed = code
        asking = CodeAsking.Checking
        scope.launch {
            val answer = unlockAccount(container, account.id, typed)
            when (val next = afterAnswer(answer)) {
                null -> {
                    code = ""
                    if (answer == Unlock.Opened) onOpened() else onSignInRefused()
                }
                else -> {
                    if (next.second) code = ""
                    asking = next.first
                }
            }
        }
    }

    // The number keyboard comes up with the dialog, and again when the
    // field comes back after the tries were stopped.
    LaunchedEffect(locked == null) {
        if (locked == null) {
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
    }
    // The minutes the tries are stopped, counted down each second; at 0 the
    // field and unlock come back.
    LaunchedEffect(locked) {
        val left = locked?.secondsLeft ?: return@LaunchedEffect
        delay(1_000)
        asking = if (left <= 1) CodeAsking.Typing() else CodeAsking.Locked(left - 1)
    }

    QuestionDialog(
        title = ENTER_CODE_TITLE,
        action = UNLOCK.takeIf { locked == null },
        onAction = unlock,
        onDismiss = {
            code = ""
            onDismiss()
        },
        busy = checking,
        dismissLabel = if (locked != null) CLOSE else CANCEL,
        danger = false,
        actionEnabled = code.length >= CODE_MIN,
        paneName = enterCodeFor(account.displayName),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(displayName = account.displayName, email = account.email, size = 40.dp)
            Text(
                text = account.displayName,
                color = ChinoFg,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (locked != null) {
            Text(
                text = lockedSentence(locked.secondsLeft),
                color = ChinoFg,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        } else {
            val typing = asking as? CodeAsking.Typing
            CodeField(
                label = CODE_LABEL,
                value = code,
                onValueChange = { code = it },
                hint = CODE_HINT,
                error = typing?.wrong?.let(::wrongCodeSentence) ?: CODE_FORM_ERROR.takeIf { typing?.form == true },
                enabled = !checking,
                focusRequester = focus,
                onDone = unlock,
            )
        }
        if (asking == CodeAsking.Unreachable) {
            ErrorBanner(text = CODE_UNREACHABLE, action = TRY_AGAIN, onAction = unlock)
        }
        QuestionText(FORGOT_IT_LINE, color = ChinoDim)
    }
}

/** The field's error for a code that isn't 4 to 8 digits (chapter 16,
 *  16.5.7). */
const val CODE_FORM_ERROR = "A code has 4 to 8 digits."
