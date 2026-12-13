package cloud.nalet.chino.mobile.ui.shell

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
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
 * The phone's bar held upright (the specification, chino, figure 2.8 and
 * section 2.4.1; figure 9.6 and section 9.4.1; change 2.C3): chino led by the
 * chevron, leading home; the search icon; the bell; the avatar. The bar and
 * the tabs 56 dp high, the avatar 28 dp, everything touched answering on
 * 48 dp. The search icon opens the field across the bar, with the focus and
 * the keyboard given in the press, and a back arrow, which - or the phone's
 * Back - closes the search: the page returns as it was, the focus back on
 * the icon. From 600 dp wide the bar is as before.
 *
 * The shell is drawn whole against a server stood up in the test, which
 * answers forty invented films, a search, and two notices.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneBarDrawnTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication() as Application

    private val films = (1..40).joinToString(",") { """{"id":"m$it","title":"Film $it","type":"movie","year":2012}""" }

    private val notice = """{"id":"n1","addon":"sample","addonTitle":"Sample addon","addonIcon":"puzzle","title":"Kept","body":"","link":"","itemId":"","createdAt":"2026-12-10T22:56:08Z","readAt":null}"""

    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/config" -> json("""{"product":"chino","features":{}}""")
                    path.startsWith("/api/v1/search") ->
                        json("""{"product":"chino","items":[{"id":"s1","type":"movie","title":"Lantern Field","year":2011,"match":"prefix"}],"people":[],"source":"katalog"}""")
                    path.startsWith("/api/v1/items?") -> json("""{"items":[$films],"total":40}""")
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

    /** The phone's keyboard, as the shell asks for it and sends it away. */
    private class Keyboard : SoftwareKeyboardController {
        var shown = 0
        var hidden = 0

        override fun show() {
            shown++
        }

        override fun hide() {
            hidden++
        }
    }

    private val keyboard = Keyboard()

    private lateinit var nav: Navigator

    private var room by mutableStateOf<DpSize?>(null)

    /** The shell; signed in unless [signedIn] is false, its state kept by
     *  [restoring] where given, as an activity's is across a restart. */
    private fun shell(signedIn: Boolean = true, restoring: StateRestorationTester? = null) {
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
            if (signedIn) {
                c.accountStore.addOrUpdate(
                    Account(id = "au", displayName = "Alex Urban", email = "alex.urban@example.com", accessToken = "access", refreshToken = null, expiresAtEpochMillis = Long.MAX_VALUE, lastUsedAt = 0),
                    setActive = true,
                )
            }
        }
        val content: @androidx.compose.runtime.Composable () -> Unit = {
            CompositionLocalProvider(
                LocalAppContainer provides c,
                LocalSignInLauncher provides NoSignIn,
                LocalShellTabs provides remember { ShellTabs() },
                LocalAutoCloseGuard provides remember { AutoCloseGuard() },
                LocalSoftwareKeyboardController provides keyboard,
            ) {
                ChinoTheme {
                    Box(Modifier.then(room?.let { Modifier.requiredSize(it) } ?: Modifier)) {
                        Navigator(MainShellScreen()) {
                            nav = it
                            CurrentScreen()
                        }
                    }
                    cloud.nalet.chino.mobile.ui.notices.NoticesPolling()
                }
            }
        }
        if (restoring != null) restoring.setContent(content) else compose.setContent(content)
        compose.waitUntil(10_000) { compose.onAllNodes(if (signedIn) avatar else searchIcon).fetchSemanticsNodes().isNotEmpty() }
    }

    /** The avatar's menu, its own window placed under the bar. */
    private fun menuPlaced(): Boolean {
        val popup = compose.onAllNodes(androidx.compose.ui.test.isPopup()).fetchSemanticsNodes().singleOrNull() ?: return false
        val view = (popup.root as androidx.compose.ui.platform.ViewRootForTest).view.rootView
        val at = view.layoutParams as? android.view.WindowManager.LayoutParams ?: return false
        return view.isLaidOut && view.width > 0 && at.y >= compose.onNode(avatar).fetchSemanticsNode().boundsInWindow.bottom
    }

    /** Settings opened as a finger does: the avatar tapped, and once its menu
     *  has its place, settings in it. */
    private fun settingsFromTheMenu() {
        compose.onNode(avatar).performClick()
        compose.waitUntil(5_000) { menuPlaced() }
        compose.onNode(androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isPopup()) and hasText("settings") and hasClickAction()).performClick()
        compose.waitForIdle()
    }

    private val settingsName = hasText(SETTINGS_TITLE) and androidx.compose.ui.test.isHeading()
    private val backArrow = hasContentDescription("back") and hasClickAction()
    private val account = hasContentDescription("Account") and hasClickAction()

    /** Movies, scrolled down to its 30th film. */
    private fun moviesScrolled() {
        tab("movies").performClick()
        compose.waitUntil(20_000) { shows("Film 1") }
        compose.onNode(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.CollectionInfo) and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText("Film 30"))
        compose.waitForIdle()
        assertTrue(!shows("Film 1"), "scrolled past the first film")
    }

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun tab(name: String) = compose.onNode(isTab and hasContentDescription(name))

    private val avatar = hasContentDescription(", user menu", substring = true) and hasClickAction()
    private val chino = hasText(PRODUCT_NAME) and hasClickAction()
    private val searchIcon = hasContentDescription("search") and hasClickAction()
    private val bell = hasContentDescription("Notices", substring = true) and hasClickAction()
    private val closeSearch = hasContentDescription("close search") and hasClickAction()
    private val field = hasSetTextAction()

    private fun shows(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun bounds(matcher: SemanticsMatcher) = compose.onNode(matcher).fetchSemanticsNode().boundsInRoot

    /** The activity's window, drawn. */
    private fun drawn(): Bitmap {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { root.draw(Canvas(picture)) }
        return picture
    }

    /** Where the app's content starts in the window, under the test's own
     *  title strip. */
    private fun contentTop(): Int = IntArray(2).also { compose.activity.findViewById<android.view.View>(android.R.id.content).getLocationInWindow(it) }[1]

    private fun near(a: Int, b: Int) = listOf(16, 8, 0).all { abs(((a shr it) and 0xFF) - ((b shr it) and 0xFF)) <= 6 }

    private val ruleColour = 0xFF1F2633.toInt()

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun openSearch() {
        compose.onNode(searchIcon).performClick()
        compose.waitForIdle()
    }

    @Test
    fun change2_C3_theBarHoldsChinoTheSearchIconTheBellAndTheAvatarEachOn48dp() {
        shell()
        compose.waitUntil(10_000) { compose.onAllNodes(bell).fetchSemanticsNodes().isNotEmpty() }
        val parts = listOf(chino, searchIcon, bell, avatar).map(::bounds)
        // In this order, left to right, in one line.
        assertEquals(parts.sortedBy { it.left }, parts)
        parts.zipWithNext { a, b -> assertTrue(a.right <= b.left + 0.5f, "$a before $b") }
        // Each touched on 48 dp at least.
        parts.forEach { assertTrue(it.width >= 48 * 2 - 0.5f && it.height >= 48 * 2 - 0.5f, "48 dp: $it") }
        // chino at the start, the avatar at the end.
        assertTrue(parts.first().left <= 16 * 2, "chino ${parts.first()}")
        assertTrue(bounds(isTab and hasContentDescription("home")).width > 0)
        assertTrue(720 - parts.last().right <= 4 * 2, "the avatar ${parts.last()}")
    }

    @Test
    fun change2_C3_theBarAndTheTabsAre56dpHighAndTheAvatar28() {
        shell()
        val picture = drawn()
        val top = contentTop()
        // The bar's rule: its last line, 56 dp under the top.
        val x = 2
        val firstRule = (top until picture.height).first { near(picture.getPixel(x, it), ruleColour) }
        assertEquals(top + 55 * 2, firstRule, "the bar's rule at its foot")
        // The tabs: their rule on top, 56 dp over the foot.
        val lastRule = (picture.height - 1 downTo top).first { near(picture.getPixel(x, it), ruleColour) }
        assertEquals(picture.height - 56 * 2 + 1, lastRule, "the tabs' rule")
        // The avatar: a square 28 dp wide, in the middle of its 48.
        val cell = bounds(avatar)
        val y = top + (cell.top + 4).toInt() + 10 * 2
        val background = picture.getPixel(x, y)
        val drawn = (cell.left.toInt() until cell.right.toInt()).filter { !near(picture.getPixel(it, y), background) }
        assertEquals(28 * 2, drawn.last() - drawn.first() + 1, "the avatar's width")
        assertEquals((cell.left + cell.right) / 2, (drawn.first() + drawn.last() + 1) / 2f, 1f)
    }

    @Test
    fun change2_C3_chinoLeadsHome() {
        shell()
        tab("movies").performClick()
        compose.waitForIdle()
        compose.onNode(chino).performClick()
        compose.waitForIdle()
        tab("home").assertIsSelected()
    }

    @Test
    fun change2_C3_theSearchIconOpensTheFieldAcrossTheBarWithTheFocusAndTheKeyboardInThePress() {
        shell()
        compose.onAllNodes(field).assertCountEquals(0)
        // The press, and nothing after it: the keyboard is asked for in the
        // press's own handler, not on a later frame.
        compose.mainClock.autoAdvance = false
        compose.onNode(searchIcon).performClick()
        assertEquals(1, keyboard.shown, "the keyboard asked for in the press")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        compose.onNode(field).assertIsFocused()
        assertTrue(shows(PHONE_PLACEHOLDER), "search…")
        // Across the whole bar, after the back arrow; chino, the icon, the
        // bell and the avatar gone.
        val arrow = bounds(closeSearch)
        val box = bounds(field)
        assertTrue(arrow.width >= 48 * 2 - 0.5f, "the arrow $arrow")
        // The words' box, after the magnifier inside the field.
        assertTrue(arrow.right <= box.left && box.left - arrow.right <= 48 * 2 && 720 - box.right <= 32 * 2 && box.width >= 220 * 2, "the field $box after $arrow")
        listOf(chino, searchIcon, avatar).forEach { compose.onAllNodes(it).assertCountEquals(0) }
        // The page under it stays: home, its tab current.
        tab("home").assertIsSelected()
    }

    @Test
    fun change2_C3_theBackArrowClosesTheSearchThePageAsItWasAndTheFocusOnTheIcon() {
        shell()
        tab("movies").performClick()
        compose.waitUntil(20_000) { shows("Film 1") }
        compose.onNode(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.CollectionInfo) and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText("Film 30"))
        compose.waitForIdle()
        openSearch()
        compose.onNode(field).performTextInput("lantern")
        compose.waitUntil(20_000) { shows("Lantern Field") }
        assertTrue(!shows("Film 30"), "the results in the page's place")
        val hiddenBefore = keyboard.hidden

        compose.onNode(closeSearch).performClick()
        compose.waitForIdle()

        // The bar back, the words gone, the keyboard sent away, the focus on
        // the search icon.
        compose.onAllNodes(field).assertCountEquals(0)
        compose.onAllNodes(closeSearch).assertCountEquals(0)
        compose.onNode(chino).assertExists()
        assertTrue(keyboard.hidden > hiddenBefore, "the keyboard goes")
        compose.onNode(searchIcon).assertIsFocused()
        // The page as it was: movies, scrolled where it was.
        tab("movies").assertIsSelected()
        assertTrue(!shows("Lantern Field"), "the results are gone")
        assertTrue(shows("Film 30"), "movies scrolled where they were")

        // Opened again, the field is empty.
        openSearch()
        assertEquals("", compose.onNode(field).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    @Test
    fun change2_C3_thePhonesBackClosesTheSearch() {
        shell()
        openSearch()
        compose.onNode(field).performTextInput("lantern")
        compose.waitUntil(20_000) { shows("Lantern Field") }

        back()

        assertEquals(1, nav.size)
        assertTrue(!compose.activity.isFinishing, "the app stays")
        compose.onAllNodes(field).assertCountEquals(0)
        compose.onNode(chino).assertExists()
        tab("home").assertIsSelected()
    }

    @Test
    fun change2_C3_aTabClosesTheOpenField() {
        shell()
        openSearch()
        tab("shows").performClick()
        compose.waitForIdle()
        compose.onAllNodes(field).assertCountEquals(0)
        compose.onNode(chino).assertExists()
        tab("shows").assertIsSelected()
    }

    @Test
    fun change2_C3_theAvatarsMenuOpensUnderTheBarItsRightEdgeOnTheAvatars() {
        shell()
        val cell = bounds(avatar)
        compose.onNode(avatar).performClick()
        compose.waitForIdle()
        val popup = compose.onNode(androidx.compose.ui.test.isPopup()).fetchSemanticsNode()
        val view = (popup.root as androidx.compose.ui.platform.ViewRootForTest).view.rootView
        val at = view.layoutParams as android.view.WindowManager.LayoutParams
        // The avatar drawn 28 dp in its 48: its right edge 10 dp inside.
        assertEquals(cell.right - 10 * 2, (at.x + view.width).toFloat(), 1f)
        // 4 dp under the bar, which ends 56 dp down.
        assertEquals((contentTop() + 56 * 2 + 4 * 2).toFloat(), at.y.toFloat(), 2f)
    }

    @Test
    @Config(fontScale = 2f)
    fun change2_C3_atTwiceTheTextSizeTheBarKeepsItsPartsSideBySide() {
        shell()
        compose.waitUntil(10_000) { compose.onAllNodes(bell).fetchSemanticsNodes().isNotEmpty() }
        // chino at 36 sp, and still the search icon, the bell and the avatar
        // beside it, in the screen's width, none over another.
        val parts = listOf(chino, searchIcon, bell, avatar).map(::bounds)
        parts.zipWithNext { a, b -> assertTrue(a.right <= b.left + 0.5f, "$a before $b") }
        assertTrue(parts.first().left >= 0 && parts.last().right <= 720, "$parts")
        val word = compose.onNode(hasText(PRODUCT_NAME), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(word.width >= 5 * 18 * 2 * 2 * 0.5f, "chino at twice its size: $word")
        openSearch()
        val box = bounds(field)
        assertTrue(box.height > 0 && box.width >= 200 * 2, "the field $box")
    }

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi")
    fun change2_C3_from600dpTheBarStaysAsItIs() {
        shell()
        compose.onNode(field).assertExists()
        compose.onAllNodes(chino).assertCountEquals(0)
        compose.onAllNodes(searchIcon).assertCountEquals(0)
        compose.onAllNodes(closeSearch).assertCountEquals(0)
    }

    @Test
    fun change2_C3_theBellOpensTheNotices() {
        shell()
        compose.waitUntil(10_000) { compose.onAllNodes(bell).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(bell).performClick()
        compose.waitForIdle()
        assertEquals(2, nav.size)
        assertTrue(nav.lastItem is cloud.nalet.chino.mobile.ui.notices.NoticesScreen, "the notices: ${nav.lastItem}")
    }

    @Test
    fun change2_C3_withTheFieldOpenATapWhereTheBellAndTheAvatarWereReachesNeither() {
        shell()
        compose.waitUntil(10_000) { compose.onAllNodes(bell).fetchSemanticsNodes().isNotEmpty() }
        val hidden = bounds(avatar)
        val under = listOf(bounds(bell).center, hidden.center)
        openSearch()
        // And at the avatar's right edge, past the field, where only the
        // hidden layer's guard stands between the finger and the avatar.
        val edge = androidx.compose.ui.geometry.Offset(hidden.right - 2 * 2, hidden.center.y)
        val fieldBox = compose.onNode(field).fetchSemanticsNode().boundsInRoot
        assertTrue(edge.x > fieldBox.right, "the tap $edge past the field $fieldBox")
        (under + edge).forEach { place ->
            compose.onRoot().performTouchInput { click(place) }
            compose.waitForIdle()
        }
        assertEquals(1, nav.size, "no notices opened")
        compose.onAllNodes(androidx.compose.ui.test.isPopup()).assertCountEquals(0)
        compose.onNode(field).assertExists()
        compose.onNode(closeSearch).assertExists()
    }

    @Test
    fun change2_C3_backAtHomeLeavesTheApp() {
        shell()
        tab("home").assertIsSelected()
        back()
        assertTrue(compose.activity.isFinishing, "Back at home leaves the app")
    }

    @Test
    fun change2_C3_settingsGoesBackToTheViewScrolledWhereItWas() {
        shell()
        moviesScrolled()
        settingsFromTheMenu()
        compose.onNode(settingsName).assertExists()

        compose.onNode(backArrow).performClick()
        compose.waitForIdle()

        tab("movies").assertIsSelected()
        assertTrue(shows("Film 30"), "movies scrolled where they were")
        assertTrue(!shows("Film 1"), "not back at the top")
    }

    @Test
    fun change2_C3_whereSettingsGoesBackToOutlivesARestart() {
        val restoring = StateRestorationTester(compose)
        shell(restoring = restoring)
        tab("watchlist").performClick()
        compose.waitForIdle()
        settingsFromTheMenu()
        compose.onNode(settingsName).assertExists()

        restoring.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        compose.onNode(settingsName).assertExists()
        compose.onNode(backArrow).performClick()
        compose.waitForIdle()
        tab("watchlist").assertIsSelected()
    }

    @Test
    fun change2_C3_whileTheAccountLoadsTheBarShowsTheAccountIcon() {
        shell(signedIn = false)
        compose.onAllNodes(avatar).assertCountEquals(0)
        // At the bar's end, after the search icon (and the bell, where the
        // notices are read), on 48 dp, as the avatar will be.
        val icon = bounds(account)
        val before = compose.onAllNodes(bell).fetchSemanticsNodes().singleOrNull()?.boundsInRoot ?: bounds(searchIcon)
        assertTrue(before.right <= icon.left + 0.5f, "after $before: $icon")
        assertEquals(48 * 2f, icon.width, 0.5f)
        assertEquals(48 * 2f, icon.height, 0.5f)
        assertTrue(720 - icon.right <= 4 * 2, "at the end: $icon")
    }
}
