package cloud.nalet.chino.mobile.ui.auth

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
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
import cloud.nalet.chino.mobile.ui.components.ToastHost
import cloud.nalet.chino.mobile.ui.shell.MainShellScreen
import cloud.nalet.chino.mobile.ui.theme.ChinoTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Change 3.C17 on who's watching, tapped as a person does (the
 * specification, chino, section 3.5.6): an account with neither a rating
 * cap nor a code, opened beside one with a cap, is asked once, before home,
 * to set a code. The server is chino-api as a MockWebServer answers it; the
 * accounts are invented: Alex has no cap and no code, Mia has a cap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class CodeRequestDrawnTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication() as Application
    private val server = WhosWatchingServer().apply { capped = setOf("mia") }

    /** Whether the screen is drawn: taken away after each test, so that no
     *  dialog of it stays in the window into the next one. */
    private var drawn by mutableStateOf(true)

    @After
    fun tearDown() {
        drawn = false
        compose.waitForIdle()
        server.shutdown()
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
                        Box(Modifier.fillMaxSize()) {
                            Navigator(AccountPickerScreen()) {
                                nav = it
                                CurrentScreen()
                            }
                            ToastHost(c.toasts)
                        }
                    }
                }
            }
        }
        // Who's watching asks the server as each account as it opens.
        compose.waitUntil(30_000) { server.meAsked.containsAll(listOf("alex", "mia")) }
        compose.waitUntil(30_000) { c.kept("mia").capped == true }
    }

    private val inDialog = hasAnyAncestor(isDialog())

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun AppContainer.kept(id: String) = accountStore.snapshotBlocking().accounts.first { it.id == id }

    private val request = "Mia's account on this phone has an age limit. Without a code on your account, anyone using this phone can switch to it."

    private fun chooseAlex() = compose.onNode(hasText("Alex") and hasClickAction() and !inDialog).performClick()

    @Test
    fun change3_C17_anAccountWithoutCapOrCodeBesideACappedOneIsAskedOnceBeforeHome() {
        val c = server.phone(app, "mia", "alex")
        whosWatching(c)
        chooseAlex()

        compose.waitUntil(30_000) { shown(request) }
        // Alex is open, home not yet: the request comes before it.
        assertEquals("alex", c.accountStore.snapshotBlocking().activeAccount?.id)
        assertTrue(nav.lastItem is AccountPickerScreen)
        assertTrue(shown(NOT_NOW))
        // Asked once, whatever the answer.
        assertTrue(c.kept("alex").askedForCode)

        compose.onNode(hasText(NOT_NOW) and hasClickAction() and inDialog).performClick()
        compose.waitUntil(30_000) { nav.lastItem is MainShellScreen }
        assertTrue(server.lockRequests.isEmpty())
        assertNull(runBlocking { askOnceForCode(c, "alex") })
    }

    @Test
    fun change3_C17_setACodeOpensTheDialogForANewCodeThenHome() {
        val c = server.phone(app, "mia", "alex")
        whosWatching(c)
        chooseAlex()
        compose.waitUntil(30_000) { shown(request) }
        compose.onNode(hasText(SET_A_CODE) and hasClickAction() and inDialog).performClick()

        // The dialog of section 16.5.7 for a new code.
        compose.waitUntil(30_000) { shown(NEW_CODE_AGAIN) }
        val fields = compose.onAllNodes(hasSetTextAction() and inDialog)
        fields[0].performTextInput("482913")
        fields[1].performTextInput("482913")
        compose.onNode(hasText(SET_CODE) and hasClickAction() and inDialog).performClick()

        compose.waitUntil(30_000) { shown("Code set") }
        compose.waitUntil(30_000) { nav.lastItem is MainShellScreen }
        assertEquals("alex", server.lockRequests.single().first)
        assertEquals(true, c.kept("alex").lockSet)
    }

    @Test
    fun change3_C17_theCappedAccountItselfIsNotAsked() {
        val c = server.phone(app, "alex", "mia")
        whosWatching(c)
        compose.onNode(hasText("Mia") and hasClickAction() and !inDialog).performClick()
        compose.waitUntil(30_000) { nav.lastItem is MainShellScreen }
        assertTrue(!shown(request))
        assertTrue(!c.kept("mia").askedForCode)
    }
}
