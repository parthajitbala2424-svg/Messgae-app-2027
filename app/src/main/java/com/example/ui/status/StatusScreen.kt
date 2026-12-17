package com.example.ui.status

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.StatusStory
import com.example.model.UserProfile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.UserAvatar
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusScreen(
    currentUser: UserProfile,
    statuses: List<StatusStory>,
    onPostStatus: suspend (text: String, imageBase64: String, bgColorHex: Long) -> Unit,
    onMarkViewed: suspend (String) -> Unit,
    onDeleteStatus: suspend (String) -> Unit,
    compressImage: suspend (Uri) -> String?
) {
    val scope = rememberCoroutineScope()
    var showTextStatusDialog by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    val bgColors = listOf(0xFF008069L, 0xFF2AABEE, 0xFF5E5CE6, 0xFFD946EF, 0xFFEA580C)
    var selectedColorIndex by remember { mutableStateOf(0) }
    var activeStory by remember { mutableStateOf<StatusStory?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val base64 = compressImage(it)
                if (base64 != null) {
                    onPostStatus("", base64, 0xFF0B141A)
                }
            }
        }
    }

    val myStatuses = statuses.filter { it.userId == currentUser.uid }
    val othersStatuses = statuses.filter { it.userId != currentUser.uid }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ChatWaveMainHeader(
                title = "Updates & Status",
                subtitle = "${othersStatuses.size} active stories • 24h auto-expire",
                badgeText = "24H",
                actions = {
                    HeaderFrostedIconButton(
                        onClick = { showTextStatusDialog = true },
                        contentDescription = "New Text Status"
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Text Status")
                    }
                    HeaderFrostedIconButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        contentDescription = "New Photo Status"
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = "Photo Status")
                    }
                }
            )
        },
        floatingActionButton = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.End) {
                SmallFloatingActionButton(
                    onClick = { showTextStatusDialog = true },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.testTag("add_text_status_fab")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Text Status")
                }
                FloatingActionButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("add_photo_status_fab")
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = "Photo Status", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "My Status",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (myStatuses.isNotEmpty()) {
                                activeStory = myStatuses.first()
                            } else {
                                showTextStatusDialog = true
                            }
                        },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            UserAvatar(
                                name = currentUser.name,
                                photoUrl = currentUser.photoUrl,
                                size = 54.dp,
                                modifier = if (myStatuses.isNotEmpty()) {
                                    Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp)
                                } else Modifier
                            )
                            if (myStatuses.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (myStatuses.isEmpty()) "Add a status update" else "My Status (${myStatuses.size})",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (myStatuses.isEmpty()) "Share photos or text updates for 24h" else "Tap to view (${myStatuses.first().viewedBy.size - 1} views)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Recent Updates",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold
                )
            }

            if (othersStatuses.isEmpty()) {
                item {
                    Text(
                        text = "No recent updates from contacts yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            } else {
                items(othersStatuses, key = { it.id }) { story ->
                    val viewed = currentUser.uid in story.viewedBy
                    val ringColor = if (viewed) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary
                    val timeStr = story.createdAt?.toDate()?.let {
                        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(it)
                    } ?: "Just now"

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                activeStory = story
                                scope.launch { onMarkViewed(story.id) }
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .border(2.5.dp, ringColor, CircleShape)
                                .padding(3.dp)
                        ) {
                            UserAvatar(
                                name = story.userName,
                                photoUrl = story.userPhoto,
                                size = 50.dp
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(story.userName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (story.imageData.isNotBlank()) "📷 Photo • $timeStr" else "${story.text.take(36)} • $timeStr",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (showTextStatusDialog) {
        AlertDialog(
            onDismissRequest = { showTextStatusDialog = false },
            title = { Text("Post Text Status") },
            text = {
                Column {
                    OutlinedTextField(
                        value = statusText,
                        onValueChange = { statusText = it },
                        label = { Text("What's on your mind?") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 5
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        bgColors.forEachIndexed { idx, hex ->
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .then(
                                        if (idx == selectedColorIndex) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        else Modifier
                                    )
                                    .clickable { selectedColorIndex = idx }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (statusText.isNotBlank()) {
                            val txt = statusText
                            val color = bgColors[selectedColorIndex]
                            statusText = ""
                            showTextStatusDialog = false
                            scope.launch { onPostStatus(txt, "", color) }
                        }
                    },
                    enabled = statusText.isNotBlank()
                ) {
                    Text("Post")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTextStatusDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    activeStory?.let { story ->
        Dialog(
            onDismissRequest = { activeStory = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(story.bgColorHex))
            ) {
                if (story.imageData.isNotBlank()) {
                    val bytes = remember(story.imageData) { Base64.decode(story.imageData, Base64.DEFAULT) }
                    val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Status photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                if (story.text.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = story.text,
                            color = Color.White,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UserAvatar(name = story.userName, photoUrl = story.userPhoto, size = 40.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(story.userName, color = Color.White, fontWeight = FontWeight.Bold)
                        val timeStr = story.createdAt?.toDate()?.let {
                            SimpleDateFormat("hh:mm a", Locale.getDefault()).format(it)
                        } ?: ""
                        Text(timeStr, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                    }
                    if (story.userId == currentUser.uid) {
                        IconButton(onClick = {
                            scope.launch {
                                onDeleteStatus(story.id)
                                activeStory = null
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Status", tint = Color.White)
                        }
                    }
                    IconButton(onClick = { activeStory = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("${(story.viewedBy.size - 1).coerceAtLeast(0)} views", color = Color.White)
                }
            }
        }
    }
}
