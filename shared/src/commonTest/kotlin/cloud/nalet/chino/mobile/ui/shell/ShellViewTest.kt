package cloud.nalet.chino.mobile.ui.shell

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The tabs and the search (change 9.C11 of the specification, its section
 * 9.4.1): a tab closes the search and opens its view; while the results
 * show, no tab is the current one; × empties the field and keeps it open,
 * with the keyboard.
 */
class ShellViewTest {
    private val searching = ShellView(Section.Home, query = "lantern")

    @Test
    fun change9_C11_aTabClosesTheSearchAndOpensItsView() {
        val step = shellStep(searching, ShellInput.Tab(Section.Movies))

        assertEquals(ShellView(Section.Movies, query = ""), step.view)
        assertFalse(step.view.showsResults)
        assertEquals(Section.Movies, step.view.currentTab)
        assertEquals(Keyboard.Closes, step.keyboard)
    }

    @Test
    fun change9_C11_theTabThatWasOpenClosesTheSearchToo() {
        val step = shellStep(searching, ShellInput.Tab(Section.Home))

        assertEquals(ShellView(Section.Home, query = ""), step.view)
        assertEquals(Section.Home, step.view.currentTab)
        assertEquals(Keyboard.Closes, step.keyboard)
    }

    @Test
    fun change9_C11_everyTabClosesTheSearch() {
        for (tab in Section.entries) {
            val view = shellStep(searching, ShellInput.Tab(tab)).view
            assertEquals(ShellView(tab, query = ""), view)
            assertEquals(tab, view.currentTab)
        }
    }

    @Test
    fun change9_C11_whileTheResultsShowNoTabIsTheCurrentOne() {
        assertTrue(searching.showsResults)
        assertNull(searching.currentTab)

        // From the first letter, on whichever tab.
        for (tab in Section.entries) {
            val typed = shellStep(ShellView(tab, query = ""), ShellInput.Typed("l")).view
            assertTrue(typed.showsResults)
            assertNull(typed.currentTab)
        }
    }

    @Test
    fun change9_C11_withoutWordsTheOpenTabIsTheCurrentOne() {
        assertEquals(Section.Series, ShellView(Section.Series, query = "").currentTab)
        // Spaces alone are no words: the page stays, and so does its tab.
        val spaces = ShellView(Section.Series, query = "  ")
        assertFalse(spaces.showsResults)
        assertEquals(Section.Series, spaces.currentTab)
    }

    @Test
    fun change9_C11_theCrossEmptiesTheFieldAndKeepsItOpenWithTheKeyboard() {
        val step = shellStep(ShellView(Section.Watchlist, query = "lantern"), ShellInput.Clear)

        // The page comes back, on the tab as it was.
        assertEquals(ShellView(Section.Watchlist, query = "", searching = true), step.view)
        assertEquals(Section.Watchlist, step.view.currentTab)
        assertEquals(Keyboard.Opens, step.keyboard)
    }

    @Test
    fun change9_C11_typingChangesTheWordsAlone() {
        val step = shellStep(ShellView(Section.Movies, query = "lan"), ShellInput.Typed("lant"))

        assertEquals(ShellView(Section.Movies, query = "lant", searching = true), step.view)
        assertEquals(Keyboard.AsItIs, step.keyboard)
    }

    @Test
    fun change9_C11_theLastLetterDeletedGivesTheTabBack() {
        val step = shellStep(ShellView(Section.Movies, query = "l"), ShellInput.Typed(""))

        assertEquals(Section.Movies, step.view.currentTab)
        assertEquals(Keyboard.AsItIs, step.keyboard)
    }

    @Test
    fun change2_C3_settingsKeepsTheViewItWasOpenedFromAndBackOpensItAgain() {
        val settings = shellStep(ShellView(Section.Movies, query = ""), ShellInput.Tab(Section.Settings))
        assertEquals(ShellView(Section.Settings, query = "", returnTo = Section.Movies), settings.view)

        val back = shellStep(settings.view, ShellInput.Back)
        assertEquals(Section.Movies, back.view.section)
        assertEquals(Section.Movies, back.view.currentTab)
        assertEquals(Keyboard.AsItIs, back.keyboard)
    }

