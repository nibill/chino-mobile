package cloud.nalet.chino.mobile.ui.notices

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import cloud.nalet.chino.mobile.ui.player.AutoCloseGuard
import cloud.nalet.chino.mobile.ui.player.LocalAutoCloseGuard
import cloud.nalet.chino.mobile.ui.shell.LocalShellTabs
import cloud.nalet.chino.mobile.ui.shell.MainShellScreen
import cloud.nalet.chino.mobile.ui.shell.ShellTabs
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
 * The bell's count follows the text size (the specification, chino, section
 * 2.6.3; issue #29), as the web's does: its letters and its box grow with it.
 * The box stays on the bell's upper right corner and grows away from the
 * bell, so the bell is still a bell; and it stays in the bell's own room,
 * clear of the search and the avatar beside it. At the usual size, twice it
 * and three times it, held upright (the phone's bar) and sideways (the wide
 * bar), read from the drawn window.
 *
 * The shell is drawn whole against a server stood up in the test, which
 * answers with two unread notices.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BellCountTextSizeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication() as Application

    private val notice = """{"id":"n1","addon":"sample","addonTitle":"Sample addon","addonIcon":"puzzle","title":"Kept","body":"","link":"","itemId":"","createdAt":"2026-12-10T22:56:08Z","readAt":null}"""

    /** Every notice read: the server counts none. */
    @Volatile private var allRead = false

    private lateinit var container: AppContainer

    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/config" -> json("""{"product":"chino","features":{}}""")
                    path == "/api/v1/notices" -> json(
                        if (allRead) {
                            """{"notices":[${notice.replace("null}", "\"2026-12-11T08:00:00Z\"}")}],"unread":0,"available":true}"""
                        } else {
                            """{"notices":[$notice,${notice.replace("n1", "n2")}],"unread":2,"available":true}"""
                        },
                    )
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

    private val bell = hasContentDescription("Notices", substring = true) and hasClickAction()
    private val avatar = hasContentDescription(", user menu", substring = true) and hasClickAction()
    private val count = hasText("2")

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
        container = c
        compose.setContent {
            CompositionLocalProvider(
                LocalAppContainer provides c,
                LocalSignInLauncher provides NoSignIn,
                LocalShellTabs provides remember { ShellTabs() },
                LocalAutoCloseGuard provides remember { AutoCloseGuard() },
            ) {
                ChinoTheme {
                    Navigator(MainShellScreen()) { CurrentScreen() }
                }
            }
        }
        compose.waitUntil(20_000) {
            compose.onAllNodes(avatar).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodes(count, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun bounds(matcher: SemanticsMatcher) = compose.onNode(matcher).fetchSemanticsNode().boundsInRoot

    /** The window drawn, from where the app's content starts. */
    private fun drawn(): Bitmap {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { root.draw(Canvas(picture)) }
        val top = IntArray(2).also { compose.activity.findViewById<android.view.View>(android.R.id.content).getLocationInWindow(it) }[1]
        return Bitmap.createBitmap(picture, 0, top, picture.width, picture.height - top)
    }

    private fun near(a: Int, b: Int) = listOf(16, 8, 0).all { abs(((a shr it) and 0xFF) - ((b shr it) and 0xFF)) <= 6 }

    private val blue = 0xFF58A6FF.toInt()

    /** The bell's glyph is white; nothing else white is in its room. */
    private fun white(p: Int) = listOf(16, 8, 0).all { ((p shr it) and 0xFF) >= 200 }

    /** The pixels inside [r] that [hit], as their bounding box and count. */
    private fun find(picture: Bitmap, r: Rect, hit: (Int) -> Boolean): Pair<Rect?, Int> {
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var rr = -1; var b = -1; var n = 0
        for (y in maxOf(0, r.top.toInt()) until minOf(picture.height, r.bottom.toInt())) {
            for (x in maxOf(0, r.left.toInt()) until minOf(picture.width, r.right.toInt())) {
                if (hit(picture.getPixel(x, y))) {
                    n++; l = minOf(l, x); t = minOf(t, y); rr = maxOf(rr, x + 1); b = maxOf(b, y + 1)
                }
            }
        }
        return (if (n == 0) null else Rect(l.toFloat(), t.toFloat(), rr.toFloat(), b.toFloat())) to n
    }

    private fun layoutOf(matcher: SemanticsMatcher): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    /** The checks at [scale] times the text size; [search] is what stands
     *  before the bell in the bar. */
    private fun theCountGrowsBesideTheBell(scale: Float, search: SemanticsMatcher) {
        shell()
        val px = 2f // xhdpi
        // Its letters 10 sp, so they follow the text size.
        val letters = with(layoutOf(count).layoutInput) { with(density) { style.fontSize.toPx() } }
        assertEquals(10 * scale * px, letters, 0.5f, "the count's letters")

        val room = bounds(bell)
        val before = bounds(search)
        val after = bounds(avatar)
        val picture = drawn()
        // The bar's strip from the search to the avatar, the bell's room and
        // what lies between it and them.
        val strip = Rect(before.right, minOf(room.top, before.top, after.top), after.left, maxOf(room.bottom, before.bottom, after.bottom))
        val (box, _) = find(picture, strip) { near(it, blue) }
        assertTrue(box != null, "the count's box is drawn")
        // Its box grows with it: 16 dp square at the usual size, for one digit.
        assertEquals(16 * scale * px, box.height, 2f, "the box's height: $box")
        assertEquals(box.height, box.width, 2f, "one digit's box square: $box")
        // In the bell's own room: nothing of it beyond.
        assertTrue(box.left >= room.left - 0.5f && box.right <= room.right + 0.5f && box.top >= room.top - 0.5f && box.bottom <= room.bottom + 0.5f, "the box $box in the bell's room $room")
        // Nothing of it over the search or the avatar.
        assertEquals(0, find(picture, before) { near(it, blue) }.second, "blue over the search $before")
        assertEquals(0, find(picture, after) { near(it, blue) }.second, "blue over the avatar $after")
        // The bell's room clear of its neighbours.
        assertTrue(before.right <= room.left + 0.5f && room.right <= after.left + 0.5f, "$before, the bell $room, $after side by side")
        // and none of them squeezed by it: the avatar as wide as it is high,
        // the bar in the window.
        assertTrue(abs(after.width - after.height) <= 1f && after.right <= compose.activity.window.decorView.width + 0.5f, "the avatar whole: $after")

        // The bell is still a bell: its glyph whole on the left and below,
        // the box on its upper right corner only, over a quarter of it at most.
        val (glyph, _) = find(picture, room) { white(it) }
        assertTrue(glyph != null, "the bell is drawn")
        assertTrue(abs(glyph.width - 20 * px) <= 6 * px && abs(glyph.height - 20 * px) <= 6 * px, "the glyph whole: $glyph")
        assertTrue(box.left >= glyph.center.x && box.bottom <= glyph.center.y + 0.5f, "the box $box on the upper right of the glyph $glyph")
        val (_, over) = find(picture, glyph) { near(it, blue) }
        assertTrue(over <= glyph.width * glyph.height / 4, "the box over $over of the glyph's ${glyph.width * glyph.height} pixels")
    }

    private val phoneSearch = hasContentDescription("search") and hasClickAction()
    private val wideSearch = hasSetTextAction()

    @Test
    fun issue29_uprightAtTheUsualSize() = theCountGrowsBesideTheBell(1f, phoneSearch)

    @Test
    @Config(fontScale = 2f)
    fun issue29_uprightAtTwiceTheTextSize() = theCountGrowsBesideTheBell(2f, phoneSearch)

    @Test
    @Config(fontScale = 3f)
    fun issue29_uprightAtThriceTheTextSize() = theCountGrowsBesideTheBell(3f, phoneSearch)

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi")
    fun issue29_sidewaysAtTheUsualSize() = theCountGrowsBesideTheBell(1f, wideSearch)

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi", fontScale = 2f)
    fun issue29_sidewaysAtTwiceTheTextSize() = theCountGrowsBesideTheBell(2f, wideSearch)

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi", fontScale = 3f)
    fun issue29_sidewaysAtThriceTheTextSize() = theCountGrowsBesideTheBell(3f, wideSearch)

    /** The bar as high, and its parts where they were, once the count
     *  goes: the page under it doesn't move. */
    private fun theBarStaysAsTheCountGoes(search: SemanticsMatcher) {
        shell()
        val withCount = listOf(bounds(bell), bounds(search), bounds(avatar))
        allRead = true
        runBlocking { container.notices.refresh() }
        compose.waitUntil(20_000) { compose.onAllNodes(count, useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        val without = listOf(bounds(bell), bounds(search), bounds(avatar))
        withCount.zip(without).forEach { (a, b) ->
            assertEquals(a.top, b.top, 0.5f, "$a then $b")
            assertEquals(a.bottom, b.bottom, 0.5f, "$a then $b")
        }
        assertEquals(withCount[0].width, without[0].width, 0.5f, "the bell's room")
    }

    @Test
    fun issue29_uprightTheBarStaysAsTheCountGoes() = theBarStaysAsTheCountGoes(phoneSearch)

    @Test
    @Config(fontScale = 2f)
    fun issue29_uprightAtTwiceTheTextSizeTheBarStaysAsTheCountGoes() = theBarStaysAsTheCountGoes(phoneSearch)

    @Test
    @Config(fontScale = 3f)
    fun issue29_uprightAtThriceTheTextSizeTheBarStaysAsTheCountGoes() = theBarStaysAsTheCountGoes(phoneSearch)

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi", fontScale = 2f)
    fun issue29_sidewaysAtTwiceTheTextSizeTheBarStaysAsTheCountGoes() = theBarStaysAsTheCountGoes(wideSearch)
}
