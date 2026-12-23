package com.pankqx.tonefer.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.pankqx.tonefer.R
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ts

/** Two-letter initials for a name. */
fun initials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return "?"
    val a = parts.first().first()
    val b = if (parts.size > 1) parts.last().first() else parts.first().getOrNull(1) ?: ' '
    return "$a$b".trim().uppercase()
}

/** A stable colour for a person, from the theme's three roles. */
@Composable
fun personColor(id: String): Pair<Color, Color> {
    val tone = LocalTone.current
    return when ((id.hashCode() and 0x7fffffff) % 3) {
        0 -> tone.accent to tone.accentInk
        1 -> tone.danger to tone.paper
        else -> tone.sun to Color(0xFF16261E)   // the yellow is light in both themes
    }
}

/** Square avatar with initials (or an icon) and an online dot. */
@Composable
fun Avatar(name: String, id: String, size: Int = 26, online: Boolean? = null, @DrawableRes icon: Int? = null) {
    val tone = LocalTone.current
    val (bg, fg) = if (icon != null) tone.accent to tone.accentInk else personColor(id)
    Box(Modifier.size(size.dp)) {
        Box(Modifier.size(size.dp).background(bg), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size((size * .58f).dp))
            else Text(initials(name), color = fg, fontSize = ts(size * .4f), fontWeight = FontWeight.SemiBold)
        }
        if (online != null) Box(
            Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp).size(9.dp)
                .background(tone.paper).padding(2.dp).background(if (online) tone.accent else tone.line)
        )
    }
}

/** One chip in the people strip. Bounces a little when chosen. */
@Composable
fun PersonChip(name: String, id: String, selected: Boolean, online: Boolean? = true, @DrawableRes icon: Int? = null, onClick: () -> Unit) {
    val tone = LocalTone.current
    val scale by animateFloatAsState(if (selected) 1.04f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "chip")
    Row(
        Modifier.scale(scale)
            .border(1.dp, if (selected) tone.accent else tone.line)
            .background(if (selected) tone.accentSoft else tone.paper)
            .clickableNoRipple(onClick)
            .padding(start = 5.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name, id, 24, online, icon)
        Spacer(Modifier.width(8.dp))
        Text(name, fontSize = ts(12.5f), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

/** Delete choices: for everyone (when allowed) or only on this phone. */
@Composable
fun DeleteDialog(title: String, canEveryone: Boolean, everyoneNote: String, onEveryone: () -> Unit, onMe: (() -> Unit)?, onDismiss: () -> Unit) {
    val tone = LocalTone.current
    Dialog(onDismissRequest = onDismiss) {
        RetroWindow("Delete", onClose = onDismiss) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 3)
            Spacer(Modifier.height(6.dp))
            Text(
                if (canEveryone) everyoneNote else "This removes it from this phone only. Others still have it.",
                color = tone.muted, fontSize = ts(12.5f),
            )
            Spacer(Modifier.height(16.dp))
            Column {
                if (canEveryone) {
                    RetroButton("Delete for everyone", danger = true, primary = true, icon = R.drawable.ic_trash, modifier = Modifier.fillMaxWidth(), onClick = onEveryone)
                    Spacer(Modifier.height(8.dp))
                }
                if (onMe != null) {
                    RetroButton("Delete for me", danger = true, modifier = Modifier.fillMaxWidth(), onClick = onMe)
                    Spacer(Modifier.height(8.dp))
                }
                RetroButton("Cancel", modifier = Modifier.fillMaxWidth(), onClick = onDismiss)
            }
        }
    }
}

/** A plain yes/no question with one button that does it. */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val tone = LocalTone.current
    Dialog(onDismissRequest = onDismiss) {
        RetroWindow(confirm, onClose = onDismiss) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 3)
            Spacer(Modifier.height(6.dp))
            Text(text, color = tone.muted, fontSize = ts(12.5f))
            Spacer(Modifier.height(16.dp))
            RetroButton(confirm, primary = true, modifier = Modifier.fillMaxWidth(), onClick = onConfirm)
            Spacer(Modifier.height(8.dp))
            RetroButton("Cancel", modifier = Modifier.fillMaxWidth(), onClick = onDismiss)
        }
    }
}