    @Test
    fun change2_C3_settingsOpenedAgainKeepsWhereItGoesBackTo() {
        val settings = shellStep(ShellView(Section.Watchlist, query = ""), ShellInput.Tab(Section.Settings)).view
        val again = shellStep(settings, ShellInput.Tab(Section.Settings)).view
        assertEquals(Section.Watchlist, shellStep(again, ShellInput.Back).view.section)
    }

    @Test
    fun change2_C3_settingsOpenedOverTheResultsClosesTheSearchAndGoesBackToTheTab() {
        val settings = shellStep(ShellView(Section.Series, query = "lantern"), ShellInput.Tab(Section.Settings))
        assertEquals("", settings.view.query)
        assertEquals(Keyboard.Closes, settings.keyboard)
        assertEquals(Section.Series, shellStep(settings.view, ShellInput.Back).view.section)
    }

    @Test
    fun change2_C3_backElsewhereChangesNothing() {
        val home = ShellView(Section.Home, query = "")
        assertEquals(home, shellStep(home, ShellInput.Back).view)
    }

    @Test
    fun change2_C3_theSearchIconOpensTheFieldWithTheKeyboardAndThePageStays() {
        val step = shellStep(ShellView(Section.Movies, query = ""), ShellInput.Search)
        assertTrue(step.view.fieldOpen)
        assertEquals(Keyboard.Opens, step.keyboard)
        // Until the first letter, the page and its tab stay.
        assertFalse(step.view.showsResults)
        assertEquals(Section.Movies, step.view.currentTab)
    }

    @Test
    fun change2_C3_theBackArrowClosesTheSearchThePageAsItWasAndTheFocusOnTheIcon() {
        val open = shellStep(ShellView(Section.Movies, query = ""), ShellInput.Search).view
        val typed = shellStep(open, ShellInput.Typed("lantern")).view
        val step = shellStep(typed, ShellInput.Back)
        assertEquals(ShellView(Section.Movies, query = ""), step.view)
        assertFalse(step.view.fieldOpen)
        assertEquals(Section.Movies, step.view.currentTab)
        assertEquals(Keyboard.ClosesToSearchIcon, step.keyboard)
    }

    @Test
    fun change2_C3_theCrossAndTheLastLetterKeepTheFieldOpen() {
        val open = shellStep(ShellView(Section.Home, query = ""), ShellInput.Search).view
        val typed = shellStep(open, ShellInput.Typed("l")).view
        assertTrue(shellStep(typed, ShellInput.Typed("")).view.fieldOpen)
        assertTrue(shellStep(typed, ShellInput.Clear).view.fieldOpen)
    }

    @Test
    fun change2_C3_aTabClosesTheOpenField() {
        val open = shellStep(ShellView(Section.Home, query = ""), ShellInput.Search).view
        val step = shellStep(open, ShellInput.Tab(Section.Watchlist))
        assertFalse(step.view.fieldOpen)
        assertEquals(Section.Watchlist, step.view.currentTab)
    }

    @Test
    fun change2_C3_inSettingsBackClosesTheSearchFirst() {
        val settings = shellStep(ShellView(Section.Series, query = ""), ShellInput.Tab(Section.Settings)).view
        val searching = shellStep(settings, ShellInput.Typed("l")).view
        val closed = shellStep(searching, ShellInput.Back).view
        assertEquals(Section.Settings, closed.section)
        assertEquals(Section.Series, shellStep(closed, ShellInput.Back).view.section)
    }

    @Test
    fun change2_C3_theDownloadsKeepTheViewTheyWereOpenedFromAndBackOpensItAgain() {
        val downloads = shellStep(ShellView(Section.Zap, query = ""), ShellInput.Tab(Section.Downloads))
        assertEquals(ShellView(Section.Downloads, query = "", returnTo = Section.Zap), downloads.view)
        assertEquals(Keyboard.Closes, downloads.keyboard)

        val back = shellStep(downloads.view, ShellInput.Back)
        assertEquals(Section.Zap, back.view.section)
        assertEquals(Section.Zap, back.view.currentTab)
    }

