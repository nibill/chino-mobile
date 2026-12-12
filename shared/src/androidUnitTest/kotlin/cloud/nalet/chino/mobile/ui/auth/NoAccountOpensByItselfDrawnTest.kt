package cloud.nalet.chino.mobile.ui.auth

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.Navigator
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.auth.LocalSignInLauncher
import cloud.nalet.chino.mobile.data.auth.SignInLauncher
import cloud.nalet.chino.mobile.data.auth.SignInResult
import cloud.nalet.chino.mobile.ui.shell.MainShellScreen
import cloud.nalet.chino.mobile.ui.theme.ChinoTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * Change 3.C20 on who's watching, tapped as a person taps (the
 * specification, chino, section 3.5.5): who's watching opened over the
 * account that is open - from the account page's switch account - and that
 * account removed there leaves nobody open and no screen of it to go back
 * to; the next account on the phone does not open by itself. A tap on an
 * account opens it, through the one place where accounts open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class NoAccountOpensByItselfDrawnTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication() as Application
    private val server = WhosWatchingServer()

    @After
    fun tearDown() = server.shutdown()

    private object NoSignIn : SignInLauncher {
        override suspend fun signIn(): SignInResult = SignInResult.Cancelled
    }

    /** A screen of the account open: its account page, say. */
    private object AccountPage : Screen {
        override val key = "account page"

        @Composable
        override fun Content() = Text("the account page")
    }

    private lateinit var nav: Navigator

    /** Who's watching over the account page of [c]'s open account. */
    private fun whosWatchingOverTheAccount(c: AppContainer) {
        compose.setContent {
            CompositionLocalProvider(LocalAppContainer provides c, LocalSignInLauncher provides NoSignIn) {
                ChinoTheme {
                    Navigator(listOf(AccountPage, AccountPickerScreen())) {
                        nav = it
                        CurrentScreen()
                    }
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Alex")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun removeOf(name: String) = hasContentDescription("remove account") and hasAnyAncestor(hasText(name))

    @Test
    fun change3_C20_theOpenAccountRemovedOnWhosWatchingLeavesNobodyOpenAndNoWayBackIntoIt() {
        val c = server.phone(app, "alex", "mia")
        whosWatchingOverTheAccount(c)

        compose.onNode(removeOf("Alex")).performClick()
        compose.onNode(hasText("remove account") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

        compose.waitUntil(10_000) { nav.items.size == 1 && c.accountStore.snapshotBlocking().accounts.size == 1 }
        // Who's watching alone: the account page under it is gone.
        assertIs<AccountPickerScreen>(nav.lastItem)
        // Nobody open, not Mia, the next one.
        assertNull(c.accountStore.snapshotBlocking().activeAccount)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Mia")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun change3_C20_anotherAccountRemovedLeavesTheOpenOneAndItsPage() {
        val c = server.phone(app, "alex", "mia")
        whosWatchingOverTheAccount(c)

        compose.onNode(removeOf("Mia")).performClick()
        compose.onNode(hasText("remove account") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

        compose.waitUntil(10_000) { c.accountStore.snapshotBlocking().accounts.size == 1 }
        compose.waitForIdle()
        assertEquals(2, nav.items.size)
        assertEquals("alex", c.accountStore.snapshotBlocking().activeAccount?.id)
    }

    @Test
    fun change3_C20_aTapOnAnAccountOpensIt() {
        val c = server.phone(app, "alex", "mia")
        whosWatchingOverTheAccount(c)

        compose.onNode(hasText("Mia") and hasClickAction()).performClick()

        compose.waitUntil(10_000) { c.accountStore.snapshotBlocking().activeAccount?.id == "mia" && nav.lastItem is MainShellScreen }
        assertEquals(1, nav.items.size)
    }
}
