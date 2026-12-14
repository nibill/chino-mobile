package cloud.nalet.chino.mobile.ui.onboarding

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.Navigator
import cloud.nalet.chino.mobile.AppConfig
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.PlatformServerConfigStoreFactory
import cloud.nalet.chino.mobile.data.PlatformSettingsStoreFactory
import cloud.nalet.chino.mobile.data.ServerConfig
import cloud.nalet.chino.mobile.data.auth.LocalSignInLauncher
import cloud.nalet.chino.mobile.data.auth.PlatformAccountStoreFactory
import cloud.nalet.chino.mobile.data.auth.PlatformTokenStoreFactory
import cloud.nalet.chino.mobile.data.auth.SignInLauncher
import cloud.nalet.chino.mobile.data.auth.SignInResult
import cloud.nalet.chino.mobile.ui.auth.AuthScreen
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Before sign-in, as drawn on a phone held upright: connect to a server in
 * the words and parts of figure 3.2 (3.C1), and sign in in those of figure
 * 3.5 (3.C6).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp")
class StartWordsDrawnTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = RuntimeEnvironment.getApplication() as Application

    /** Holds the server's answers back until it is let go. */
    private val held = CountDownLatch(1)
    @Volatile private var holding = false

    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (holding) held.await(20, TimeUnit.SECONDS)
                // Something answers, but no chino server: the check ends there.
                return MockResponse().setHeader("Content-Type", "application/json").setBody("""{"product":"other"}""")
            }
        }
        start()
    }

    private val made = mutableListOf<AppContainer>()

    @After
    fun tearDown() {
        held.countDown()
        made.forEach { it.close() }
        web.shutdown()
    }

    private object NoSignIn : SignInLauncher {
        override suspend fun signIn(): SignInResult = SignInResult.Cancelled
    }

    private lateinit var nav: Navigator

    /** The phone with no account, [server] stored as the one connected
     *  (none: a newly installed app), on [first]. */
    private fun phone(first: Screen, server: String?) {
        runBlocking {
            val store = PlatformServerConfigStoreFactory(app).create()
            store.clear()
            if (server != null) store.save(ServerConfig(baseUrl = server, issuer = "$server/auth", clientId = "chino"))
        }
        val c = AppContainer(
            buildConfig = AppConfig(flavor = AppConfig.Flavor.PROD, apiBaseUrl = "", oidcIssuer = "", oidcClientId = "chino", displayName = "Chino"),
            accountStoreFactory = PlatformAccountStoreFactory(app),
            tokenStoreFactory = PlatformTokenStoreFactory(app),
            settingsStoreFactory = PlatformSettingsStoreFactory(app),
            serverConfigStoreFactory = PlatformServerConfigStoreFactory(app),
            deviceStaticContext = emptyMap(),
        ).also { made += it }
        compose.setContent {
            CompositionLocalProvider(LocalAppContainer provides c, LocalSignInLauncher provides NoSignIn) {
                Navigator(first) { n ->
                    nav = n
                    CurrentScreen()
                }
            }
        }
        compose.waitForIdle()
    }

    private fun count(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().size

    private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    private val busy = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "busy")

    private fun density() = app.resources.displayMetrics.density

    private fun width(matcher: SemanticsMatcher) = compose.onNode(matcher).fetchSemanticsNode().boundsInRoot.width

    @Test
    fun change3_C1_connectToAServerHasTheWordsAndPartsOfFigure3_2() {
        // A server connected to before on this phone, so recent is listed.
        runBlocking { PlatformServerConfigStoreFactory(app).create().addRecent("https://media.example.org") }
        phone(AddServerScreen(), server = null)
        assertEquals(1, count(hasText("connect to a server") and isHeading()))
        // No sentence under the heading.
        assertEquals(0, count(hasText("Enter the address of your Chino server.")))
        // The design system's field, labelled, with its hint, focused as the
        // screen opens.
        assertEquals(1, count(hasText("Server address")))
        assertEquals(1, count(hasText("The app adds https:// when you leave it out.")))
        val field = hasSetTextAction() and hasContentDescription("Server address")
        assertEquals(1, count(field and isFocused()))
        // connect, the primary button, across the width as the field is.
        assertEquals(1, count(hasText("connect") and button))
        // The column is the screen's width less 24 dp each side.
        val column = compose.onRoot().fetchSemanticsNode().boundsInRoot.width - 2 * 24 * density()
        assertTrue(abs(width(hasText("connect") and button) - column) < 1f, "connect across the width")
        // recent, headed in lowercase, a standard button a server.
        assertEquals(1, count(hasText("recent") and isHeading()))
        assertEquals(1, count(hasText("media.example.org") and button))
        // Not from settings: no cancel.
        assertEquals(0, count(hasText("cancel")))
        for (old in listOf("Connect to your server", "Connect", "Recent", "Cancel")) assertEquals(0, count(hasText(old)), old)
    }

    @Test
    fun change3_C1_fromSettingsItIsHeadedChangeServerWithCancelAQuietButton() {
        phone(AddServerScreen(changeServer = true), server = web.url("/api").toString())
        assertEquals(1, count(hasText("change server") and isHeading()))
        assertEquals(1, count(hasText("cancel") and button))
        assertEquals(0, count(hasText("Change server")))
    }

    @Test
    fun change3_C6_signInHasTheWordsAndPartsOfFigure3_5() {
        // A server that isn't there any more: sign in is offered at once.
        val gone = MockWebServer().apply { start() }
        val base = gone.url("/api").toString()
        gone.shutdown()
        phone(AuthScreen(), server = base)
        val host = base.substringAfter("://").substringBefore("/")
        compose.waitUntil(10_000) { count(hasText("sign in") and button) == 1 && count(busy) == 0 }
        assertEquals(1, count(hasText("sign in to $host") and isHeading()))
        assertEquals(1, count(hasText("The server's sign-in page opens in your browser.")))
        // change server, the quiet button, opens connect to a server.
        assertEquals(1, count(hasText("change server") and button))
        for (old in listOf("Chino", "Sign in", "Change server")) assertEquals(0, count(hasText(old)), old)
        assertEquals(0, count(hasText("Movies and series", substring = true)))
        compose.onNode(hasText("change server") and button).performClick()
        compose.waitForIdle()
        assertIs<AddServerScreen>(nav.lastItem)
    }

    @Test
    fun change3_C6_signInIsBusyWhileTheServerIsAskedAgainNeverASpinnerInItsPlace() {
        holding = true
        phone(AuthScreen(), server = web.url("/api").toString())
        // While the server is asked: sign in is there, busy.
        compose.waitUntil(10_000) { count(hasText("sign in") and button and busy) == 1 }
        assertEquals(1, count(hasText("change server") and button))
        // Its answer in: sign in no longer busy.
        held.countDown()
        compose.waitUntil(10_000) { count(hasText("sign in") and button) == 1 && count(busy) == 0 }
    }
}
