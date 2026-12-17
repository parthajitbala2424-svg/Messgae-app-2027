package com.example.ui.status

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.StatusStory
import com.example.model.UserProfile
import com.example.ui.components.ChatWaveMainHeader
import com.example.ui.components.HeaderFrostedIconButton
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalChatWaveColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusScreen(
    currentUser: UserProfile,
    allUsers: List<UserProfile> = emptyList(),
    statuses: List<StatusStory>,
    onPostStatus: suspend (text: String, imageBase64: String, bgColorHex: Long) -> Unit,
    onMarkViewed: suspend (String) -> Unit,
    onDeleteStatus: suspend (String) -> Unit,
    compressImage: suspend (Uri) -> String?
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val chatColors = LocalChatWaveColors.current

    var showTextStatusDialog by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var pendingPhotoBase64 by remember { mutableStateOf<String?>(null) }
    var pendingPhotoCaption by remember { mutableStateOf("") }
    var isPosting by remember { mutableStateOf(false) }

    val bgColors = listOf(0xFF008069L, 0xFF0284C7L, 0xFF6366F1L, 0xFFD946EFL, 0xFFEA580CL)
    var selectedColorIndex by remember { mutableIntStateOf(0) }

    // Story deck viewer: list of stories for a user + active index
    var activeStoryDeck by remember { mutableStateOf<Pair<List<StatusStory>, Int>?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                isPosting = true
                val base64 = compressImage(it)
                isPosting = false
                if (base64 != null) {
                    pendingPhotoCaption = ""
                    pendingPhotoBase64 = base64
                } else {
                    snackbarHostState.showSnackbar("Image is too large. Pick a smaller photo.")
                }
            }
        }
    }

    val myStatuses = remember(statuses, currentUser.uid) {
        statuses.filter { it.userId == currentUser.uid }
    }
    val groupedOthers = remember(statuses, currentUser.uid) {
        statuses.filter { it.userId != currentUser.uid }.groupBy { it.userId }.values.toList()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ChatWaveMainHeader(
                title = "Updates & Status",
                subtitle = "${groupedOthers.size} people active • 24h stories",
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
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.End,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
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
                    if (isPosting) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.PhotoCamera, contentDescription = "Photo Status", tint = MaterialTheme.colorScheme.onPrimary)
                    }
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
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
                                    activeStoryDeck = myStatuses to 0
                                } else {
                                    showTextStatusDialog = true
                                }
                            },
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                UserAvatar(
                                    name = currentUser.name,
                                    photoUrl = currentUser.photoUrl,
                                    size = 56.dp,
                                    modifier = if (myStatuses.isNotEmpty()) {
                                        Modifier.border(
                                            2.5.dp,
                                            Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd)),
                                            CircleShape
                                        ).padding(3.dp)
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
                                    text = if (myStatuses.isEmpty()) "Add a status update" else "My Status (${myStatuses.size} active)",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (myStatuses.isEmpty()) {
                                        "Share photos or styled notes for 24h"
                                    } else {
                                        val totalViews = (myStatuses.first().viewedBy.size - 1).coerceAtLeast(0)
                                        "Tap to view all • $totalViews views"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (myStatuses.isNotEmpty()) {
                                FilledTonalIconButton(onClick = { showTextStatusDialog = true }) {
                                    Icon(Icons.Default.Add, contentDescription = "Add another story")
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Recent Updates",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (groupedOthers.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.PhotoCamera,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                    modifier = Modifier.size(38.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No updates from contacts yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Stories from your friends will appear here for 24 hours.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(groupedOthers, key = { it.first().userId }) { userStories ->
                        val latest = userStories.first()
                        val livePhoto = allUsers.firstOrNull { it.uid == latest.userId }?.photoUrl?.takeIf { it.isNotBlank() } ?: latest.userPhoto
                        val allViewed = userStories.all { currentUser.uid in it.viewedBy }
                        val ringColor = if (allViewed) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary
                        val timeStr = latest.createdAt?.toDate()?.let {
                            SimpleDateFormat("hh:mm a", Locale.getDefault()).format(it)
                        } ?: "Just now"

                        Card(
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    activeStoryDeck = userStories to 0
                                    scope.launch { onMarkViewed(userStories.first().id) }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .border(2.5.dp, ringColor, CircleShape)
                                        .padding(3.dp)
                                ) {
                                    UserAvatar(
                                        name = latest.userName,
                                        photoUrl = livePhoto,
                                        size = 50.dp
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${latest.userName}${if (userStories.size > 1) " (${userStories.size})" else ""}",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (latest.imageData.isNotBlank()) "📷 Photo • $timeStr" else "${latest.text.take(36)} • $timeStr",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Photo Story Caption & Preview Dialog
    pendingPhotoBase64?.let { imgB64 ->
        AlertDialog(
            onDismissRequest = { if (!isPosting) pendingPhotoBase64 = null },
            title = { Text("Share Photo Story") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val bmp = remember(imgB64) {
                        try {
                            val bytes = Base64.decode(imgB64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        } catch (_: Exception) { null }
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Story preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                    OutlinedTextField(
                        value = pendingPhotoCaption,
                        onValueChange = { pendingPhotoCaption = it },
                        label = { Text("Add a caption (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isPosting,
                    onClick = {
                        val cap = pendingPhotoCaption
                        val data = imgB64
                        scope.launch {
                            isPosting = true
                            try {
                                onPostStatus(cap, data, 0xFF0B141A)
                                pendingPhotoBase64 = null
                                snackbarHostState.showSnackbar("Photo story posted!")
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar("Failed to post story: ${e.localizedMessage}")
                            } finally {
                                isPosting = false
                            }
                        }
                    }
                ) {
                    Text(if (isPosting) "Posting..." else "Post Story")
                }
            },
            dismissButton = {
                TextButton(enabled = !isPosting, onClick = { pendingPhotoBase64 = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showTextStatusDialog) {
        AlertDialog(
            onDismissRequest = { if (!isPosting) showTextStatusDialog = false },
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
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        bgColors.forEachIndexed { idx, hex ->
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { selectedColorIndex = idx },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .then(
                                            if (idx == selectedColorIndex) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            else Modifier
                                        )
                                )
                            }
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
                            scope.launch {
                                isPosting = true
                                try {
                                    onPostStatus(txt, "", color)
                                    statusText = ""
                                    showTextStatusDialog = false
                                    snackbarHostState.showSnackbar("Status posted!")
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Failed to post status: ${e.localizedMessage}")
                                } finally {
                                    isPosting = false
                                }
                            }
                        }
                    },
                    enabled = statusText.isNotBlank() && !isPosting
                ) {
                    Text(if (isPosting) "Posting..." else "Post")
                }
            },
            dismissButton = {
                TextButton(enabled = !isPosting, onClick = { showTextStatusDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Multi-Story Interactive Deck Viewer
    activeStoryDeck?.let { (stories, idx) ->
        val story = stories.getOrNull(idx) ?: return@let
        val livePhoto = if (story.userId == currentUser.uid) {
            currentUser.photoUrl
        } else {
            allUsers.firstOrNull { it.uid == story.userId }?.photoUrl?.takeIf { it.isNotBlank() } ?: story.userPhoto
        }
        var viewerWidthPx by remember { mutableIntStateOf(1) }

        Dialog(
            onDismissRequest = { activeStoryDeck = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(story.bgColorHex))
                    .onSizeChanged { viewerWidthPx = it.width.coerceAtLeast(1) }
                    .pointerInput(stories, idx) {
                        detectTapGestures { offset ->
                            if (offset.x < viewerWidthPx * 0.35f) {
                                if (idx > 0) {
                                    activeStoryDeck = stories to (idx - 1)
                                }
                            } else {
                                if (idx + 1 < stories.size) {
                                    val nextIdx = idx + 1
                                    activeStoryDeck = stories to nextIdx
                                    if (stories[nextIdx].userId != currentUser.uid) {
                                        scope.launch { onMarkViewed(stories[nextIdx].id) }
                                    }
                                } else {
                                    activeStoryDeck = null
                                }
                            }
                        }
                    }
            ) {
                if (story.imageData.isNotBlank()) {
                    val bmp = remember(story.imageData) {
                        try {
                            val bytes = Base64.decode(story.imageData, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        } catch (_: Exception) { null }
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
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
                        contentAlignment = if (story.imageData.isNotBlank()) Alignment.BottomCenter else Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (story.imageData.isNotBlank()) Color.Black.copy(alpha = 0.58f) else Color.Transparent,
                            modifier = if (story.imageData.isNotBlank()) Modifier.padding(bottom = 56.dp) else Modifier
                        ) {
                            Text(
                                text = story.text,
                                color = Color.White,
                                style = if (story.imageData.isNotBlank()) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    // Segmented Story Progress Bars
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        stories.forEachIndexed { barIdx, _ ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (barIdx <= idx) Color.White else Color.White.copy(alpha = 0.35f)
                                    )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatar(name = story.userName, photoUrl = livePhoto, size = 40.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(story.userName, color = Color.White, fontWeight = FontWeight.Bold)
                            val timeStr = story.createdAt?.toDate()?.let {
                                SimpleDateFormat("hh:mm a", Locale.getDefault()).format(it)
                            } ?: ""
                            Text(
                                text = "$timeStr • ${idx + 1}/${stories.size}",
                                color = Color.White.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (story.userId == currentUser.uid) {
                            IconButton(onClick = {
                                scope.launch {
                                    onDeleteStatus(story.id)
                                    val remaining = stories.filterNot { it.id == story.id }
                                    activeStoryDeck = if (remaining.isEmpty()) null else remaining to idx.coerceAtMost(remaining.lastIndex)
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Status", tint = Color.White)
                            }
                        }
                        IconButton(onClick = { activeStoryDeck = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                        }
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
                    Text("${(story.viewedBy.size - 1).coerceAtLeast(0)} views • Tap sides to navigate", color = Color.White)
                }
            }
        }
    }
}
