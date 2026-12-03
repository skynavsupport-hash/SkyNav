package com.skynav.ui.settings

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.ui.Sky

/** A row that opens another screen (task files, offline maps, …), styled like a [Fold] header. */
@Composable
fun NavRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, summary: String = "", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Sky.panelSolid)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Sky.accent, modifier = Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Sky.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (summary.isNotBlank()) Text(summary, color = Sky.dim, fontSize = 12.sp, maxLines = 1)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Sky.dim)
    }
}

/**
 * A folded section: a header row (title + one-line summary of the current values); tap to open.
 * Used by Settings and Help so long lists stay short.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Fold(
    title: String, summary: String, open: Boolean, onToggle: () -> Unit,
    summaryColor: Color = Sky.dim,
    /** Scroll it into view when it opens (off where many open at once, as in a Help search). */
    scrollIntoView: Boolean = true,
    content: @Composable () -> Unit,
) {
    // opened (by a tap or from a search): scrolled into view once it has unfolded
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(open) { if (open && scrollIntoView) { kotlinx.coroutines.delay(350); runCatching { bring.bringIntoView() } } }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Sky.panelSolid)
            .bringIntoViewRequester(bring),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = if (open) Sky.accent else Sky.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (summary.isNotBlank() && !open) Text(summary, color = summaryColor, fontSize = 12.sp, maxLines = 1)
            }
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Sky.dim)
        }
        AnimatedVisibility(open) {
            Column(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { content() }
        }
    }
}
