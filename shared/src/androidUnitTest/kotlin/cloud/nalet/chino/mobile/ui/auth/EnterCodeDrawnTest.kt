package cloud.nalet.chino.mobile.ui.auth

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.Navigator
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.auth.LocalSignInLauncher
import cloud.nalet.chino.mobile.data.auth.SignInLauncher
import cloud.nalet.chino.mobile.data.auth.SignInResult
import cloud.nalet.chino.mobile.ui.shell.MainShellScreen
import cloud.nalet.chino.mobile.ui.theme.ChinoTheme
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Change 3.C16 on who's watching, tapped and typed as a person does (the
 * specification, chino, section 3.5.5): choosing an account that has a
 * code opens the dialog enter code over who's watching, and the account
 * opens only once the server took its code - checked with that account's
 * own token, from this phone's installation id. Each answer of the server
 * is its state of the dialog. The server is chino-api's lock as a
 * MockWebServer answers it; the accounts are invented: Alex is open, Mia has
 * a code.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class EnterCodeDrawnTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication() as Application
    private val server = WhosWatchingServer().apply { codes = mapOf("mia" to true) }

    /** Whether the screen is drawn: taken away after each test, so that no
     *  dialog of it stays in the window into the next one. */
    private var drawn by mutableStateOf(true)

    @After
    fun tearDown() {
        drawn = false
        compose.waitForIdle()
        server.shutdown()
    }

    /** Waits for [done], moving the test's clock on a quarter of a second at
     *  each look: the dialog's waits of a second are on that clock. */
    private fun waitMovingTheClock(done: () -> Boolean) = compose.waitUntil(30_000) {
        compose.mainClock.advanceTimeBy(250)
        done()
    }

    private object NoSignIn : SignInLauncher {
        override suspend fun signIn(): SignInResult = SignInResult.Cancelled
    }

    private lateinit var nav: Navigator

    private fun whosWatching(c: AppContainer) {
        compose.setContent {
            CompositionLocalProvider(LocalAppContainer provides c, LocalSignInLauncher provides NoSignIn) {
                ChinoTheme {
                    if (drawn) {
                        Navigator(AccountPickerScreen()) {
                            nav = it
                            CurrentScreen()
                        }
                    }
                }
            }
        }
        compose.waitUntil(30_000) { compose.onAllNodes(hasText("Mia")).fetchSemanticsNodes().isNotEmpty() }
    }

    private val inDialog = hasAnyAncestor(isDialog())

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) = compose.waitUntil(30_000) { shown(text) }

    /** Taps Mia's tile, and waits for the dialog. */
    private fun chooseMia() {
        compose.onNode(hasText("Mia") and hasClickAction() and !inDialog).performClick()
        waitFor(ENTER_CODE_TITLE)
    }

    private fun type(code: String) {
        compose.onNode(hasSetTextAction() and inDialog).performTextInput(code)
    }

    private fun unlock() {
        compose.onNode(hasText(UNLOCK) and hasClickAction() and inDialog).performClick()
    }

    private fun AppContainer.open() = accountStore.snapshotBlocking().activeAccount?.id

    @Test
    fun change3_C16_aRightCodeOpensTheAccountOnlyOnceTheServerTookIt() {
        val c = server.phone(app, "alex", "mia")
        val answer = CountDownLatch(1)
        server.check = { _, _ ->
            answer.await(10, TimeUnit.SECONDS)
            MockResponse().setResponseCode(204)
        }
        whosWatching(c)
        chooseMia()
        // Whose code: Mia's avatar and name under the title; the field, its
        // hint, the line for a code forgotten.
        assertTrue(shown(CODE_LABEL) && shown(CODE_HINT) && shown(FORGOT_IT_LINE))
        assertTrue(compose.onAllNodes(hasText("Mia") and inDialog).fetchSemanticsNodes().isNotEmpty())
        // Nothing opened by choosing her.
        assertEquals("alex", c.open())

        type("4826")
        unlock()
        compose.waitUntil(30_000) { server.lockRequests.isNotEmpty() }
        // While the server checks: unlock busy, Alex still the one open.
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(UNLOCK) and inDialog and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "busy"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("alex", c.open())

        answer.countDown()
        compose.waitUntil(30_000) { c.open() == "mia" && nav.lastItem is MainShellScreen }
        // Checked as Mia, from this phone's installation id, the code in the
        // body alone.
        val (who, path, body) = server.lockRequests.single()
        assertEquals("mia", who)
        assertEquals("/api/v1/me/lock/check", path)
        val device = runBlocking { c.accountStore.installationId() }
        assertEquals("""{"code":"4826","device":"$device"}""", body)
    }

    @Test
    fun change3_C16_aWrongCodeEmptiesTheFieldAndSaysTheTriesLeft() {
        val c = server.phone(app, "alex", "mia")
        server.check = { _, _ ->
            WhosWatchingServer.json("""{"error":"wrong_code","values":{"triesLeft":3},"detail":"that is not the account's code"}""", 403)
        }
        whosWatching(c)
        chooseMia()
        type("1111")
        unlock()

        waitFor("That isn't the code. 3 tries left.")
        assertEquals("", compose.onNode(hasSetTextAction() and inDialog).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        assertEquals("alex", c.open())
        // The dialog stays, unlock there again.
        assertTrue(shown(UNLOCK))
    }

    @Test
    fun change3_C16_afterTooManyWrongCodesTheFieldAndUnlockGoUntilTheTimeIsUp() {
        val c = server.phone(app, "alex", "mia")
        val tries = AtomicInteger()
        server.check = { _, _ ->
            if (tries.incrementAndGet() == 1) {
                MockResponse().setResponseCode(429).setHeader("Retry-After", "2").setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"locked","values":{"retryAfterSeconds":2},"detail":"too many wrong codes: no try is taken until the time is up"}""")
            } else {
                MockResponse().setResponseCode(204)
            }
        }
        whosWatching(c)
        chooseMia()
        type("1111")
        unlock()

        waitFor("Too many wrong codes. Try again in less than a minute.")
        // No field, no unlock; cancel reads close.
        assertTrue(compose.onAllNodes(hasSetTextAction() and inDialog).fetchSemanticsNodes().isEmpty())
        assertFalse(shown(UNLOCK))
        assertTrue(shown(CLOSE))
        assertFalse(shown(CANCEL))
        assertEquals("alex", c.open())

        // At 0 the field and unlock come back.
        waitMovingTheClock { compose.onAllNodes(hasSetTextAction() and inDialog).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(shown(UNLOCK) && shown(CANCEL))
        type("4826")
        unlock()
        compose.waitUntil(30_000) { c.open() == "mia" }
    }

    @Test
    fun change3_C16_withoutAnAnswerTheBannerAndTryAgainSendsTheCodeStillInTheField() {
        val c = server.phone(app, "alex", "mia")
        val tries = AtomicInteger()
        server.check = { _, _ ->
            if (tries.incrementAndGet() == 1) MockResponse().setResponseCode(502) else MockResponse().setResponseCode(204)
        }
        whosWatching(c)
        chooseMia()
        type("4826")
        unlock()

        waitFor(CODE_UNREACHABLE)
        assertEquals("alex", c.open())
        compose.onNode(hasText(TRY_AGAIN) and hasClickAction() and inDialog).performClick()

        compose.waitUntil(30_000) { c.open() == "mia" }
        assertEquals(listOf("4826", "4826"), server.lockRequests.map { Regex("\"code\":\"(\\d+)\"").find(it.third)!!.groupValues[1] })
    }

    @Test
    fun change3_C16_aBusyServerIsAskedOnceMoreAfterASecondThenAsNoAnswer() {
        val c = server.phone(app, "alex", "mia")
        server.check = { _, _ -> MockResponse().setResponseCode(503).setHeader("Retry-After", "1").setBody("account lock busy\n") }
        whosWatching(c)
        chooseMia()
        type("4826")
        unlock()

        waitMovingTheClock { shown(CODE_UNREACHABLE) }
        assertEquals(2, server.lockRequests.size)
        assertEquals("alex", c.open())

        // Busy once, then the answer: it opens.
        val tries = AtomicInteger()
        server.check = { _, _ ->
            if (tries.incrementAndGet() == 1) MockResponse().setResponseCode(503).setHeader("Retry-After", "1").setBody("account lock busy\n") else MockResponse().setResponseCode(204)
        }
        compose.onNode(hasText(TRY_AGAIN) and hasClickAction() and inDialog).performClick()
        waitMovingTheClock { c.open() == "mia" }
        assertEquals(4, server.lockRequests.size)
    }

    @Test
    fun change3_C16_answersInAnyOrderLeaveEachAccountAsItsOwnAnswerSays() {
        // Mia has a code, the phone knows; asked as she is, the server
        // doesn't answer. Alex's answer comes after hers: sent once hers
        // went, its head a second later, well within the client's wait for
        // a byte and the 10 seconds a question may take.
        val c = server.phone(app, "alex", "mia")
        runBlocking { c.accountStore.keepLockAndCap("mia", lockSet = true, capped = false) }
        val miaAnswered = CountDownLatch(1)
        server.me = { id ->
            when (id) {
                "mia" -> MockResponse().setResponseCode(503).also { miaAnswered.countDown() }
                else -> {
                    miaAnswered.await(30, TimeUnit.SECONDS)
                    WhosWatchingServer.json("""{"sub":"$id","name":"$id","lock":{"set":false}}""").setHeadersDelay(1, TimeUnit.SECONDS)
                }
            }
        }
        // The clock moved on a frame at each look only.
        compose.mainClock.autoAdvance = false
        whosWatching(c)
        compose.waitUntil(30_000) {
            compose.mainClock.advanceTimeByFrame()
            c.accountStore.snapshotBlocking().accounts.first { it.id == "alex" }.lockSet == false
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        // Alex's answer leaves Mia dimmed.
        assertTrue(shown(NEEDS_THE_SERVER))
    }

    @Test
    fun change3_C16_aServerThatDoesntAnswerInTimeIsAsWithoutIt() {
        // Asked as Mia, the server answers a byte at a time: never within
        // the limit, and never slow enough for a byte's own time-out.
        val c = server.phone(app, "alex", "mia")
        runBlocking { c.accountStore.keepLockAndCap("mia", lockSet = true, capped = false) }
        server.me = { id ->
            if (id == "mia") {
                WhosWatchingServer.json("""{"sub":"mia","name":"mia","lock":{"set":true}}""" + " ".repeat(200))
                    .throttleBody(1, 5, TimeUnit.SECONDS)
            } else {
                null
            }
        }
        whosWatching(c)
        // Past the limit, the clock moved on: Mia can't be chosen without the
        // server, as section 3.5.5 has it.
        waitMovingTheClock { shown(NEEDS_THE_SERVER) }
        assertEquals("alex", c.open())
    }

    @Test
    fun change3_C16_withoutTheServerAnAccountWithACodeIsDimmedAndOpensNothing() {
        val c = server.phone(app, "alex", "mia")
        runBlocking { c.accountStore.keepLockAndCap("mia", lockSet = true, capped = false) }
        server.shutdown()
        whosWatching(c)

        waitFor(NEEDS_THE_SERVER)
        // Mia tapped: the server is asked again, and without it nothing
        // opens - no code is asked either - and Mia stays dimmed.
        compose.onNode(hasText("Mia") and hasClickAction()).performClick()
        waitMovingTheClock { compose.onAllNodes(hasText("Mia") and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(shown(ENTER_CODE_TITLE))
        assertTrue(shown(NEEDS_THE_SERVER))
        assertEquals("alex", c.open())
    }

    @Test
    fun change3_C16_aCodeTheServerDoesntAnswerInTimeIsNoAnswer() {
        val c = server.phone(app, "alex", "mia")
        // The answer comes a byte at a time: never within the limit.
        server.check = { _, _ ->
            WhosWatchingServer.json("""{"error":"wrong_code","triesLeft":4,"detail":"${" ".repeat(200)}"}""", 403).throttleBody(1, 5, TimeUnit.SECONDS)
        }
        whosWatching(c)
        chooseMia()
        type("4826")
        unlock()

        waitMovingTheClock { shown(CODE_UNREACHABLE) }
        assertEquals("alex", c.open())
        // No answer: the code stays in the field for try again, a dot for
        // each digit.
        assertEquals("\u2022".repeat(4), compose.onNode(hasSetTextAction() and inDialog).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    @Test
    fun change3_C16_cancelGoesBackToWhosWatchingAndOpensNothing() {
        val c = server.phone(app, "alex", "mia")
        whosWatching(c)
        chooseMia()
        type("48")
        compose.onNode(hasText(CANCEL) and hasClickAction() and inDialog).performClick()

        compose.waitUntil(5_000) { !shown(ENTER_CODE_TITLE) }
        assertIs<AccountPickerScreen>(nav.lastItem)
        assertEquals("alex", c.open())
        assertTrue(server.lockRequests.isEmpty())
        // Chosen again, the field is empty: nothing of the code was kept.
        chooseMia()
        assertEquals("", compose.onNode(hasSetTextAction() and inDialog).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    @Test
    fun change3_C16_anAccountWithoutACodeOpensAsTodayAskedAsItself() {
        val c = server.phone(app, "alex", "mia")
        server.codes = emptyMap()
        whosWatching(c)
        compose.onNode(hasText("Mia") and hasClickAction()).performClick()

        compose.waitUntil(30_000) { c.open() == "mia" && nav.lastItem is MainShellScreen }
        assertFalse(shown(ENTER_CODE_TITLE))
        assertTrue("mia" in server.meAsked)
        assertTrue(server.lockRequests.isEmpty())
    }

    @Test
    fun change3_C16_aCodeOfFewerThanFourDigitsCantBeSent() {
        val c = server.phone(app, "alex", "mia")
        whosWatching(c)
        chooseMia()
        type("482")
        unlock()
        compose.waitForIdle()
        assertTrue(server.lockRequests.isEmpty())
        // At most 8 digits, and digits only.
        type("1a23456789")
        assertEquals(8, compose.onNode(hasSetTextAction() and inDialog).fetchSemanticsNode().config[SemanticsProperties.EditableText].text.length)
    }
}
