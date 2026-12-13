package cloud.nalet.chino.mobile.ui.profile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.currentTimeMillis
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.api.LockAnswer
import cloud.nalet.chino.mobile.data.api.NO_ANSWER_SENTENCE
import cloud.nalet.chino.mobile.data.auth.Account
import cloud.nalet.chino.mobile.data.auth.Learned
import cloud.nalet.chino.mobile.data.auth.learnLockAndCap
import cloud.nalet.chino.mobile.data.auth.LocalSignInLauncher
import cloud.nalet.chino.mobile.data.auth.SignInLauncher
import cloud.nalet.chino.mobile.data.auth.SignInResult
import cloud.nalet.chino.mobile.ui.auth.CHANGE_CODE
import cloud.nalet.chino.mobile.ui.auth.CLOSE
import cloud.nalet.chino.mobile.ui.auth.CANCEL
import cloud.nalet.chino.mobile.ui.auth.CODES_DIFFER
import cloud.nalet.chino.mobile.ui.auth.CODE_CHANGED_TOAST
import cloud.nalet.chino.mobile.ui.auth.CODE_FORM_ERROR
import cloud.nalet.chino.mobile.ui.auth.CODE_HINT
import cloud.nalet.chino.mobile.ui.auth.CODE_REMOVED_TOAST
import cloud.nalet.chino.mobile.ui.auth.CODE_SET_TOAST
import cloud.nalet.chino.mobile.ui.auth.COULDNT_CHANGE
import cloud.nalet.chino.mobile.ui.auth.COULDNT_REMOVE
import cloud.nalet.chino.mobile.ui.auth.COULDNT_SET
import cloud.nalet.chino.mobile.ui.auth.COULDNT_SIGN_YOU_IN
import cloud.nalet.chino.mobile.ui.auth.CURRENT_CODE
import cloud.nalet.chino.mobile.ui.auth.FORGOTTEN_CODE_NEEDS_THE_SAME_ACCOUNT
import cloud.nalet.chino.mobile.ui.auth.FORGOT_CODE
import cloud.nalet.chino.mobile.ui.auth.NEW_CODE
import cloud.nalet.chino.mobile.ui.auth.NEW_CODE_AGAIN
import cloud.nalet.chino.mobile.ui.auth.REMOVE_CODE
import cloud.nalet.chino.mobile.ui.auth.SET_A_CODE
import cloud.nalet.chino.mobile.ui.auth.SET_CODE
import cloud.nalet.chino.mobile.ui.auth.SIGN_IN
import cloud.nalet.chino.mobile.ui.auth.SIGN_IN_AGAIN_TO_SET
import cloud.nalet.chino.mobile.ui.auth.ANOTHER_ACCOUNTS_SIGN_IN
import cloud.nalet.chino.mobile.ui.auth.anotherAccountsSignIn
import cloud.nalet.chino.mobile.ui.auth.lockedSentence
import cloud.nalet.chino.mobile.ui.auth.wrongCodeSentence
import cloud.nalet.chino.mobile.ui.components.CodeField
import cloud.nalet.chino.mobile.ui.components.ErrorBanner
import cloud.nalet.chino.mobile.ui.components.QuestionDialog
import cloud.nalet.chino.mobile.ui.components.QuestionText
import cloud.nalet.chino.mobile.ui.components.QuietButton
import cloud.nalet.chino.mobile.ui.components.Toast
import cloud.nalet.chino.mobile.ui.theme.ChinoFg
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The three dialogs of the group account lock (chapter 16, 16.5.7): the
 *  title, the confirming button, what a failure starts with, the toast. */
enum class LockDialogKind(
    val title: String,
    val action: String,
    val failed: String,
    val toast: String,
    /** It has the field Current code. */
    val asksCurrent: Boolean,
    /** It has the fields New code and New code again. */
    val asksNew: Boolean,
) {
    Set(SET_A_CODE, SET_CODE, COULDNT_SET, CODE_SET_TOAST, asksCurrent = false, asksNew = true),
    Change(CHANGE_CODE, CHANGE_CODE, COULDNT_CHANGE, CODE_CHANGED_TOAST, asksCurrent = true, asksNew = true),
    Remove(REMOVE_CODE, REMOVE_CODE, COULDNT_REMOVE, CODE_REMOVED_TOAST, asksCurrent = true, asksNew = false),
}

/** The fields' errors, each in place of its hint; none where all are null. */
data class CodeErrors(val current: String? = null, val new: String? = null, val again: String? = null) {
    val none: Boolean get() = current == null && new == null && again == null
}

