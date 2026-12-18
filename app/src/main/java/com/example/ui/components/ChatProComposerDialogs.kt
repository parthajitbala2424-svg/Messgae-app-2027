package com.example.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ScheduledMessageItem
import com.example.util.CapturedLocation
import com.example.util.LocationTrackerHelper
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CreateTaskChecklistDialog(
    onSendTaskList: (title: String, items: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var item1 by remember { mutableStateOf("") }
    var item2 by remember { mutableStateOf("") }
    var item3 by remember { mutableStateOf("") }
    var item4 by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Shared Task List") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Checklist Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = item1, onValueChange = { item1 = it }, label = { Text("Task 1") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = item2, onValueChange = { item2 = it }, label = { Text("Task 2") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = item3, onValueChange = { item3 = it }, label = { Text("Task 3 (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = item4, onValueChange = { item4 = it }, label = { Text("Task 4 (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            val validItems = listOf(item1, item2, item3, item4).map { it.trim() }.filter { it.isNotBlank() }
            Button(
                enabled = validItems.isNotEmpty(),
                onClick = {
                    onSendTaskList(title.ifBlank { "Team Checklist" }, validItems)
                    onDismiss()
                }
            ) { Text("Send Checklist") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ScheduleMessageDialog(
    initialDraft: String,
    existingScheduled: List<ScheduledMessageItem>,
    onSchedule: (text: String, deliverAtMs: Long) -> Unit,
    onCancelScheduled: (String) -> Unit,
    onSendNowScheduled: (ScheduledMessageItem) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember { mutableStateOf(initialDraft) }
    val presets = listOf(
        "In 1 min" to 60_000L,
        "In 5 mins" to 300_000L,
        "In 15 mins" to 900_000L,
        "In 1 hour" to 3_600_000L,
        "In 6 hours" to 21_600_000L
    )
    var selectedDelayMs by remember { mutableLongStateOf(300_000L) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schedule Message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Message to send later") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Send After:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(presets) { (label, ms) ->
                        FilterChip(
                            selected = selectedDelayMs == ms,
                            onClick = { selectedDelayMs = ms },
                            label = { Text(label) }
                        )
                    }
                }
                val deliverAt = System.currentTimeMillis() + selectedDelayMs
                val formatted = SimpleDateFormat("hh:mm a, MMM d", Locale.getDefault()).format(Date(deliverAt))
                Text("Scheduled for: $formatted", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)

                if (existingScheduled.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Pending in this chat (${existingScheduled.size})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    LazyColumn(modifier = Modifier.heightIn(max = 150.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(existingScheduled, key = { it.id }) { item ->
                            val tStr = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(item.deliverAtMs))
                            Card(shape = RoundedCornerShape(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.text, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                                        Text("Due $tStr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { onSendNowScheduled(item) }) {
                                        Icon(Icons.Default.Send, contentDescription = "Send Now", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { onCancelScheduled(item.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = draft.isNotBlank(),
                onClick = {
                    onSchedule(draft, System.currentTimeMillis() + selectedDelayMs)
                    onDismiss()
                }
            ) { Text("Schedule") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareLocationSheet(
    onSendLocation: (lat: Double, lng: Double, label: String, liveMinutes: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasPerm by remember { mutableStateOf(LocationTrackerHelper.hasLocationPermission(context)) }
    var isFetching by remember { mutableStateOf(false) }
    var captured by remember { mutableStateOf<CapturedLocation?>(null) }
    var customLabel by remember { mutableStateOf("") }
    var statusError by remember { mutableStateOf<String?>(null) }
    var selectedLiveMinutes by remember { mutableIntStateOf(15) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasPerm = results.values.any { it } || LocationTrackerHelper.hasLocationPermission(context)
        if (!hasPerm) {
            statusError = "Location permission denied. Please grant access to share GPS pin."
        }
    }

    LaunchedEffect(hasPerm) {
        if (hasPerm && captured == null) {
            isFetching = true
            statusError = null
            val loc = LocationTrackerHelper.getCurrentLocation(context)
            captured = loc
            if (loc != null) {
                customLabel = loc.label
            } else {
                statusError = if (!LocationTrackerHelper.isLocationEnabled(context)) {
                    "Device GPS is turned off. Turn on Location and tap Refresh."
                } else {
                    "Unable to lock GPS signal right now. Tap Refresh to try again."
                }
            }
            isFetching = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Share Real-Time Location", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            if (!hasPerm) {
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Allow Foreground Location Access", fontWeight = FontWeight.Bold)
                        Text("ChatWave only reads your GPS location when you choose to share a pin or start live tracking.", style = MaterialTheme.typography.bodySmall)
                        Button(
                            onClick = {
                                permLauncher.launch(
                                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                                )
                            },
                            modifier = Modifier.height(48.dp)
                        ) { Text("Grant Location Access") }
                    }
                }
            } else {
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            if (isFetching) {
                                Text("Locking GPS & Network coordinates...", fontWeight = FontWeight.SemiBold)
                            } else if (captured != null) {
                                val loc = captured!!
                                Text(loc.label, fontWeight = FontWeight.Bold)
                                val accTxt = if (loc.accuracyMeters > 0f) " • ±${loc.accuracyMeters.toInt()}m" else ""
                                Text(
                                    "%.5f, %.5f%s".format(loc.latitude, loc.longitude, accTxt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Text(statusError ?: "GPS unavailable", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        IconButton(onClick = {
                            scope.launch {
                                isFetching = true
                                statusError = null
                                val loc = LocationTrackerHelper.getCurrentLocation(context)
                                captured = loc
                                if (loc != null) {
                                    customLabel = loc.label
                                } else {
                                    statusError = "GPS unavailable. Ensure device Location is enabled."
                                }
                                isFetching = false
                            }
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh GPS")
                        }
                    }
                }

                if (captured != null && !isFetching) {
                    OutlinedTextField(
                        value = customLabel,
                        onValueChange = { customLabel = it },
                        label = { Text("Place Name / Note (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text("Live Location Duration:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0 to "Static Pin", 15 to "Live 15m", 30 to "Live 30m", 60 to "Live 1h")) { (mins, label) ->
                        FilterChip(
                            selected = selectedLiveMinutes == mins,
                            onClick = { selectedLiveMinutes = mins },
                            label = { Text(label) }
                        )
                    }
                }

                Button(
                    enabled = captured != null && !isFetching,
                    onClick = {
                        captured?.let {
                            val finalLabel = customLabel.trim().ifBlank { it.label }
                            onSendLocation(it.latitude, it.longitude, finalLabel, selectedLiveMinutes)
                            onDismiss()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Default.LocationOn, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (selectedLiveMinutes > 0) "Share Live Location (${selectedLiveMinutes}m)"
                        else "Send Current Location Pin",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
