package cloud.nalet.chino.mobile.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cloud.nalet.chino.mobile.ui.theme.ChinoHeading

/*
 * The words under a card's poster, as each place draws them. The library's
 * card of a place and an addon's card there take them from here, both, so an
 * addon's card is the library's card of its place (the specification,
 * chino, 19.6; change 19.C20) and the two can't drift apart.
 */

/** Where a card stands. */
enum class CardPlace {
    /** A row or a grid: home, movies and shows, an addon's page. */
    Row,

    /** Search's titles, and an addon's group under them. */
    Search,

    /** A title's page: more like this, and an addon's section after it. */
    MoreLikeThis,
}

/** A card's words: the room around them, the gap between the title and the
 *  line, their styles, and the least height of their block. */
@Immutable
data class CardWords(
    val padding: Dp,
    val gap: Dp,
    val title: TextStyle,
    val line: TextStyle,
    val minHeight: Dp = Dp.Unspecified,
)

/** The words of a card in [place]. */
@Composable
@ReadOnlyComposable
fun cardWords(place: CardPlace): CardWords {
    val heading = ChinoHeading.copy(fontWeight = FontWeight.Medium)
    val body = LocalTextStyle.current
    return when (place) {
        // 12 + 24 + 4 + 20 + 12 = 72 dp at the least, a line or none.
        CardPlace.Row -> CardWords(
            padding = 12.dp,
            gap = 4.dp,
            title = heading.copy(fontSize = 16.sp, lineHeight = 24.sp),
            line = body.copy(fontSize = 14.sp, lineHeight = 20.sp),
            minHeight = 72.dp,
        )
        CardPlace.Search -> CardWords(12.dp, 4.dp, heading.copy(fontSize = 14.sp), body.copy(fontSize = 12.sp))
        CardPlace.MoreLikeThis -> CardWords(8.dp, 4.dp, heading.copy(fontSize = 13.sp), body.copy(fontSize = 12.sp))
    }
}