/** A code as the server takes one: 4 to 8 digits. */
private val CODE_FORM = Regex("^[0-9]{4,8}$")

/**
 * What the dialog says before anything is sent: a code of another length
 * than 4 to 8 digits is its field's error, "A code has 4 to 8 digits.", and
 * New code again that differs from New code "The two codes differ."
 */
fun codeErrors(kind: LockDialogKind, current: String, new: String, again: String): CodeErrors = CodeErrors(
    current = CODE_FORM_ERROR.takeIf { kind.asksCurrent && !CODE_FORM.matches(current) },
    new = CODE_FORM_ERROR.takeIf { kind.asksNew && !CODE_FORM.matches(new) },
    again = CODES_DIFFER.takeIf { kind.asksNew && CODE_FORM.matches(new) && again != new },
)

/** Where the dialog is. */
sealed interface Changing {
    /** The codes are typed; [errors] from the last try. */
    data class Typing(val errors: CodeErrors = CodeErrors()) : Changing

    /** It is sent: the button is busy, the fields wait. */
    data object Sending : Changing

    /** No try is taken for [secondsLeft]: the fields and the button go. */
    data class Locked(val secondsLeft: Int) : Changing

    /** It couldn't be done: the error banner, [sentence]; the fields stay. */
    data class Failed(val sentence: String) : Changing

    /** "Sign in again to set a new code.", with sign in: forgot code?, or a
     *  new code sent more than 5 minutes after the sign-in. [another]: the
     *  last sign-in came back as another account, whose name is said. */
    data class SignInNeeded(val another: Boolean = false) : Changing

    /** The sign-in's page is open. */
    data object SigningIn : Changing
}

/** What the server's [answer] makes of the dialog [kind]: null where it is
 *  done; [Changing.Typing] with its errors where a code was refused. A
 *  server that keeps no codes is [LockAnswer.KeepsNoCodes], for the caller. */
fun afterChange(kind: LockDialogKind, answer: LockAnswer): Changing? = when (answer) {
    LockAnswer.Done -> null
    is LockAnswer.Wrong -> Changing.Typing(CodeErrors(current = wrongCodeSentence(answer.triesLeft)))
    is LockAnswer.Locked -> Changing.Locked(answer.retryAfterSeconds)
    // No current code (set a code), or one sent too late after forgot code?.
    LockAnswer.CurrentNeeded, LockAnswer.SignInRefused -> Changing.SignInNeeded()
    LockAnswer.CodeForm -> Changing.Typing(
        if (kind.asksNew) CodeErrors(new = CODE_FORM_ERROR) else CodeErrors(current = CODE_FORM_ERROR),
    )
    LockAnswer.NoCode, LockAnswer.Busy, LockAnswer.NoAnswer, LockAnswer.KeepsNoCodes -> Changing.Failed("${kind.failed} $NO_ANSWER_SENTENCE")
}

/**
 * After a change of [accountId]'s code that got no answer - the server may
 * have made it all the same - the server is asked once more what it keeps
 * (`GET /api/v1/me`) before the dialog says anything. Where the account is
 * now as [kind] leaves it, with a code after set a code, without one after
 * remove code, it is done; else no answer, as before, with what the server
 * said kept. Where that gets no answer either, the account is kept as one
 * with a code until the server says otherwise: one that needs the server's
 * word, dimmed on who's watching without it, and the lock holds.
 */
internal suspend fun askedAgainAfterNoAnswer(container: AppContainer, accountId: String, kind: LockDialogKind): LockAnswer =
    when (val learned = container.learnLockAndCap(accountId)) {
        is Learned.Answer -> when {
            kind == LockDialogKind.Set && learned.lockAndCap.lockSet -> LockAnswer.Done
            kind == LockDialogKind.Remove && !learned.lockAndCap.lockSet -> LockAnswer.Done
            else -> LockAnswer.NoAnswer
        }
        else -> {
            val kept = container.accountStore.snapshotBlocking().accounts.firstOrNull { it.id == accountId }
            container.accountStore.keepLockAndCap(accountId, lockSet = true, capped = kept?.capped)
            LockAnswer.NoAnswer
        }
    }

/** What a sign-in for forgot code? came back as. */
sealed interface SignedInAgain {
    /** The same account: its tokens replaced, its sign-in fresh. */
    data object Same : SignedInAgain

    /** Another account: its tokens dropped, nothing kept. */
    data object Another : SignedInAgain

