package com.example.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ChatMessage
import com.example.util.LocalAppStrings

private val SmileysList = listOf(
    "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😊", "😇",
    "🙂", "😉", "😌", "😍", "🥰", "😘", "😋", "😛", "😜", "🤪",
    "😎", "🤩", "🥳", "😏", "😒", "😞", "😔", "😟", "😢", "😭",
    "😤", "😠", "😡", "🤯", "😳", "🥺", "😱", "😨", "🤔", "🤗"
)

private val HeartsVibesList = listOf(
    "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "💖", "💝",
    "✨", "🔥", "🎉", "🎊", "💯", "⚡", "🌟", "🌈", "🌸", "🌹",
    "☕", "🍵", "🍕", "🍔", "🎂", "🍰", "🎧", "🎵", "📸", "🚀"
)

private val GesturesList = listOf(
    "👍", "👎", "👌", "✌️", "🤞", "🤟", "🤘", "👏", "🙌", "👐",
    "🙏", "🤝", "💪", "🫶", "👋", "🤚", "🖐️", "✋", "☝️", "👇",
    "👀", "💬", "💤", "💢", "💥", "💦", "✅", "❌", "⭐", "🔔"
)

private val StickerPacks: List<Pair<String, List<Pair<String, String>>>> = listOf(
    "🎉 Celebrate" to listOf(
        "🎉 Congrats!" to "🎉 Congratulations!",
        "🥳 Party Time!" to "🥳 Party Time!",
        "🎂 Happy B'day!" to "🎂 Happy Birthday!",
        "🔥 Darun!" to "🔥 Darun!",
        "👏 Bravo!" to "👏 Bravo!",
        "❤️ Love This!" to "❤️ Love This!"
    ),
    "🚀 Vibe" to listOf(
        "👍 Ok!" to "OK 👍",
        "😂 Haha!" to "Haha 😂",
        "🙏 Thanks!" to "Thank you so much 🙏",
        "🚗 On my way" to "On my way! 🚗",
        "☕ Chai Break" to "☕ Chai Break!",
        "🌙 Good Night" to "Good night 🌙"
    ),
    "💼 Work" to listOf(
        "✅ Done!" to "Done! ✅",
        "📞 Call Me" to "Call me when free 📞",
        "⏳ 2 Mins" to "Give me 2 mins ⏳",
        "🛍️ Order Ready" to "🛍️ Your order is ready!",
        "💸 Sent Payment" to "💸 Payment completed!",
        "🚀 Shipped!" to "🚀 Package shipped!"
    )
)

