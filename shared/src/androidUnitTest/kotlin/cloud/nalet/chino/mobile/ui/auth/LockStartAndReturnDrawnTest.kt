package cloud.nalet.chino.mobile.ui.auth

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import cloud.nalet.chino.mobile.App
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.auth.SignInLauncher
import cloud.nalet.chino.mobile.data.auth.SignInResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Change 3.C16 at the app's start and return (the specification, chino,
 * section 3.5.5), the app drawn whole, as the phone draws it: where an
 * account on the phone has a code, the app opens on who's watching at
 * every start - after it was ended while the code was asked too, which
 * opened nothing - and when it comes back to the front after 15 minutes or
 * more away, a title playing meanwhile not counting as away; add account
 * asks for the password. The clock of the 15 minutes is the test's; the
 * accounts are invented: Alex has no code, Mia has one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class LockStartAndReturnDrawnTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication() as Application
    private val server = WhosWatchingServer().apply { codes = mapOf("mia" to true) }

    /** Every process the test started: each closed after it, so that
     *  nothing of its app runs on into the next test. */
    private val processes = mutableListOf<AppContainer>()

    /** The app sets the image loader of its process as it starts; another
     *  test of this one may have made one already. */
    @OptIn(coil3.annotation.DelicateCoilApi::class)
    @Before
    fun newImageLoader() = coil3.SingletonImageLoader.reset()

    @After
    fun tearDown() {
        // The app taken out of the window, so that nothing of it is drawn on
        // into the next test.
        process = null
        compose.waitForIdle()
        processes.forEach { it.close() }
        server.shutdown()
    }

    /** A sign-in that says each time whether it asked for the password. */
    private class CountingSignIn : SignInLauncher {
        val asked = CopyOnWriteArrayList<Boolean>()
        override suspend fun signIn(): SignInResult = signIn(askPassword = false)
        override suspend fun signIn(askPassword: Boolean): SignInResult {
            asked += askPassword
            return SignInResult.Cancelled
        }
    }

    private val signIn = CountingSignIn()

    /** The app as each process draws it: a new one draws it anew. */
    private var process by mutableStateOf<AppContainer?>(null)

    private var now = 1_000_000L

    private fun start(c: AppContainer) {
        processes += c
        c.lockClock = { now }
        if (process == null) {
            process = c
            compose.setContent { process?.let { key(it) { App(container = it, signInLauncher = signIn) } } }
        } else {
            process = c
        }
        compose.waitForIdle()
    }

    private val inDialog = hasAnyAncestor(isDialog())

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun onWhosWatching() = shown("Who's watching?")

    /** Waits for [done], moving the test's clock on a quarter of a second at
     *  each look: the app's start waits on that clock. The 15 minutes away
     *  are on the test's own clock ([now]), which this doesn't move. */
    private fun waitMovingTheClock(done: () -> Boolean) = compose.waitUntil(30_000) {
        compose.mainClock.advanceTimeBy(250)
        done()
    }

    private fun AppContainer.open() = accountStore.snapshotBlocking().activeAccount?.id

    /** The phone with Alex open and Mia, whose code it has been told of. */
    private fun phone(): AppContainer = server.phone(app, "alex", "mia").also {
        runBlocking { it.accountStore.keepLockAndCap("mia", lockSet = true, capped = false) }
    }

    /** Alex chosen on who's watching: no code, the shell. */
    private fun openAlex() {
        waitMovingTheClock { onWhosWatching() }
        compose.onNode(hasText("Alex") and hasClickAction()).performClick()
        waitMovingTheClock { !onWhosWatching() }
    }

    private fun away(ms: Long, whilePlaying: (() -> Unit)? = null) {
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        now += ms / 2
        whilePlaying?.invoke()
        now += ms - ms / 2
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    @Test
    fun change3_C16_theAppEndedWhileTheCodeIsAskedOpensNothingAndStartsOnWhosWatching() {
        start(phone())
        waitMovingTheClock { onWhosWatching() }
        compose.onNode(hasText("Mia") and hasClickAction()).performClick()
        compose.waitUntil(30_000) { shown(ENTER_CODE_TITLE) }
        compose.onNode(hasSetTextAction() and inDialog).performTextInput("48")

        // The app ends with the question open, and starts again: a new
        // process over the same storage, as the ended one left it.
        start(server.again(app))

        waitMovingTheClock { onWhosWatching() }
        assertFalse(shown(ENTER_CODE_TITLE))
        assertEquals("alex", process!!.open())
        assertTrue(server.lockRequests.isEmpty())
    }

    @Test
    fun change3_C16_backAfterFifteenMinutesWhosWatchingOpensUnderThemNot() {
        val c = phone()
        start(c)
        openAlex()

        away(AWAY_MS - 1_000)
        assertFalse(onWhosWatching())

        away(AWAY_MS)
        waitMovingTheClock { onWhosWatching() }
        // The account that was open stays the active one until another is
        // chosen.
        assertEquals("alex", c.open())
    }

    @Test
    fun change3_C16_aTitlePlayingMeanwhileIsNotAway() {
        val c = phone()
        start(c)
        openAlex()

        // Twenty minutes away, a title playing in picture in picture until
        // ten minutes before the return.
        away(20 * 60_000L) { c.awayClock.playing() }
        assertEquals(PLAYING_IS_NOT_AWAY, !onWhosWatching())
    }

    @Test
    fun change3_C16_withoutACodeOnThePhoneTheAppStaysWhereItWas() {
        val c = server.phone(app, "alex", "mia")
        server.codes = emptyMap()
        start(c)
        openAlex()

        away(AWAY_MS * 4)
        assertFalse(onWhosWatching())
    }

    @Test
    fun change3_C16_addAccountAsksForThePassword() {
        start(phone())
        waitMovingTheClock { onWhosWatching() }
        // The sign-in is offered once the server was asked for it, or the
        // sign-in's own wait for it is over: add account is tapped until it
        // signs in, the clock moving on meanwhile.
        compose.waitUntil(30_000) {
            compose.onNode(hasText("Add account") and hasClickAction()).performClick()
            compose.mainClock.advanceTimeBy(250)
            signIn.asked.isNotEmpty()
        }
        assertEquals(true, signIn.asked.first())
    }
}
