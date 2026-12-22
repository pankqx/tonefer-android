package com.pankqx.tonefer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pankqx.tonefer.R
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ts
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Messenger-style scrolling: the chat opens at the newest message and stays there while photos
 * load and messages arrive, unless you scrolled up to read. Then [unread] counts what's new.
 */
class ChatFollow internal constructor(private val list: LazyListState) {
    var stick by mutableStateOf(true)
        internal set
    var unread by mutableIntStateOf(0)
        internal set
    internal var dragging = false

    /** Scrolls to the very end (past the top of a tall last item too). */
    suspend fun toBottom(animate: Boolean) {
        // Right after opening, the list may not be laid out yet: wait a moment for it.
        if (list.layoutInfo.totalItemsCount == 0)
            withTimeoutOrNull(1500) { snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > 0 } }
        val last = list.layoutInfo.totalItemsCount - 1
        if (last < 0) return
        if (animate) list.animateScrollToItem(last) else list.scrollToItem(last)
        list.scrollBy(1_000_000f)
        stick = true
        unread = 0
    }
}

/**
 * @param size how many rows the list has
 * @param lastIsMine the newest row was sent from this phone (always follow those)
 */
@Composable
fun rememberChatFollow(list: LazyListState, size: Int, lastIsMine: Boolean): ChatFollow {
    val f = remember(list) { ChatFollow(list) }
    var seen by remember { mutableIntStateOf(-1) }
    // Only your own finger lets go of the bottom; scrolling we do ourselves doesn't.
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect {
            when (it) {
                is DragInteraction.Start -> f.dragging = true
                is DragInteraction.Stop, is DragInteraction.Cancel -> f.dragging = false
            }
        }
    }
    LaunchedEffect(list) {
        snapshotFlow { list.canScrollForward }.collect { more ->
            if (!more) { f.stick = true; f.unread = 0 } else if (f.dragging) f.stick = false
        }
    }
    // A photo that finishes loading makes the last message taller: stay at the bottom.
    LaunchedEffect(list) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.let { it.index * 100_000 + it.size } }.collect {
            if (f.stick && !f.dragging && list.canScrollForward) list.scrollBy(1_000_000f)
        }
    }
    LaunchedEffect(size) {
        if (size <= 0) return@LaunchedEffect
        val added = if (seen < 0) 0 else size - seen
        val first = seen < 0
        seen = size
        when {
            first -> f.toBottom(false)
            added <= 0 -> Unit
            lastIsMine || f.stick -> f.toBottom(true)
            else -> f.unread += added
        }
    }
    return f
}

/** Round "jump to newest" button, with how many new messages are waiting. */
@Composable
fun BoxScope.JumpToLatest(follow: ChatFollow) {
    val tone = LocalTone.current
    val scope = rememberCoroutineScope()
    AnimatedVisibility(
        !follow.stick, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut(),
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp),
    ) {
        Box {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(tone.paper).border(1.dp, tone.line, CircleShape)
                    .clickableNoRipple { scope.launch { follow.toBottom(true) } },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_back), "Newest", tint = tone.ink, modifier = Modifier.size(18.dp).rotate(-90f))
            }
            if (follow.unread > 0) Text(
                if (follow.unread > 99) "99+" else "${follow.unread}",
                color = tone.accentInk, fontSize = ts(10.5f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp).clip(CircleShape).background(tone.accent)
                    .widthIn(min = 20.dp).padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
    }
}
