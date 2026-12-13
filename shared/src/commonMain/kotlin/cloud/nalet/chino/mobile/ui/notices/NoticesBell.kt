package cloud.nalet.chino.mobile.ui.notices

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.data.notices.badgeText
import cloud.nalet.chino.mobile.data.notices.bellLabel
import cloud.nalet.chino.mobile.ui.theme.ChinoBg
import cloud.nalet.chino.mobile.ui.theme.ChinoOnFill
import cloud.nalet.chino.mobile.ui.theme.ChinoCloudBlue
import cloud.nalet.chino.mobile.ui.theme.ChinoMono
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.Lucide

/** The bell's cell, its glyph in the middle. */
private val CELL = 36.dp

/** The count's box at the usual text size: its least side, and where its
 *  lower left corner stands on the cell, 8 dp into the glyph's upper right
 *  corner. */
private val COUNT_BOX = 16.dp

/**
 * The bell in the top bar: the person's unread notices counted on it, as the
 * portal's bell counts them, and the list ([NoticesScreen]) a tap away. Only
 * while chino-api says notices are available: a server without portal-api
 * has no bell at all.
 */
@Composable
fun NoticesBell(onClick: () -> Unit, touch: androidx.compose.ui.unit.Dp = 36.dp) {
    val container = LocalAppContainer.current
    val state by container.notices.state.collectAsState()
    // Not while the server can't be reached: its notices can't be read, on
    // any screen.
    val reach by container.serverReach.state.collectAsState()
    if (reach == cloud.nalet.chino.mobile.data.downloads.Reach.Unreachable) return
    val list = state.list ?: return
    val badge = badgeText(list.unread)
    // The count grows with the text size, as every text does (2.6.3), and its
    // box with it, as the web's does. Its lower left corner stays where it is
    // at the usual size, on the glyph's upper right corner, so the box grows
    // away from the bell, never over more of it; the bell's own room grows
    // with it, so the count never reaches its neighbours.
    val scale = LocalDensity.current.fontScale
    Layout(
        modifier = Modifier.clickable(onClick = onClick),
        content = {
            Box(modifier = Modifier.size(CELL), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Lucide.Bell,
                    contentDescription = bellLabel(list.unread),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (badge.isNotEmpty()) {
                // The bell already says how many. The count is in mono, the
                // web's font-mono, on a line as high as the box (its
                // leading-4), so the box is square for one digit.
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = COUNT_BOX * scale, minHeight = COUNT_BOX * scale)
                        .background(ChinoCloudBlue)
                        .padding(horizontal = 3.dp * scale)
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = badge, color = ChinoOnFill, fontSize = 10.sp, lineHeight = COUNT_BOX.value.sp, fontWeight = FontWeight.Bold, maxLines = 1, style = ChinoMono)
                }
            }
        },
    ) { measurables, _ ->
        val free = Constraints()
        val cell = measurables[0].measure(free)
        val count = measurables.getOrNull(1)?.measure(free)
        val side = CELL.roundToPx()
        // The room is a one-digit count's at this text size whether or not a
        // count shows, so the bar doesn't move as a count comes or goes.
        val boxH = count?.height ?: (COUNT_BOX * scale).roundToPx()
        val boxW = count?.width ?: boxH
        // A wider count grows to the left of its square, as it does today.
        val countX = side - COUNT_BOX.roundToPx() - maxOf(0, boxW - boxH)
        val countY = COUNT_BOX.roundToPx() - boxH
        val right = maxOf(side, countX + boxW)
        val top = minOf(0, countY)
        val left = minOf(0, countX)
        val contentW = right - left
        val contentH = side - top
        // [touch] around the cell, as before: a phone's 48 dp.
        val margin = (touch - CELL).roundToPx().coerceAtLeast(0)
        val w = maxOf(touch.roundToPx(), contentW + margin)
        val h = maxOf(touch.roundToPx(), contentH + margin)
        val x = (w - contentW) / 2 - left
        val y = (h - contentH) / 2 - top
        layout(w, h) {
            cell.placeRelative(x, y)
            count?.placeRelative(x + countX, y + countY)
        }
    }
}