    @Test
    fun change2_C3_settingsOpenedFromTheDownloadsGoesBackToThemAndTheyToTheView() {
        val downloads = shellStep(ShellView(Section.Movies, query = ""), ShellInput.Tab(Section.Downloads)).view
        val settings = shellStep(downloads, ShellInput.Tab(Section.Settings)).view
        assertEquals(Section.Settings, settings.section)

        val first = shellStep(settings, ShellInput.Back).view
        assertEquals(Section.Downloads, first.section)
        val second = shellStep(first, ShellInput.Back).view
        assertEquals(Section.Movies, second.section)
    }

    @Test
    fun change2_C3_theDownloadsOpenedFromSettingsGoBackToSettingsAndSettingsToTheView() {
        val settings = shellStep(ShellView(Section.Watchlist, query = ""), ShellInput.Tab(Section.Settings)).view
        val downloads = shellStep(settings, ShellInput.Tab(Section.Downloads)).view

        val first = shellStep(downloads, ShellInput.Back).view
        assertEquals(Section.Settings, first.section)
        val second = shellStep(first, ShellInput.Back).view
        assertEquals(Section.Watchlist, second.section)
    }

    @Test
    fun change2_C3_theScreenUnderOpenedAgainIsAsBack() {
        val settings = shellStep(ShellView(Section.Movies, query = ""), ShellInput.Tab(Section.Settings)).view
        val downloads = shellStep(settings, ShellInput.Tab(Section.Downloads)).view
        // Settings from the menu over the downloads opened from settings:
        // settings as it was, and back from it to movies.
        val again = shellStep(downloads, ShellInput.Tab(Section.Settings)).view
        assertEquals(Section.Settings, again.section)
        assertEquals(Section.Movies, shellStep(again, ShellInput.Back).view.section)
    }

    @Test
    fun change10_C21_backToZapWithoutTheServerGoesHome() {
        val downloads = shellStep(ShellView(Section.Zap, query = ""), ShellInput.Tab(Section.Downloads)).view
        assertEquals(Section.Home, shellStep(downloads, ShellInput.Back, zapOffered = false).view.section)
        assertEquals(Section.Zap, shellStep(downloads, ShellInput.Back, zapOffered = true).view.section)
        // Through settings over them, too.
        val settings = shellStep(downloads, ShellInput.Tab(Section.Settings)).view
        val first = shellStep(settings, ShellInput.Back, zapOffered = false).view
        assertEquals(Section.Downloads, first.section)
        assertEquals(Section.Home, shellStep(first, ShellInput.Back, zapOffered = false).view.section)
    }

    @Test
    fun change2_C3_startedOnTheDownloadsBackOpensHome() {
        val start = ShellView(Section.Downloads, query = "")
        assertEquals(Section.Home, shellStep(start, ShellInput.Back).view.section)
    }

    @Test
    fun change2_C3_theMenuHasTheDownloadsWhereThePhoneKeepsThemAndTheServerOffersThem() {
        assertTrue(downloadsInTheMenu(phoneKeepsDownloads = true, serverOffers = true, onThePhone = 0))
    }

    @Test
    fun change2_C3_theMenuHasTheDownloadsBeforeTheServerSaidWhetherItOffersThem() {
        assertTrue(downloadsInTheMenu(phoneKeepsDownloads = true, serverOffers = null, onThePhone = 0))
    }

    @Test
    fun change2_C3_aServerWithoutDownloadsLeavesThemInTheMenuOnlyWhileSomethingIsOnThePhone() {
        assertFalse(downloadsInTheMenu(phoneKeepsDownloads = true, serverOffers = false, onThePhone = 0))
        assertTrue(downloadsInTheMenu(phoneKeepsDownloads = true, serverOffers = false, onThePhone = 1))
    }

    @Test
    fun change2_C3_aPlatformThatKeepsNoDownloadsHasNoneInTheMenu() {
        assertFalse(downloadsInTheMenu(phoneKeepsDownloads = false, serverOffers = true, onThePhone = 0))
        assertFalse(downloadsInTheMenu(phoneKeepsDownloads = false, serverOffers = null, onThePhone = 3))
    }
}
