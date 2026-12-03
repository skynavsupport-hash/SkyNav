package com.skynav.ui.task

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Image
import androidx.activity.compose.rememberLauncherForActivityResult
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skynav.SkyNavApp
import com.skynav.ui.Sky
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pick which saved task to fly (or none). The active one is ticked. */
@Composable
fun SelectTaskDialog(onDismiss: () -> Unit, onEditTasks: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val nav = (ctx.applicationContext as SkyNavApp).nav
    val saved by nav.saved.collectAsStateWithLifecycle()
    val active by nav.activeName.collectAsStateWithLifecycle()
    val task by nav.task.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // Scan the organiser's task QR code (SkyNav Task Builder / XCTrack) and fly it straight away
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult
        scope.launch {
            val msg = runCatching { nav.importTaskText(text).let { "Flying the scanned task: ${it.points.size} points" } }
                .getOrElse { "Not a task QR code: ${it.message}" }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            onDismiss()
        }
    }

    // …or read it from a picture (a screenshot of the QR sent on WhatsApp, a photo of the briefing board)
    val qrPicker = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val text = runCatching { QrImage.decode(ctx, uri) }.getOrNull()
            val msg = if (text == null) "No QR code found in that picture"
                else runCatching { nav.importTaskText(text).let { "Flying the task from the picture: ${it.points.size} points" } }
                    .getOrElse { "Not a task QR code: ${it.message}" }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            if (text != null) onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select task to fly") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                item {
                    Row(rowMod(false) {
                        scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setPrompt("Scan the task QR code").setBeepEnabled(false).setOrientationLocked(false))
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.QrCodeScanner, null, tint = Sky.accent, modifier = Modifier.padding(end = 10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Scan task QR code", color = Sky.text, fontWeight = FontWeight.SemiBold)
                            Text("From the organiser's Task Builder or XCTrack", color = Sky.dim, fontSize = 12.sp)
                        }
                    }
                }
                item {
                    Row(rowMod(false) {
                        qrPicker.launch(androidx.activity.result.PickVisualMediaRequest(
                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Image, null, tint = Sky.accent, modifier = Modifier.padding(end = 10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Upload QR image", color = Sky.text, fontWeight = FontWeight.SemiBold)
                            Text("A screenshot or photo of the task QR code", color = Sky.dim, fontSize = 12.sp)
                        }
                    }
                }
                item {
                    Row(rowMod(task == null || task?.points.isNullOrEmpty()) {
                        scope.launch { nav.clearActive() }; onDismiss()
                        Toast.makeText(ctx, "Free flight – no task", Toast.LENGTH_SHORT).show()
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("No task (free flight)", color = Sky.text, fontWeight = FontWeight.SemiBold)
                            Text("FAI assistant and the normal map only", color = Sky.dim, fontSize = 12.sp)
                        }
                        if (task == null || task?.points.isNullOrEmpty()) Icon(Icons.Filled.CheckCircle, null, tint = Sky.climb)
                    }
                }
                if (task != null && task!!.points.size >= 2 && active == null) item {
                    Row(rowMod(true) { onDismiss() }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Current task (not saved)", color = Sky.text, fontWeight = FontWeight.SemiBold)
                            Text("${task!!.points.size} points", color = Sky.dim, fontSize = 12.sp)
                        }
                        Icon(Icons.Filled.CheckCircle, null, tint = Sky.climb)
                    }
                }
                items(saved, key = { it.name }) { st ->
                    val isActive = st.name == active
                    Row(rowMod(isActive) {
                        scope.launch { nav.loadSaved(st.name) }; onDismiss()
                        Toast.makeText(ctx, "Flying \"${st.name}\"", Toast.LENGTH_SHORT).show()
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(st.name, color = Sky.text, fontWeight = FontWeight.SemiBold)
                            Text("${st.points} points · ${String.format(Locale.US, "%.1f", st.distanceKm)} km · " +
                                SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(st.modified)), color = Sky.dim, fontSize = 12.sp)
                        }
                        if (isActive) Icon(Icons.Filled.CheckCircle, null, tint = Sky.climb)
                    }
                }
                if (saved.isEmpty()) item {
                    Text("No saved tasks yet. Scan one above, or import or build one under Settings → Task, waypoints & airspace.",
                        color = Sky.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = onEditTasks?.let { { TextButton(onClick = { onDismiss(); it() }) { Text("Edit tasks") } } },
    )
}

private fun rowMod(active: Boolean, onClick: () -> Unit) =
    Modifier.fillMaxWidth().padding(vertical = 3.dp)
        .background(if (active) Sky.climb.copy(alpha = 0.12f) else Sky.panelSolid, RoundedCornerShape(10.dp))
        .clickable(onClick = onClick).padding(10.dp)
