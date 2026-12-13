package cloud.nalet.chino.mobile.ui.shell

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.Navigator
import cloud.nalet.chino.mobile.AppConfig
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.PlatformServerConfigStoreFactory
import cloud.nalet.chino.mobile.data.PlatformSettingsStoreFactory
import cloud.nalet.chino.mobile.data.ServerConfig
import cloud.nalet.chino.mobile.data.auth.Account
import cloud.nalet.chino.mobile.data.auth.LocalSignInLauncher
import cloud.nalet.chino.mobile.data.auth.PlatformAccountStoreFactory
import cloud.nalet.chino.mobile.data.auth.PlatformTokenStoreFactory
import cloud.nalet.chino.mobile.data.auth.SignInLauncher
import cloud.nalet.chino.mobile.data.auth.SignInResult
import cloud.nalet.chino.mobile.ui.notices.NoticesScreen
import cloud.nalet.chino.mobile.ui.player.AutoCloseGuard
import cloud.nalet.chino.mobile.ui.player.LocalAutoCloseGuard
import cloud.nalet.chino.mobile.ui.theme.ChinoTheme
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
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * At twice the font size, the phone's largest (issue #29; the
 * specification, chino, section 2.6.3): the search field's words show whole,
 * upright and sideways, the bar growing with them; the notices' heading is
 * never broken inside its word, "Mark All Read" going under it where the two
 * don't fit side by side. Measured with the platform's own text layout, on
 * a window of a phone's size. The bell's count is BellCountTextSizeTest's.
 *
 * The shell is drawn whole against a server stood up in the test, which
 * answers a search with an invented title and two notices.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", fontScale = 2f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargestTextTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication() as Application

    private val notice = """{"id":"n1","addon":"sample","addonTitle":"Sample addon","addonIcon":"puzzle","title":"Kept","body":"","link":"","itemId":"","createdAt":"2026-12-10T22:56:08Z","readAt":null}"""

    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/config" -> json("""{"product":"chino","features":{}}""")
                    path.startsWith("/api/v1/search") ->
                        json("""{"product":"chino","items":[{"id":"s1","type":"movie","title":"Lantern Field","year":2011,"match":"prefix"}],"people":[],"source":"katalog"}""")
                    path == "/api/v1/notices" -> json("""{"notices":[$notice,${notice.replace("n1", "n2")}],"unread":2,"available":true}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        start()
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    @After
    fun tearDown() {
        web.shutdown()
    }

    private object NoSignIn : SignInLauncher {
        override suspend fun signIn(): SignInResult = SignInResult.Cancelled
    }

    private lateinit var nav: Navigator

    private fun shell() {
        runBlocking {
            PlatformServerConfigStoreFactory(app).create().save(
                ServerConfig(baseUrl = web.url("/api/").toString(), issuer = web.url("/auth").toString(), clientId = "chino"),
            )
        }
        val c = AppContainer(
            buildConfig = AppConfig(flavor = AppConfig.Flavor.PROD, apiBaseUrl = "", oidcIssuer = "", oidcClientId = "chino", displayName = "Chino"),
            accountStoreFactory = PlatformAccountStoreFactory(app),
            tokenStoreFactory = PlatformTokenStoreFactory(app),
            settingsStoreFactory = PlatformSettingsStoreFactory(app),
            serverConfigStoreFactory = PlatformServerConfigStoreFactory(app),
            deviceStaticContext = emptyMap(),
        )
        runBlocking {
            c.accountStore.snapshotBlocking().accounts.forEach { c.accountStore.remove(it.id) }
            c.accountStore.addOrUpdate(
                Account(id = "au", displayName = "Alex Urban", email = "alex.urban@example.com", accessToken = "access", refreshToken = null, expiresAtEpochMillis = Long.MAX_VALUE, lastUsedAt = 0),
                setActive = true,
            )
            c.notices.refresh()
        }
        compose.setContent {
            CompositionLocalProvider(
                LocalAppContainer provides c,
                LocalSignInLauncher provides NoSignIn,
                LocalShellTabs provides remember { ShellTabs() },
                LocalAutoCloseGuard provides remember { AutoCloseGuard() },
            ) {
                ChinoTheme {
                    Navigator(MainShellScreen()) {
                        nav = it
                        CurrentScreen()
                    }
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription(", user menu", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun layoutOf(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    private val searchIcon = hasContentDescription("search") and hasClickAction()

    /** The field's words, and its placeholder before them, whole: the
     *  field as high as their lines at least. */
    private fun fieldWhole() {
        val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode()
        val text = layoutOf(field)
        assertTrue(field.boundsInRoot.height >= text.size.height - 1, "the field ${field.boundsInRoot} holds its line ${text.size}")
        assertTrue(!text.didOverflowHeight, "\"${text.layoutInput.text}\" whole")
    }

    @Test
    fun issue29_uprightTheSearchFieldsWordsAreWhole() {
        shell()
        compose.onNode(searchIcon).performClick()
        compose.waitForIdle()
        fieldWhole()
        compose.onNode(hasSetTextAction()).performTextInput("lantern")
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Lantern Field"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        fieldWhole()
    }

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi")
    fun issue29_sidewaysTheSearchFieldsWordsAreWhole() {
        shell()
        compose.onNode(hasSetTextAction()).performTextInput("lantern")
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Lantern Field"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        fieldWhole()
    }

    /** Larger still, as an iPhone's largest accessibility sizes are: the
     *  wide bar grows with its field instead of cutting it. */
    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi", fontScale = 3f)
    fun issue29_sidewaysAtThriceTheTextSizeTheBarGrowsWithTheField() {
        shell()
        compose.onNode(hasSetTextAction()).performTextInput("lantern")
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Lantern Field"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        fieldWhole()
    }

    @Test
    fun issue29_theNoticesHeadingIsNeverBrokenInsideItsWord() {
        shell()
        compose.runOnIdle { nav.push(NoticesScreen()) }
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Mark All Read") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        val heading = compose.onNode(hasText("Notices"), useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(1, layoutOf(heading).lineCount, "\"Notices\" on one line")
        val action = compose.onNode(hasText("Mark All Read") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        assertTrue(action.right <= 360 * 2 + 0.5f, "Mark All Read within the screen: $action")
        // Where the two don't fit side by side, it goes under the heading.
        assertTrue(action.top >= heading.boundsInRoot.bottom - 0.5f || action.left >= heading.boundsInRoot.right, "$action beside or under ${heading.boundsInRoot}")
    }
}
