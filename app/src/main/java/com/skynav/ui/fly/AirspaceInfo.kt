package com.skynav.ui.fly

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.core.Airspace
import com.skynav.core.AirspaceInfo
import com.skynav.ui.Sky

/**
 * Tap on airspace on the map: every area over that point (the classes shown), lowest floor first, with what it is,
 * from what height to what height, and the source's notes (who controls it, when it's active, the radio). Flying
 * below an area's floor is outside it: the floors are what tell you where you can fly.
 */
@Composable
fun AirspaceInfoDialog(list: List<Airspace>, lat: Double, lon: Double, classes: Set<String>, onClose: () -> Unit) {
    val here = AirspaceInfo.at(list, lat, lon, classes)
    if (here.isEmpty()) { androidx.compose.runtime.LaunchedEffect(Unit) { onClose() }; return }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        title = { Text(if (here.size == 1) "Airspace here" else "${here.size} airspaces here") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                here.forEach { a ->
                    Text(a.name, color = Sky.text, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
                    Text(AirspaceInfo.text(a), color = Sky.text, fontSize = 14.sp)
                }
                Text("Below an area's floor you're outside it. Restricted areas and TRA/TSA are often active only at times: " +
                    "check NOTAMs and the day's airspace use plan.", color = Sky.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            }
        },
    )
}
