package cloud.nalet.chino.mobile.ui.notices

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.Navigator
import cloud.nalet.chino.mobile.AppConfig
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.PlatformServerConfigStoreFactory
import cloud.nalet.chino.mobile.data.PlatformSettingsStoreFactory
import cloud.nalet.chino.mobile.data.ServerConfig
import cloud.nalet.chino.mobile.data.auth.Account
import cloud.nalet.chino.mobile.data.auth.PlatformAccountStoreFactory
import cloud.nalet.chino.mobile.data.auth.PlatformTokenStoreFactory
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The notifications' words (15.9, 15.C1) and their empty state (15.C2,
 * figure 15.8), drawn against a server stood up in the test that answers
 * as chino-api does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp")
class NotificationsWordsDrawnTest {
    @get:Rule
    @OptIn(ExperimentalTestApi::class)
    val compose = createComposeRule(StandardTestDispatcher())

    private val app = RuntimeEnvironment.getApplication() as Application

    @Volatile private var answer = notices()

    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path.orEmpty()) {
                "/api/config" -> json("""{"product":"chino"}""")
                "/api/v1/notices" -> json(answer)
                else -> MockResponse().setResponseCode(404)
            }
        }
        start()
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    @After
    fun tearDown() = web.shutdown()

    /** The phone, signed in to the test's server, on the notifications. */
    private fun notifications() {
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
                Account(
                    id = "anna", displayName = "Anna", email = "", accessToken = "tok-anna", refreshToken = "refresh-anna",
                    expiresAtEpochMillis = Long.MAX_VALUE, lastUsedAt = 0,
                ),
                setActive = true,
            )
        }
        compose.setContent {
            CompositionLocalProvider(LocalAppContainer provides c) {
                Navigator(NoticesScreen()) { CurrentScreen() }
                NoticesPolling()
            }
        }
    }

    private fun count(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().size

    private fun shows(text: String) = count(hasText(text)) > 0

    private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Test
    fun change15_C2_noneYetIsTheNothingYetEmptyStateWithNothingUnderIt() {
        answer = notices()
        notifications()
        compose.waitUntil(20_000) { shows(NO_NOTIFICATIONS_YET_WORDS) }
        // The empty state's heading, and no sentence under it.
        assertEquals(1, count(hasText(NO_NOTIFICATIONS_YET_WORDS) and isHeading()))
        assertTrue(shows("notifications"), "the screen's heading")
        assertTrue(!shows("Notices") && !shows("No notices"), "the old words")
        assertTrue(!shows("An addon you use can tell you something here."))
        // The back arrow, named as the app's others are.
        assertEquals(1, count(hasContentDescription("back") and hasClickAction()))
        assertEquals(0, count(hasContentDescription("Back")))
        // Nothing unread: no mark all read.
        assertEquals(0, count(hasText("mark all read")))
    }

    @Test
    fun change15_C1_aNotificationSaysItInTheWordsOf15_9() {
        answer = notices(notice("n1", "German subtitles for Sintel", itemId = "demo-sintel", link = "/i/demo-sintel"))
        notifications()
        compose.waitUntil(20_000) { shows("German subtitles for Sintel") }
        assertTrue(shows("notifications"), "the screen's heading")
        // mark all read, the design system's quiet button.
        assertEquals(1, count(hasText("mark all read") and button))
        assertEquals(1, count(hasText("open title") and hasClickAction()))
        assertEquals(1, count(hasText("open link") and hasClickAction()))
        // Whom from · how long ago.
        assertEquals(1, count(hasText(" · ", substring = true)))
        // For a screen reader: unread before its title, and delete's name.
        assertEquals(1, count(hasContentDescription("unread, German subtitles for Sintel")))
        assertEquals(1, count(hasContentDescription("delete notification: German subtitles for Sintel")))
        for (old in listOf("Notices", "Mark All Read", "Open Title", "Open Link")) assertEquals(0, count(hasText(old)), old)
        assertEquals(0, count(hasContentDescription("Delete Notice")))
    }

    private companion object {
        const val NO_NOTIFICATIONS_YET_WORDS = "no notifications yet"

        /** An unread notification of the sample addon, as chino-api
         *  passes it on. */
        fun notice(id: String, title: String, itemId: String, link: String): String =
            """{"id":"$id","addon":"sample","addonTitle":"subtitles","addonIcon":"puzzle","title":"$title",""" +
                """"body":"","link":"$link","itemId":"$itemId","createdAt":"2026-12-10T22:56:08Z","readAt":null}"""

        fun notices(vararg n: String) = """{"notices":[${n.joinToString(",")}],"unread":${n.size},"available":true}"""
    }
}
