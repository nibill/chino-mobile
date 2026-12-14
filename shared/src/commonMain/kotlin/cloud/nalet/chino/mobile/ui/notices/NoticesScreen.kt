package cloud.nalet.chino.mobile.ui.notices

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cloud.nalet.chino.mobile.LocalAppContainer
import cloud.nalet.chino.mobile.currentTimeMillis
import cloud.nalet.chino.mobile.data.addons.AddonRoute
import cloud.nalet.chino.mobile.data.notices.Notice
import cloud.nalet.chino.mobile.data.notices.OPEN_PAGE
import cloud.nalet.chino.mobile.data.notices.MARK_ALL_READ
import cloud.nalet.chino.mobile.data.notices.NOTIFICATIONS
import cloud.nalet.chino.mobile.data.notices.NO_NOTIFICATIONS_YET
import cloud.nalet.chino.mobile.data.notices.OPEN_LINK
import cloud.nalet.chino.mobile.data.notices.OPEN_TITLE
import cloud.nalet.chino.mobile.data.notices.afterFrom
import cloud.nalet.chino.mobile.data.notices.ageText
import cloud.nalet.chino.mobile.data.notices.deleteLabel
import cloud.nalet.chino.mobile.data.notices.noticeTitleLabel
import cloud.nalet.chino.mobile.ui.addons.NothingYet
import cloud.nalet.chino.mobile.ui.components.QuietButton
import cloud.nalet.chino.mobile.ui.shell.BACK
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import cloud.nalet.chino.mobile.data.notices.fromText
import cloud.nalet.chino.mobile.data.notices.noticeItemId
import cloud.nalet.chino.mobile.data.notices.noticeLink
import cloud.nalet.chino.mobile.data.notices.noticePage
import cloud.nalet.chino.mobile.data.notices.noticeText
import cloud.nalet.chino.mobile.ui.addons.AddonPageScreen
import cloud.nalet.chino.mobile.ui.addons.contributionsView
import cloud.nalet.chino.mobile.ui.detail.DetailScreen
import cloud.nalet.chino.mobile.ui.theme.ChinoBorder2
import cloud.nalet.chino.mobile.ui.theme.ChinoCloudBlue
import cloud.nalet.chino.mobile.ui.theme.ChinoDim
import cloud.nalet.chino.mobile.ui.theme.ChinoFg
import cloud.nalet.chino.mobile.ui.theme.ChinoFg2
import cloud.nalet.chino.mobile.ui.theme.ChinoHeading
import cloud.nalet.chino.mobile.ui.theme.ChinoMuted
import cloud.nalet.chino.mobile.ui.theme.ChinoSurface
import cloud.nalet.chino.mobile.utcOffsetMillis
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.CheckCheck
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X
import kotlinx.coroutines.delay

/**
 * The person's notices, newest first — the list the top bar's bell opens.
 * Each says whom it is from (its addon's title) and when it came, then the
 * addon's title and text, as plain text with the text's line breaks kept.
 *
 * Opening a notice reads it and takes the person where it leads: the title
 * it is about to its detail page; else the page of its addon's it names, in
 * the app, while the person's list names it as a page for one thing (19.5.6,
 * "open page"); else its link — a page of this server, nothing else — to the
 * system browser. A notice with a title and a page or a link offers that as
 * well. One that names a page the list doesn't name only reads it, and never
 * falls back to its link. mark all read reads every one; X deletes one. Each
 * change shows at once and is sent
 * ([cloud.nalet.chino.mobile.data.notices.NoticesRepository]).
 *
 * Asked for again as it opens. While notices are not available it shows
 * nothing, not an error.
 */
