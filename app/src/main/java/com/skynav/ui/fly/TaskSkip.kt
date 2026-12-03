package com.skynav.ui.fly

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.service.FlightService
import com.skynav.ui.Sky
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Skipping a task turnpoint by hand (navigation only; the IGC is scored as flown and gets an LSKYTASK note):
 * hold the ▶ page arrow (◀ goes back one), or say "skip turnpoint" / "previous turnpoint".
 * No dialogs: a skip shows "⏭ name · Undo" for 8 s instead.
 */
object TaskSkip {
    /** The last skip, for the Undo pill: the point skipped (its name) and when. */
    data class Done(val name: String, val count: Int = 1, val atMs: Long = System.currentTimeMillis())
    val last = MutableStateFlow<Done?>(null)

    /** Skip the target [from] (on to [to], a point index; null = the next one). [name] = the point being skipped. */
    fun skip(ctx: Context, name: String, from: Int, to: Int? = null) {
        FlightService.send(ctx, FlightService.ACTION_TASK_SKIP) { putExtra(FlightService.EXTRA_TO, to ?: -1) }
        last.value = Done(name, ((to ?: (from + 1)) - from).coerceAtLeast(1))
    }

    /** Back one point (or [count], undoing a skip over several). */
    fun back(ctx: Context, count: Int = 1) {
        repeat(count) { FlightService.send(ctx, FlightService.ACTION_TASK_BACK) }
        last.value = null
    }
}

/** The Undo pill after a skip. */
@Composable
fun TaskSkipPills(d: com.skynav.core.FlightData, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val last by TaskSkip.last.collectAsState()
    LaunchedEffect(last) { if (last != null) { kotlinx.coroutines.delay(8000); TaskSkip.last.value = null } }
    val t = d.task
    val pill = Modifier.background(Color(0xCC000000), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 8.dp)
    val l = last
    if (l != null) Row(modifier.then(pill), verticalAlignment = Alignment.CenterVertically) {
        Text("⏭ ${l.name}", color = Color.White, fontSize = 15.sp)
        Spacer(Modifier.width(14.dp))
        Text("Undo", color = Sky.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { TaskSkip.back(ctx, l.count) })
    }
}