@Composable
fun EmojiStickerDrawer(
    onPickEmoji: (String) -> Unit,
    onSendStickerText: (String) -> Unit,
    onSendCustomSticker: ((com.example.util.CustomStickerItem) -> Unit)? = null,
    onBackspace: () -> Unit,
    onClose: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val strings = LocalAppStrings.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Emojis, 1: Packs, 2: My Stickers
    var emojiCategory by remember { mutableIntStateOf(0) } // 0: Smileys, 1: Vibes, 2: Gestures
    var stickerPackIdx by remember { mutableIntStateOf(0) }
    var customStickers by remember { mutableStateOf(com.example.util.CustomStickerStore.loadAll(context)) }
    var showStickerMaker by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(265.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        leadingIcon = { Icon(Icons.Default.EmojiEmotions, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(strings.emojiTab, style = MaterialTheme.typography.labelMedium) }
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(strings.stickersTab, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                    )
                    FilterChip(
                        selected = selectedTab == 2,
                        onClick = {
                            customStickers = com.example.util.CustomStickerStore.loadAll(context)
                            selectedTab = 2
                        },
                        label = { Text(strings.myStickersTab, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selectedTab == 0) {
                        IconButton(onClick = onBackspace) {
                            Icon(Icons.Default.Backspace, contentDescription = "Backspace", modifier = Modifier.size(20.dp))
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.KeyboardHide, contentDescription = "Hide Emoji Panel", modifier = Modifier.size(20.dp))
                    }
                }
            }

            if (selectedTab == 0) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    item {
                        AssistChip(
                            onClick = { emojiCategory = 0 },
                            label = { Text("😀 Smileys") },
                            colors = if (emojiCategory == 0) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                            else AssistChipDefaults.assistChipColors()
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { emojiCategory = 1 },
                            label = { Text("❤️ Vibes") },
                            colors = if (emojiCategory == 1) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                            else AssistChipDefaults.assistChipColors()
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { emojiCategory = 2 },
                            label = { Text("👍 Hand") },
                            colors = if (emojiCategory == 2) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                            else AssistChipDefaults.assistChipColors()
                        )
                    }
                }
                val list = when (emojiCategory) {
                    1 -> HeartsVibesList
                    2 -> GesturesList
                    else -> SmileysList
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 46.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(list) { emoji ->
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPickEmoji(emoji) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = emoji, fontSize = 24.sp)
                        }
                    }
                }
            } else if (selectedTab == 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    StickerPacks.forEachIndexed { idx, (packTitle, _) ->
                        item {
                            AssistChip(
                                onClick = { stickerPackIdx = idx },
                                label = { Text(packTitle) },
                                colors = if (stickerPackIdx == idx) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                                else AssistChipDefaults.assistChipColors()
                            )
                        }
                    }
                }
                val activeStickers = StickerPacks.getOrNull(stickerPackIdx)?.second ?: StickerPacks.first().second
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(activeStickers) { (label, payload) ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSendStickerText(payload) }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else if (selectedTab == 2) {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showStickerMaker = true },
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.createStickerLabel, fontWeight = FontWeight.Bold)
                    }
                    if (customStickers.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "No custom stickers yet. Tap '${strings.createStickerLabel}' to make one!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 72.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(customStickers, key = { it.id }) { stk ->
                                val bmp = remember(stk.filePath) {
                                    android.graphics.BitmapFactory.decodeFile(stk.filePath)
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (onSendCustomSticker != null) onSendCustomSticker(stk)
                                            else onSendStickerText("🎨 ${stk.label}")
                                        }
                                ) {
                                    if (bmp != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = stk.label,
                                            modifier = Modifier.fillMaxSize().padding(4.dp)
                                        )
                                    } else {
                                        Box(contentAlignment = Alignment.Center) { Text(stk.label.take(6), fontSize = 11.sp) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStickerMaker) {
        com.example.ui.components.StickerMakerDialog(
            onDismiss = { showStickerMaker = false },
            onStickerCreated = { created ->
                showStickerMaker = false
                customStickers = com.example.util.CustomStickerStore.loadAll(context)
                if (onSendCustomSticker != null) onSendCustomSticker(created)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionBottomSheet(
    target: ChatMessage,
    currentUserId: String,
    isPinnedMsg: Boolean,
    hasText: Boolean,
    canEdit: Boolean,
    canForward: Boolean,
    hasLink: Boolean,
    seenPeersCount: Int,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onForward: () -> Unit,
    onSelectMode: () -> Unit,
    onTranslate: () -> Unit,
    onToggleStar: () -> Unit,
    onTogglePin: () -> Unit,
    onShowSeenBy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenLink: () -> Unit,
    onExplainLink: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isStarred = currentUserId in target.starredBy

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!target.deleted) {
                // Big friendly emoji reactions strip
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf("❤️", "👍", "😂", "😮", "😢", "🙏").forEach { emoji ->
                            val selected = target.reactions[currentUserId] == emoji
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                    )
                                    .clickable { onReact(emoji) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = emoji, fontSize = 24.sp)
                            }
                        }
                    }
                }

                // Primary Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SheetActionTile(
                        icon = Icons.AutoMirrored.Filled.Reply,
                        label = strings.replyLabel,
                        onClick = onReply,
                        modifier = Modifier.weight(1f)
                    )
                    if (hasText) {
                        SheetActionTile(
                            icon = Icons.Default.ContentCopy,
                            label = strings.copyLabel,
                            onClick = onCopy,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (canForward) {
                        SheetActionTile(
                            icon = Icons.AutoMirrored.Filled.Forward,
                            label = strings.forwardLabel,
                            onClick = onForward,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    SheetActionTile(
                        icon = Icons.Default.CheckBox,
                        label = strings.selectMessages,
                        onClick = onSelectMode,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Secondary Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (hasText) {
                        SheetActionTile(
                            icon = Icons.Default.Translate,
                            label = strings.translateLabel,
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = onTranslate,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    SheetActionTile(
                        icon = if (isStarred) Icons.Default.StarOutline else Icons.Default.Star,
                        label = if (isStarred) "Unstar" else strings.starLabel,
                        onClick = onToggleStar,
                        modifier = Modifier.weight(1f)
                    )
                    SheetActionTile(
                        icon = Icons.Default.PushPin,
                        label = if (isPinnedMsg) "Unpin" else strings.pinLabel,
                        onClick = onTogglePin,
                        modifier = Modifier.weight(1f)
                    )
                    SheetActionTile(
                        icon = if (seenPeersCount > 0) Icons.Default.DoneAll else Icons.Default.Done,
                        label = if (seenPeersCount > 0) "Seen ($seenPeersCount)" else "Unseen",
                        onClick = onShowSeenBy,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (hasLink) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenLink,
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Link", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = onExplainLink,
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("AI Explain", maxLines = 1)
                        }
                    }
                }

                if (canEdit || target.senderId == currentUserId) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (canEdit) {
                            OutlinedButton(
                                onClick = onEdit,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.editLabel)
                            }
                        }
                        if (target.senderId == currentUserId) {
                            Button(
                                onClick = onDelete,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.deleteLabel)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetActionTile(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