class NoticesScreen : Screen {
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val nav = LocalNavigator.currentOrThrow
        val container = LocalAppContainer.current
        val uriHandler = LocalUriHandler.current
        val notices = container.notices
        val state by notices.state.collectAsState()
        val apiBaseUrl = container.config.apiBaseUrl
        LaunchedEffect(Unit) { notices.refresh() }
        // Ages move on while the list is open.
        val now by produceState(currentTimeMillis()) {
            while (true) {
                delay(30_000)
                value = currentTimeMillis()
            }
        }
        // No browser to open it in is no reason to fail.
        val openLink: (String) -> Unit = { href -> runCatching { uriHandler.openUri(href) } }
        val list = state.list
        // A notice's page is looked up in the person's list of the server
        // connected, as the account signed in has it.
        val pages = contributionsView().contributions

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            val outerPad = if (maxWidth >= 600.dp) 24.dp else 16.dp
            LazyColumn(
                contentPadding = PaddingValues(start = outerPad, end = outerPad, bottom = outerPad),
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
            ) {
                item {
                    NoticesHeader(
                        unread = list?.unread ?: 0,
                        onBack = { nav.pop() },
                        onReadAll = { notices.readAll() },
                    )
                }
                when {
                    list == null -> Unit
                    // The design system's empty state of the nothing-yet
                    // kind, and nothing under it (figure 15.8).
                    list.notices.isEmpty() -> item { NothingYet(NO_NOTIFICATIONS_YET) }
                    else -> itemsIndexed(list.notices, key = { _, it -> it.id }) { index, notice ->
                        val itemId = noticeItemId(notice)
                        val page = noticePage(notice, pages)
                        val href = noticeLink(notice, apiBaseUrl)
                        val openPage: (AddonRoute) -> Unit = { r -> nav.push(AddonPageScreen(r.addon, r.key, r.values)) }
                        Column(modifier = Modifier.fillMaxWidth().background(ChinoSurface)) {
                            if (index > 0) {
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(ChinoBorder2))
                            }
                            NoticeRow(
                                notice = notice,
                                now = now,
                                opensTitle = itemId != null,
                                opensPage = page != null,
                                opensLink = href != null,
                                onOpen = {
                                    notices.read(notice)
                                    when {
                                        itemId != null -> nav.push(DetailScreen(itemId))
                                        page != null -> openPage(page)
                                        href != null -> openLink(href)
                                    }
                                },
                                onOpenPage = {
                                    notices.read(notice)
                                    if (page != null) openPage(page)
                                },
                                onOpenLink = {
                                    notices.read(notice)
                                    if (href != null) openLink(href)
                                },
                                onDelete = { notices.delete(notice) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticesHeader(unread: Int, onBack: () -> Unit, onReadAll: () -> Unit) {
    HeadingAndAction(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 16.dp),
        gap = 12.dp,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RectangleShape)
                .background(cloud.nalet.chino.mobile.ui.theme.ChinoSurfaceHi)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Lucide.ArrowLeft,
                contentDescription = BACK,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
        // The web panel's h2, in the heading face; a page title's size here.
        Text(
            text = NOTIFICATIONS,
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            style = ChinoHeading,
        )
        // The design system's quiet button, while something is unread.
        if (unread > 0) QuietButton(label = MARK_ALL_READ, onClick = onReadAll)
    }
}

/**
 * The back button, the heading and its action, in one line where the heading
 * fits there whole; else the action goes under the heading, so that the
 * heading is never broken inside a word (#29). The heading takes the rest of
 * the line either way - or, where it doesn't fit beside the back button at
 * all, a line of its own under it, with the action under the heading.
 */
@Composable
private fun HeadingAndAction(modifier: Modifier, gap: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content = content, modifier = modifier) { measurables, constraints ->
        val space = gap.roundToPx()
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val back = measurables[0].measure(loose)
        val heading = measurables[1]
        val action = measurables.getOrNull(2)?.measure(loose)
        val headingRoom = width - back.width - space
        val headingWidth = heading.maxIntrinsicWidth(Int.MAX_VALUE)
        // At the largest text the heading may not fit beside the back button
        // whole: it takes a line of its own under it, the screen's width.
        if (headingWidth > headingRoom) {
            val placedHeading = heading.measure(loose.copy(maxWidth = width))
            val headingY = back.height
            val actionY = headingY + placedHeading.height
            return@Layout layout(width, actionY + (action?.height ?: 0)) {
                back.placeRelative(0, 0)
                placedHeading.placeRelative(0, headingY)
                action?.placeRelative(0, actionY)
            }
        }
        val besideAction = if (action == null) headingRoom else headingRoom - space - action.width
        val oneLine = action == null || headingWidth <= besideAction
        val placedHeading = heading.measure(loose.copy(maxWidth = (if (oneLine) besideAction else headingRoom).coerceAtLeast(0)))
        val firstLine = maxOf(back.height, placedHeading.height, if (oneLine) action?.height ?: 0 else 0)
        val height = if (oneLine || action == null) firstLine else firstLine + action.height
        layout(width, height) {
            back.placeRelative(0, (firstLine - back.height) / 2)
            val headingX = back.width + space
            placedHeading.placeRelative(headingX, (firstLine - placedHeading.height) / 2)
            if (action != null) {
                if (oneLine) action.placeRelative(width - action.width, (firstLine - action.height) / 2)
                else action.placeRelative(headingX, firstLine)
            }
        }
    }
}

/**
 * One notice. An unread one is marked on its leading edge in the accent, its
 * title brighter, as in the portal's panel. The text is the addon's, as text:
 * never markup, its line breaks kept ([noticeText]). The whole row opens it;
 * X deletes it without opening it.
 */
@Composable
internal fun NoticeRow(
    notice: Notice,
    now: Long,
    opensTitle: Boolean,
    opensPage: Boolean,
    opensLink: Boolean,
    onOpen: () -> Unit,
    onOpenPage: () -> Unit,
    onOpenLink: () -> Unit,
    onDelete: () -> Unit,
) {
    val unread = notice.readAt == null
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(if (unread) ChinoCloudBlue else Color.Transparent),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpen)
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = noticeText(fromText(notice)),
                    color = ChinoDim,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = afterFrom(ageText(notice.createdAt, now, ::utcOffsetMillis)),
                    color = ChinoDim,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            val title = noticeText(notice.title)
            Text(
                text = title,
                modifier = Modifier.semantics { contentDescription = noticeTitleLabel(title, unread) },
                color = if (unread) ChinoFg else ChinoFg2,
                fontSize = 15.sp,
                fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Medium,
            )
            val body = noticeText(notice.body)
            if (body.isNotBlank()) {
                Text(text = body, color = ChinoMuted, fontSize = 14.sp, lineHeight = 20.sp)
            }
            if (opensTitle || opensPage || opensLink) {
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (opensTitle) NoticeAction(label = OPEN_TITLE, onClick = onOpen)
                    if (opensPage) NoticeAction(label = OPEN_PAGE, onClick = onOpenPage)
                    if (opensLink) NoticeAction(label = OPEN_LINK, onClick = onOpenLink)
                }
            }
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RectangleShape)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Lucide.X,
                contentDescription = deleteLabel(noticeText(notice.title)),
                tint = ChinoMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun NoticeAction(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        color = ChinoCloudBlue,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RectangleShape).clickable(onClick = onClick).padding(vertical = 4.dp),
    )
}
