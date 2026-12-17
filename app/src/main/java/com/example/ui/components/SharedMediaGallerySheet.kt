package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.model.ChatMessage
import kotlinx.coroutines.launch

private val GALLERY_URL_REGEX = Regex("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedMediaGallerySheet(
    chatTitle: String,
    messages: List<ChatMessage>,
    playingAudioMsgId: String?,
    onPlayVoiceNote: (ChatMessage) -> Unit,
    onDownloadFile: suspend (ChatMessage) -> Unit,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Media, 1=Files, 2=Voice, 3=Links
    var zoomImageBase64 by remember { mutableStateOf<String?>(null) }

    val mediaMsgs = remember(messages) {
        messages.filter { !it.deleted && it.fileType == "image" && it.fileData.isNotBlank() }.reversed()
    }
    val docMsgs = remember(messages) {
        messages.filter { !it.deleted && (it.fileType == "document" || it.fileType == "video") && it.fileData.isNotBlank() }.reversed()
    }
    val voiceMsgs = remember(messages) {
        messages.filter { !it.deleted && it.fileType == "audio" && it.fileData.isNotBlank() }.reversed()
    }
    val linkEntries = remember(messages) {
        messages.filter { !it.deleted && it.text.isNotBlank() }.flatMap { msg ->
            GALLERY_URL_REGEX.findAll(msg.text).map { match ->
                Triple(match.value, msg.senderName, msg.text)
            }.toList()
        }.distinctBy { it.first }.reversed()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 600.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Shared Gallery • $chatTitle",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Photos (${mediaMsgs.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Files (${docMsgs.size})") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Voice (${voiceMsgs.size})") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Links (${linkEntries.size})") })
            }

            when (selectedTab) {
                0 -> {
                    if (mediaMsgs.isEmpty()) {
                        GalleryEmptyState(Icons.Default.Image, "No shared photos yet")
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(mediaMsgs, key = { it.id }) { msg ->
                                val bmp = remember(msg.fileData) {
                                    try {
                                        val bytes = Base64.decode(msg.fileData, Base64.DEFAULT)
                                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                    } catch (_: Exception) { null }
                                }
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Shared photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { zoomImageBase64 = msg.fileData }
                                    )
                                }
                            }
                        }
                    }
                }
                1 -> {
                    if (docMsgs.isEmpty()) {
                        GalleryEmptyState(Icons.Default.Description, "No shared files or clips yet")
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(docMsgs, key = { it.id }) { msg ->
                                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (msg.fileType == "video") Icons.Default.VideoFile else Icons.Default.InsertDriveFile,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(msg.fileName.ifBlank { if (msg.fileType == "video") "Video Clip" else "Document" }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${(msg.fileSize / 1024).coerceAtLeast(1)} KB • ${msg.senderName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(onClick = { scope.launch { onDownloadFile(msg) } }) {
                                            Icon(Icons.Default.Download, contentDescription = "Download File")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                2 -> {
                    if (voiceMsgs.isEmpty()) {
                        GalleryEmptyState(Icons.Default.Mic, "No voice messages yet")
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(voiceMsgs, key = { it.id }) { msg ->
                                val isPlaying = playingAudioMsgId == msg.id
                                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(onClick = { onPlayVoiceNote(msg) }) {
                                            Icon(
                                                if (isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                                                contentDescription = "Play Voice Note",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Voice Note • ${msg.senderName}", fontWeight = FontWeight.SemiBold)
                                            Text("${msg.audioDurationSec}s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (linkEntries.isEmpty()) {
                        GalleryEmptyState(Icons.Default.Link, "No web links shared yet")
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(linkEntries) { (url, sender, _) ->
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth().clickable { onOpenUrl(url) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(url, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.primary)
                                            Text("Shared by $sender", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Icon(Icons.Default.OpenInNew, contentDescription = "Open Link")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    zoomImageBase64?.let { b64 ->
        val bmp = remember(b64) {
            try {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Exception) { null }
        }
        if (bmp != null) {
            Dialog(onDismissRequest = { zoomImageBase64 = null }) {
                Card(shape = RoundedCornerShape(18.dp)) {
                    Box {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Zoomed photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)
                        )
                        IconButton(
                            onClick = { zoomImageBase64 = null },
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryEmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
