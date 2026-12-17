package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.WebBookmark
import com.example.util.LinkPreviewHelper
import com.example.util.WebLinkPreview
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebLinkToolsSheet(
    bookmarks: List<WebBookmark>,
    showSendToChatOption: Boolean,
    onAddBookmark: (title: String, url: String) -> Unit,
    onRemoveBookmark: (url: String) -> Unit,
    onOpenUrlInBrowser: (url: String) -> Unit,
    onSendLinkToChat: (suspend (formattedText: String) -> Unit)? = null,
    onShareExternal: (url: String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var urlInput by remember { mutableStateOf("") }
    var noteInput by remember { mutableStateOf("") }
    var fetchedPreview by remember { mutableStateOf<WebLinkPreview?>(null) }
    var isFetching by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("Web Links & Browser Hub", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Preview, open, bookmark, or share any web link",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = { Text("Paste or enter web URL (e.g. youtube.com)") },
                leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                trailingIcon = {
                    if (urlInput.isNotBlank()) {
                        IconButton(onClick = {
                            scope.launch {
                                isFetching = true
                                fetchedPreview = LinkPreviewHelper.fetchMetadata(urlInput.trim())
                                isFetching = false
                            }
                        }) {
                            if (isFetching) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Preview, contentDescription = "Fetch Link Preview")
                            }
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("web_link_url_input")
            )

            if (showSendToChatOption) {
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text("Optional caption or note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            fetchedPreview?.let { preview ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(preview.domain, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text(preview.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (preview.description.isNotBlank() && preview.description != preview.url) {
                            Text(preview.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (urlInput.isNotBlank()) {
                val normalized = remember(urlInput) {
                    val t = urlInput.trim()
                    if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showSendToChatOption && onSendLinkToChat != null) {
                        Button(
                            onClick = {
                                val textToSend = if (noteInput.isBlank()) normalized else "${noteInput.trim()}\n$normalized"
                                scope.launch {
                                    onSendLinkToChat(textToSend)
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send Link")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenUrlInBrowser(normalized)
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open")
                    }
                    FilledTonalIconButton(
                        onClick = {
                            val title = fetchedPreview?.title ?: LinkPreviewHelper.extractDomain(normalized)
                            onAddBookmark(title, normalized)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = "Save Bookmark")
                    }
                    FilledTonalIconButton(
                        onClick = { onShareExternal(normalized) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share to WhatsApp/IG/SMS")
                    }
                }
            }

            HorizontalDivider()
            Text("Saved Web Bookmarks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

            LazyColumn(
                modifier = Modifier.heightIn(max = 220.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(bookmarks, key = { it.url }) { bm ->
                    ListItem(
                        leadingContent = {
                            Icon(Icons.Default.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        headlineContent = { Text(bm.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(bm.url, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            Row {
                                if (showSendToChatOption && onSendLinkToChat != null) {
                                    IconButton(onClick = {
                                        scope.launch {
                                            onSendLinkToChat("${bm.title}\n${bm.url}")
                                            onDismiss()
                                        }
                                    }) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send Bookmark", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                IconButton(onClick = { onRemoveBookmark(bm.url) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        },
                        modifier = Modifier.clickable {
                            onDismiss()
                            onOpenUrlInBrowser(bm.url)
                        }
                    )
                }
            }
        }
    }
}