    data object Cancelled : SignedInAgain

    data class Failed(val message: String) : SignedInAgain
}

/**
 * forgot code?: [account] signs in again with its password (`prompt=login`),
 * so that the server takes a new code without the current one for 5
 * minutes. The tokens replace the account's only where the sign-in is the
 * same account's; another account's are dropped, and the phone stays as it
 * was (chapter 16, 16.5.7).
 */
suspend fun signInAgainFor(container: AppContainer, launcher: SignInLauncher, account: Account): SignedInAgain {
    val result = try {
        launcher.signIn(askPassword = true)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SignInResult.Error(e.message ?: e::class.simpleName.orEmpty())
    }
    return when (result) {
        SignInResult.Cancelled -> SignedInAgain.Cancelled
        is SignInResult.Error -> SignedInAgain.Failed(result.message)
        is SignInResult.Success -> {
            val sub = try {
                container.oidcDeviceClient.fetchUserInfo(result.tokens.accessToken)?.sub
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            when {
                sub == null -> SignedInAgain.Failed(NO_ANSWER_SENTENCE)
                sub != account.id -> SignedInAgain.Another
                else -> {
                    val now = container.accountStore.snapshotBlocking().accounts.firstOrNull { it.id == account.id } ?: account
                    container.accountStore.addOrUpdate(
                        now.copy(
                            accessToken = result.tokens.accessToken,
                            refreshToken = result.tokens.refreshToken ?: now.refreshToken,
                            expiresAtEpochMillis = result.tokens.expiresAtEpochMillis,
                            lastUsedAt = currentTimeMillis(),
                        ),
                    )
                    SignedInAgain.Same
                }
            }
        }
    }
}

/**
 * The dialogs of the group account lock (change 16.C21 of the
 * specification, chino, section 16.5.7), the design system's, titled with
 * the action: **set a code** with New code and New code again; **change
 * code** with Current code before them; **remove code** with Current code
 * alone; **cancel** and the action. The fields take digits only, each a
 * dot; the number keyboard comes up with the dialog. The server keeps the
 * code and checks the current one; the codes live in this dialog's state
 * alone and go as it closes. Done, it closes, the toast says so and
 * [onDone] says whether the account has a code now. **forgot code?**
 * (change, remove) signs the person in again with their password, then asks
 * for a new code alone. [onKeepsNoCodes]: the server keeps no codes.
 */
@Composable
fun LockCodeDialog(
    account: Account,
    kind: LockDialogKind,
    onDone: (set: Boolean) -> Unit,
    onKeepsNoCodes: () -> Unit,
    onDismiss: () -> Unit,
) {
    val container = LocalAppContainer.current
    val launcher = LocalSignInLauncher.current
    val scope = rememberCoroutineScope()
    var shown by remember(account.id) { mutableStateOf(kind) }
    var current by remember(account.id) { mutableStateOf("") }
    var new by remember(account.id) { mutableStateOf("") }
    var again by remember(account.id) { mutableStateOf("") }
    var changing by remember(account.id) { mutableStateOf<Changing>(Changing.Typing()) }
    val first = remember { FocusRequester() }
    val second = remember { FocusRequester() }
    val third = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun clear() {
        current = ""
        new = ""
        again = ""
    }

    val busy = changing == Changing.Sending || changing == Changing.SigningIn
    val locked = changing as? Changing.Locked
    val signInNeeded = changing as? Changing.SignInNeeded

    val send: () -> Unit = send@{
        if (busy || locked != null) return@send
        val errors = codeErrors(shown, current, new, again)
        if (!errors.none) {
            changing = Changing.Typing(errors)
            return@send
        }
        val dialog = shown
        val code = new.takeIf { dialog.asksNew }
        val typedCurrent = current.takeIf { dialog.asksCurrent }
        changing = Changing.Sending
        scope.launch {
            val answer = changeLockOf(container, account.id, code, typedCurrent).let {
                if (it == LockAnswer.NoAnswer) askedAgainAfterNoAnswer(container, account.id, dialog) else it
            }
            if (answer == LockAnswer.KeepsNoCodes) {
                clear()
                onKeepsNoCodes()
                return@launch
            }
            when (val next = afterChange(dialog, answer)) {
                null -> {
                    clear()
                    val set = dialog != LockDialogKind.Remove
                    val kept = container.accountStore.snapshotBlocking().accounts.firstOrNull { it.id == account.id }
                    container.accountStore.keepLockAndCap(account.id, lockSet = set, capped = kept?.capped)
                    container.toasts.tryEmit(Toast(dialog.toast))
                    onDone(set)
                }
                is Changing.Typing -> {
                    // A refused current code goes from its field; the new
                    // ones stay where only they were refused.
                    if (next.errors.current != null) current = ""
                    if (next.errors.new != null) {
                        new = ""
                        again = ""
                    }
                    changing = next
                }
                is Changing.Locked, is Changing.SignInNeeded -> {
                    clear()
                    changing = next
                }
                else -> changing = next
            }
        }
    }

    val signIn: () -> Unit = signIn@{
        if (busy) return@signIn
        changing = Changing.SigningIn
        scope.launch {
            when (signInAgainFor(container, launcher, account)) {
                SignedInAgain.Same -> {
                    clear()
                    shown = LockDialogKind.Set
                    changing = Changing.Typing()
                }
                SignedInAgain.Another -> changing = if (FORGOTTEN_CODE_NEEDS_THE_SAME_ACCOUNT) {
                    Changing.SignInNeeded(another = true)
                } else {
                    Changing.Failed(ANOTHER_ACCOUNTS_SIGN_IN)
                }
                SignedInAgain.Cancelled -> changing = Changing.SignInNeeded()
                is SignedInAgain.Failed -> changing = Changing.Failed(COULDNT_SIGN_YOU_IN)
            }
        }
    }

    // The number keyboard comes up with the dialog, on its first field, and
    // again when the fields come back.
    val typing = changing is Changing.Typing || changing is Changing.Failed
    LaunchedEffect(shown, typing) {
        if (typing) {
            runCatching { first.requestFocus() }
            keyboard?.show()
        }
    }
    // The minutes the tries are stopped, counted down each second; at 0 the
    // fields and the button come back.
    LaunchedEffect(locked) {
        val left = locked?.secondsLeft ?: return@LaunchedEffect
        delay(1_000)
        changing = if (left <= 1) Changing.Typing() else Changing.Locked(left - 1)
    }

    QuestionDialog(
        title = shown.title,
        action = when {
            locked != null -> null
            signInNeeded != null || changing == Changing.SigningIn -> SIGN_IN
            else -> shown.action
        },
        onAction = if (signInNeeded != null || changing == Changing.SigningIn) signIn else send,
        onDismiss = {
            clear()
            onDismiss()
        },
        busy = busy,
        dismissLabel = if (locked != null) CLOSE else CANCEL,
        danger = shown == LockDialogKind.Remove && signInNeeded == null && changing != Changing.SigningIn,
    ) {
        when {
            locked != null -> Text(
                text = lockedSentence(locked.secondsLeft),
                color = ChinoFg,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            signInNeeded != null || changing == Changing.SigningIn -> {
                if (signInNeeded?.another == true) {
                    QuestionText(anotherAccountsSignIn(account.displayName))
                } else {
                    QuestionText(SIGN_IN_AGAIN_TO_SET)
                }
            }
            else -> {
                val errors = (changing as? Changing.Typing)?.errors ?: CodeErrors()
                val enabled = changing != Changing.Sending
                val fields = buildList {
                    if (shown.asksCurrent) add(Triple(CURRENT_CODE, current, errors.current))
                    if (shown.asksNew) {
                        add(Triple(NEW_CODE, new, errors.new))
                        add(Triple(NEW_CODE_AGAIN, again, errors.again))
                    }
                }
                val requesters = listOf(first, second, third)
                fields.forEachIndexed { i, (label, value, error) ->
                    val last = i == fields.lastIndex
                    CodeField(
                        label = label,
                        value = value,
                        onValueChange = { typed ->
                            when (label) {
                                CURRENT_CODE -> current = typed
                                NEW_CODE -> new = typed
                                else -> again = typed
                            }
                        },
                        hint = CODE_HINT.takeIf { label == NEW_CODE },
                        error = error,
                        enabled = enabled,
                        focusRequester = requesters[i],
                        imeAction = if (last) ImeAction.Done else ImeAction.Next,
                        onDone = if (last) send else ({ runCatching { requesters[i + 1].requestFocus() }; Unit }),
                    )
                }
                (changing as? Changing.Failed)?.let { ErrorBanner(text = it.sentence) }
                if (shown.asksCurrent) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        QuietButton(label = FORGOT_CODE, onClick = { changing = Changing.SignInNeeded() }, enabled = enabled)
                    }
                }
            }
        }
    }
}
