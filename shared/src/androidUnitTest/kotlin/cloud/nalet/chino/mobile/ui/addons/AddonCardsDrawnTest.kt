package cloud.nalet.chino.mobile.ui.addons

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import cloud.nalet.chino.mobile.AppConfig
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.AppContainer
import cloud.nalet.chino.mobile.data.PlatformServerConfigStoreFactory
import cloud.nalet.chino.mobile.data.PlatformSettingsStoreFactory
import cloud.nalet.chino.mobile.data.auth.PlatformAccountStoreFactory
import cloud.nalet.chino.mobile.data.auth.PlatformTokenStoreFactory
import org.robolectric.RuntimeEnvironment
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cloud.nalet.chino.mobile.data.addons.Badge
import cloud.nalet.chino.mobile.data.addons.Card
import cloud.nalet.chino.mobile.data.addons.CardRow
import cloud.nalet.chino.mobile.data.addons.Tone
import cloud.nalet.chino.mobile.data.model.Item
import cloud.nalet.chino.mobile.data.addons.searchPosterWidth
import cloud.nalet.chino.mobile.ui.search.SearchCard
import cloud.nalet.chino.mobile.ui.detail.SimilarCard
import cloud.nalet.chino.mobile.ui.components.CardPlace
import androidx.compose.foundation.layout.width
import cloud.nalet.chino.mobile.ui.theme.ChinoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * An addon's cards as drawn are one size (the specification, chino, 19.6;
 * change 19.C20): every card of a line, and of a page's rows together, ends
 * on one edge, with its title, its line and its badge level with the
 * others'; and a card without a badge is the library's card of its place,
 * as high and its words on the same lines: search's titles for a group in
 * search, more like this for a section on a title's page. The titles are
 * invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddonCardsDrawnTest {
    @get:Rule
    val compose = createComposeRule()

    private val asked = Badge("asked for", Tone.Blue)
    private fun card(title: String, line: String, badge: Badge? = null) = Card(title = title, line = line, picture = "", badge = badge, open = null)

    /** Each card's bounds, by its title. */
    private fun bounds(vararg titles: String): Map<String, Rect> = titles.associateWith { t ->
        compose.onNode(hasContentDescription(t, substring = true)).fetchSemanticsNode().boundsInRoot
    }

    private fun titleTop(title: String) =
        compose.onNode(hasText(title), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun change19_C20_aLineOfCardsWithAndWithoutALineAndABadgeEndsOnOneEdge() {
        val cards = listOf(card("Lanterns", "2010", asked), card("Harbour", "2011"), card("Quiet Hills", ""))
        compose.setContent { ChinoTheme { AddonCardLine(cards, 128.dp, origin = null, onOpen = null) } }
        val at = bounds("Lanterns", "Harbour", "Quiet Hills")
        val heights = at.values.map { it.height }.distinct()
        assertEquals(1, heights.size, "the cards' heights ${at.mapValues { it.value.height }}")
        assertEquals(1, at.values.map { it.bottom }.distinct().size, "one edge")
        assertEquals(1, listOf("Lanterns", "Harbour", "Quiet Hills").map(::titleTop).distinct().size, "the titles level")
    }

    @Test
    fun change19_C20_aPagesCardsKeepABadgesPlaceWhereItsOnlyBadgeIsInAnotherRow() {
        val rows = listOf(
            CardRow("new open films", listOf(card("Harbour", "2011"), card("Quiet Hills", ""))),
            CardRow("asked for", listOf(card("Lanterns", "2010", asked))),
        )
        compose.setContent { ChinoTheme { RowsTemplate(rows, 128.dp, origin = null, onOpen = null) } }
        val at = bounds("Harbour", "Quiet Hills", "Lanterns")
        assertEquals(1, at.values.map { it.height }.distinct().size, "the cards' heights ${at.mapValues { it.value.height }}")
    }

    private val film = Item(id = "m1", title = "Lighthouse", kind = "movie", year = 2012)

    /**
     * [library], the library's card of a place, and a line of the addon's
     * cards without a badge in [place], [width] wide, one under the other:
     * the addon's exactly as high as the library's, their titles and lines
     * on the same lines.
     */
    private fun theLibrarysCardOf(place: CardPlace, width: androidx.compose.ui.unit.Dp, library: @androidx.compose.runtime.Composable () -> Unit) {
        val cards = listOf(card("Harbour", "2011"), card("Quiet Hills", "2009"))
        val app = RuntimeEnvironment.getApplication() as Application
        val c = AppContainer(
            buildConfig = AppConfig(flavor = AppConfig.Flavor.PROD, apiBaseUrl = "", oidcIssuer = "", oidcClientId = "chino", displayName = "Chino"),
            accountStoreFactory = PlatformAccountStoreFactory(app),
            tokenStoreFactory = PlatformTokenStoreFactory(app),
            settingsStoreFactory = PlatformSettingsStoreFactory(app),
            serverConfigStoreFactory = PlatformServerConfigStoreFactory(app),
            deviceStaticContext = emptyMap(),
        )
        compose.setContent {
            CompositionLocalProvider(LocalAppContainer provides c) {
                ChinoTheme {
                    Column {
                        Row(Modifier.testTag("library")) { library() }
                        AddonCardLine(cards, width, origin = null, onOpen = null, place = place)
                    }
                }
            }
        }
        val lib = compose.onNodeWithTag("library").fetchSemanticsNode().boundsInRoot
        val libTitle = text("Lighthouse")
        val libLine = text("2012")
        for ((title, line) in listOf("Harbour" to "2011", "Quiet Hills" to "2009")) {
            val card = compose.onNode(hasContentDescription(title, substring = true)).fetchSemanticsNode().boundsInRoot
            assertEquals(lib.height, card.height, 0.5f, "$title as high as the library's")
            val t = text(title)
            val l = text(line)
            assertEquals(libTitle.top - lib.top, t.top - card.top, 0.5f, "$title's title on the library's title's line")
            assertEquals(libTitle.height, t.height, 0.5f, "$title's title as high as the library's")
            assertEquals(libLine.top - lib.top, l.top - card.top, 0.5f, "$title's line on the library's line")
            assertEquals(libLine.height, l.height, 0.5f, "$title's line as high as the library's")
        }
    }

    private fun text(words: String) = compose.onNode(hasText(words), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    @Test
    fun change19_C20_inSearchAGroupsCardIsTheLibrarysCardOfSearch() {
        // Search's width for a poster, where a group's cards stand under the
        // library's titles.
        val width = searchPosterWidth(328f).dp
        theLibrarysCardOf(CardPlace.Search, width) { Column(Modifier.width(width)) { SearchCard(film, "", "", onClick = {}) } }
    }

    @Test
    fun change19_C20_onATitlesPageASectionsCardIsTheCardOfMoreLikeThis() =
        theLibrarysCardOf(CardPlace.MoreLikeThis, 168.dp) { SimilarCard(film, "", "", onClick = {}) }
}
