package cloud.nalet.chino.mobile.ui.home

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import cloud.nalet.chino.mobile.AppConfig
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.PlatformServerConfigStoreFactory
import cloud.nalet.chino.mobile.data.PlatformSettingsStoreFactory
import cloud.nalet.chino.mobile.data.api.ContinueWatchingItem
import cloud.nalet.chino.mobile.data.auth.PlatformAccountStoreFactory
import cloud.nalet.chino.mobile.data.auth.PlatformTokenStoreFactory
import cloud.nalet.chino.mobile.data.model.Item
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Home's rows, as drawn: their names in the words of section 4.9, lowercase
 * in the monospace face (4.C10), and see all, lowercase, the last card of
 * recently added movies, recently added shows and top rated.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class HomeRowNamesDrawnTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = RuntimeEnvironment.getApplication() as Application

    private fun container() = AppContainer(
        buildConfig = AppConfig(flavor = AppConfig.Flavor.PROD, apiBaseUrl = "", oidcIssuer = "", oidcClientId = "chino", displayName = "Chino"),
        accountStoreFactory = PlatformAccountStoreFactory(app),
        tokenStoreFactory = PlatformTokenStoreFactory(app),
        settingsStoreFactory = PlatformSettingsStoreFactory(app),
        serverConfigStoreFactory = PlatformServerConfigStoreFactory(app),
        deviceStaticContext = emptyMap(),
    )

    private val film = Item(id = "m1", title = "Harbour Lights", kind = "movie")

    private val everyRow = HomeUiState.Ready(
        heroPool = listOf(film),
        continueWatching = listOf(ContinueWatchingItem(id = "m1", title = "Harbour Lights", positionSec = 103, durationSec = 5400, type = "movie")),
        nextUp = listOf(
            ContinueWatchingItem(
                id = "e2", title = "Low Tide", type = "episode", upNext = true,
                seriesTitle = "Quiet Water", seasonNumber = 1, episodeNumber = 2,
            ),
        ),
        recentMovies = listOf(Item(id = "r1", title = "Northern Coast", kind = "movie")),
        recentSeries = listOf(Item(id = "s1", title = "Quiet Water", kind = "series")),
        topRated = listOf(Item(id = "t1", title = "Long Shadows", kind = "movie")),
        baseUrl = "http://localhost",
        streamToken = "t",
        heroPlays = emptyMap(),
        offline = false,
        continueWatchingFailed = null,
    )

    private val opened = mutableListOf<String>()

    private fun home() {
        val c = container()
        compose.setContent {
            CompositionLocalProvider(LocalAppContainer provides c) {
                ReadyContent(
                    everyRow,
                    onItemSelected = {},
                    onPlayCard = { _, _ -> },
                    onPlayHero = { _, _ -> },
                    onTrailerHero = { _, _ -> },
                    onRemoveFromContinueWatching = {},
                    onToggleWatched = {},
                    onNavigateToSection = { opened += it },
                )
            }
        }
    }

    /** The face [node]'s text is laid out in. */
    private fun faceOf(node: SemanticsNode): FontFamily? {
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single().layoutInput.style.fontFamily
    }

    @Test
    fun change4_C10_theRowsNamesAreThoseOf4_9LowercaseInTheMonospaceFace() {
        home()
        for (name in listOf("continue watching", "next up", "recently added movies", "recently added shows", "top rated")) {
            compose.onNodeWithText(name, useUnmergedTree = true).performScrollTo()
            val node = compose.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode()
            // Drawn outside the app's theme, the heading face is the
            // platform's monospace.
            assertEquals(FontFamily.Monospace, faceOf(node), name)
        }
        for (old in listOf("Continue watching", "Next Up", "Recently added — Movies", "Recently added — Shows", "Top rated")) {
            assertEquals(0, compose.onAllNodes(hasText(old), useUnmergedTree = true).fetchSemanticsNodes().size, old)
        }
    }

    @Test
    fun change4_C10_seeAllIsLowercaseTheLastCardOfTheRowsThatHaveIt() {
        home()
        // Recently added movies, recently added shows and top rated.
        val seeAll = compose.onAllNodes(hasText("see all") and hasClickAction()).fetchSemanticsNodes()
        assertEquals(3, seeAll.size)
        assertEquals(0, compose.onAllNodes(hasText("See all"), useUnmergedTree = true).fetchSemanticsNodes().size)
        // After the row's cards: right of recently added movies' one card.
        compose.onNodeWithText("recently added movies", useUnmergedTree = true).performScrollTo()
        val card = compose.onAllNodes(hasText("Northern Coast", substring = true) and hasClickAction()).fetchSemanticsNodes().single()
        val tile = compose.onAllNodes(hasText("see all") and hasClickAction()).fetchSemanticsNodes().first()
        // Where each is placed, unclipped.
        val cardRight = card.positionInRoot.x + card.size.width
        val tileTop = tile.positionInRoot.y
        assertTrue(tile.positionInRoot.x >= cardRight, "see all after the card")
        assertTrue(tileTop < card.positionInRoot.y + card.size.height && tileTop + tile.size.height > card.positionInRoot.y, "in the card's row")
        compose.onAllNodes(hasText("see all") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(listOf("movies"), opened) }
    }
}
