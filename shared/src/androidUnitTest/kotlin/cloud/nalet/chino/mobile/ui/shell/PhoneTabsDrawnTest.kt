package cloud.nalet.chino.mobile.ui.shell

import android.app.Application
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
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
import cloud.nalet.chino.mobile.downloads.AndroidDownloadsPlatform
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
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The phone's tabs held upright (the specification, chino, figure 2.8 and
 * section 2.4.1; change 2.C3): home, movies, shows, watchlist and downloads,
 * four without downloads, each its icon alone and named in lowercase for a
 * screen reader, the current one blue with a blue bar on its top edge.
 * Settings has left them: the avatar's menu opens it, with a back arrow and
 * its name in place of the bar, the tabs staying with none of them current,
 * and the back arrow, the phone's Back or a tab leave it. Where the rail is,
 * settings is its gear, as before.
 *
 * The shell is drawn whole against a server stood up in the test, which
 * answers what the server offers and nothing else. The account is invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneTabsDrawnTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication() as Application

    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path == "/api/config") {
                    MockResponse().setHeader("Content-Type", "application/json").setBody("""{"product":"chino","features":{}}""")
                } else {
                    MockResponse().setResponseCode(404)
                }
        }
        start()
    }

    @After
    fun tearDown() {
        web.shutdown()
    }

    private object NoSignIn : SignInLauncher {
        override suspend fun signIn(): SignInResult = SignInResult.Cancelled
    }

    private lateinit var nav: Navigator

    /** The room the shell has, where a test turns the phone; the window's
     *  where null. */
    private var room by mutableStateOf<DpSize?>(null)

    /** The shell, on a phone that keeps downloads where [downloads]. */
    private fun shell(downloads: Boolean = false) {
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
            downloadsPlatform = if (downloads) AndroidDownloadsPlatform(app) else null,
        )
        runBlocking {
            c.accountStore.snapshotBlocking().accounts.forEach { c.accountStore.remove(it.id) }
            c.accountStore.addOrUpdate(
                Account(id = "anna", displayName = "Anna", email = "anna@example.com", accessToken = "access", refreshToken = null, expiresAtEpochMillis = Long.MAX_VALUE, lastUsedAt = 0),
                setActive = true,
            )
        }
        compose.setContent {
            CompositionLocalProvider(
                LocalAppContainer provides c,
                LocalSignInLauncher provides NoSignIn,
                LocalShellTabs provides remember { ShellTabs() },
                LocalAutoCloseGuard provides remember { AutoCloseGuard() },
            ) {
                ChinoTheme {
                    Box(Modifier.then(room?.let { Modifier.requiredSize(it) } ?: Modifier)) {
                        Navigator(MainShellScreen()) {
                            nav = it
                            CurrentScreen()
                        }
                    }
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodes(avatar).fetchSemanticsNodes().isNotEmpty() }
    }

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun tab(name: String) = compose.onNode(isTab and hasContentDescription(name))

    /** The tabs, left to right, as a screen reader names them. */
    private fun tabs(): List<String> = compose.onAllNodes(isTab).fetchSemanticsNodes()
        .sortedBy { it.boundsInRoot.left + it.boundsInRoot.top }
        .map { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "?" }

    private fun currentTabs() = compose.onAllNodes(isTab and isSelected()).fetchSemanticsNodes().size

    private val avatar = hasContentDescription(", user menu", substring = true) and hasClickAction()

    private val inMenu = hasAnyAncestor(isPopup())

    private fun shows(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Settings' bar: its name as a heading, and the back arrow. */
    private val settingsName = hasText(SETTINGS_TITLE) and isHeading()

    private val backArrow = hasContentDescription("back") and hasClickAction()

    /** The menu's own window, placed under the bar. */
    private fun menuPlaced(): Boolean {
        val popup = compose.onAllNodes(isPopup()).fetchSemanticsNodes().singleOrNull() ?: return false
        val view: View = (popup.root as ViewRootForTest).view.rootView
        val at = view.layoutParams as? WindowManager.LayoutParams ?: return false
        val avatarFoot = compose.onNode(avatar).fetchSemanticsNode().boundsInWindow.bottom
        return view.isLaidOut && view.width > 0 && at.y >= avatarFoot
    }

    /**
     * Opens settings as a finger does: a tap on the avatar, and once the menu
     * has its place under the bar, a tap on settings in it.
     */
    private fun settingsFromTheMenu() {
        compose.onNode(avatar).performClick()
        compose.waitUntil(5_000) { menuPlaced() }
        compose.onNode(inMenu and hasText("settings") and hasClickAction()).performClick()
        compose.waitForIdle()
    }

    /** The activity's window, drawn into a picture. */
    private fun drawn(): android.graphics.Bitmap {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val picture = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { root.draw(android.graphics.Canvas(picture)) }
        return picture
    }

    /** A part of [picture], from [left], [top] in the window. */
    private class Pixels(private val picture: android.graphics.Bitmap, private val left: Int, private val top: Int, val width: Int, val height: Int) {
        operator fun get(x: Int, y: Int): Int = picture.getPixel(left + x, top + y)
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun change2_C3_fiveTabsEachItsIconAloneNamedInLowercase() {
        shell(downloads = true)
        assertEquals(listOf("home", "movies", "shows", "watchlist", "downloads"), tabs())
        // Icons alone: no word drawn in any tab.
        compose.onAllNodes(hasAnyAncestor(isTab) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .assertCountEquals(0)
        // Each an equal share of the width.
        val widths = compose.onAllNodes(isTab).fetchSemanticsNodes().map { it.boundsInRoot.width }
        assertTrue(widths.all { abs(it - 72 * 2f) <= 1f }, "$widths")
    }

    @Test
    fun change2_C3_fourTabsWhereThePhoneKeepsNoDownloads() {
        shell(downloads = false)
        assertEquals(listOf("home", "movies", "shows", "watchlist"), tabs())
    }

    @Test
    fun change2_C3_theCurrentTabIsBlueWithABlueBarOnItsTopEdge() {
        shell()
        tab("movies").performClick()
        compose.waitForIdle()
        tab("movies").assertIsSelected()
        assertEquals(1, currentTabs())

        // The window as drawn: the tabs' pixels are read from it.
        val window = drawn()
        val blue = 0xFF58A6FF.toInt()
        fun isBlue(argb: Int) = listOf(16, 8, 0).all { abs(((argb shr it) and 0xFF) - ((blue shr it) and 0xFF)) <= 8 }
        for (name in listOf("home", "movies", "shows", "watchlist")) {
            val at = tab(name).fetchSemanticsNode().boundsInWindow
            val image = Pixels(window, at.left.toInt(), at.top.toInt(), at.width.toInt(), at.height.toInt())
            val current = name == "movies"
            // The top edge, 2 dp: blue across the whole tab where it is the
            // current one, nowhere else.
            for (y in 0 until 2 * 2) {
                val row = (0 until image.width).count { isBlue(image[it, y]) }
                if (current) assertEquals(image.width, row, "$name's top edge, row $y") else assertEquals(0, row, "$name's top edge, row $y")
            }
            // Under it, the icon: blue where it is the current one.
            var iconBlue = 0
            for (y in 3 * 2 until image.height) for (x in 0 until image.width) if (isBlue(image[x, y])) iconBlue++
            if (current) assertTrue(iconBlue > 20, "$name's icon is blue") else assertEquals(0, iconBlue, "$name's icon is not blue")
        }
    }

    @Test
    fun change2_C3_settingsHasLeftTheTabs() {
        shell(downloads = true)
        compose.onAllNodes(isTab and hasContentDescription("settings", ignoreCase = true)).assertCountEquals(0)
        compose.onAllNodes(isTab and hasContentDescription("zap", ignoreCase = true)).assertCountEquals(0)
    }

    @Test
    fun change2_C3_theMenusSettingsOpensWithABackArrowAndItsNameAndNoTabIsCurrent() {
        shell()
        tab("movies").performClick()
        compose.waitForIdle()

        settingsFromTheMenu()

        // Settings, in place of the bar: its name and the back arrow; no
        // search field, bell or avatar.
        compose.onNode(settingsName).assertExists()
        compose.onAllNodes(avatar).assertCountEquals(0)
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        val arrow = compose.onNode(backArrow).fetchSemanticsNode()
        assertEquals(Role.Button, arrow.config[SemanticsProperties.Role])
        assertTrue(arrow.boundsInRoot.width >= 48 * 2 - 1 && arrow.boundsInRoot.height >= 48 * 2 - 1, "the arrow ${arrow.boundsInRoot}")
        val name = compose.onNode(settingsName).fetchSemanticsNode().boundsInRoot
        assertTrue(arrow.boundsInRoot.right <= name.left, "the arrow ${arrow.boundsInRoot} before the name $name")
        // Settings' page, and the tabs stay, none of them current.
        assertTrue(shows("Auto-play next episode"), "settings' page")
        assertEquals(listOf("home", "movies", "shows", "watchlist"), tabs())
        assertEquals(0, currentTabs(), "no tab is current")
        assertEquals(1, nav.size, "in the frame")

        // The back arrow, tapped: movies again, and the bar.
        compose.onNode(backArrow).performClick()
        compose.waitForIdle()
        tab("movies").assertIsSelected()
        compose.onAllNodes(settingsName).assertCountEquals(0)
        compose.onAllNodes(avatar).assertCountEquals(1)
        assertTrue(!shows("Auto-play next episode"), "settings has gone")
    }

    @Test
    fun change2_C3_thePhonesBackLeavesSettingsForWhereItWasOpened() {
        shell()
        tab("watchlist").performClick()
        compose.waitForIdle()
        settingsFromTheMenu()
        compose.onNode(settingsName).assertExists()

        back()

        assertEquals(1, nav.size)
        assertTrue(!compose.activity.isFinishing, "the app stays")
        tab("watchlist").assertIsSelected()
        compose.onAllNodes(settingsName).assertCountEquals(0)
    }

    @Test
    fun change2_C3_aTabLeavesSettingsAndOpensItsView() {
        shell()
        settingsFromTheMenu()
        compose.onNode(settingsName).assertExists()

        tab("shows").performClick()
        compose.waitForIdle()

        tab("shows").assertIsSelected()
        compose.onAllNodes(settingsName).assertCountEquals(0)
        compose.onAllNodes(avatar).assertCountEquals(1)
    }

    @Test
    @Config(qualifiers = "w780dp-h780dp-xhdpi")
    fun change2_C3_turnedWithSettingsOpenItStaysOpen() {
        room = DpSize(360.dp, 780.dp)
        shell()
        tab("movies").performClick()
        compose.waitForIdle()
        settingsFromTheMenu()
        compose.onNode(settingsName).assertExists()

        // Sideways: the rail, its gear current, and the bar as before.
        room = DpSize(780.dp, 360.dp)
        compose.waitForIdle()
        compose.onNode(isTab and hasContentDescription(Section.Settings.label)).assertIsSelected()
        compose.onAllNodes(settingsName).assertCountEquals(0)
        assertTrue(shows("Auto-play next episode"), "settings' page")

        // Upright again: settings as it was, and back to movies.
        room = DpSize(360.dp, 780.dp)
        compose.waitForIdle()
        compose.onNode(settingsName).assertExists()
        assertEquals(0, currentTabs())
        compose.onNode(backArrow).performClick()
        compose.waitForIdle()
        tab("movies").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun change2_C3_whereTheRailIsTheMenusSettingsIsItsGear() {
        shell()
        settingsFromTheMenu()
        compose.onNode(isTab and hasContentDescription(Section.Settings.label)).assertIsSelected()
        compose.onAllNodes(settingsName).assertCountEquals(0)
        compose.onAllNodes(avatar).assertCountEquals(1)
        // The rail as before: its names, zap and the gear in it.
        assertEquals(listOf("Home", "Movies", "Shows", "Watchlist", "Zap", "Settings"), tabs())
        assertTrue(compose.onRoot().fetchSemanticsNode().boundsInRoot.width > 600 * 2)
    }
}
