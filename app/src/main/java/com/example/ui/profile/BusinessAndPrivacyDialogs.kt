package com.example.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.CatalogProduct
import com.example.model.UserProfile
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GranularPrivacySheet(
    currentProfile: UserProfile,
    onSavePrivacy: (lastSeen: String, photo: String, bio: String, status: String) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf("Everyone", "Contacts", "Nobody")
    var lastSeen by remember(currentProfile) { mutableStateOf(currentProfile.lastSeenVisibility) }
    var photo by remember(currentProfile) { mutableStateOf(currentProfile.photoVisibility) }
    var bio by remember(currentProfile) { mutableStateOf(currentProfile.bioVisibility) }
    var status by remember(currentProfile) { mutableStateOf(currentProfile.statusVisibility) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Granular Privacy Controls", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = "Choose exactly who can see your activity, avatar, bio, and 24h status updates.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            PrivacyOptionRow("Last Seen & Online", lastSeen, options) { lastSeen = it }
            PrivacyOptionRow("Profile Photo (DP)", photo, options) { photo = it }
            PrivacyOptionRow("About / Bio", bio, options) { bio = it }
            PrivacyOptionRow("24h Status Updates", status, options) { status = it }

            Button(
                onClick = {
                    onSavePrivacy(lastSeen, photo, bio, status)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Save Privacy Rules", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PrivacyOptionRow(
    title: String,
    selected: String,
    options: List<String>,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { opt ->
                FilterChip(
                    selected = selected == opt,
                    onClick = { onSelect(opt) },
                    label = { Text(opt, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BusinessStudioSheet(
    currentProfile: UserProfile,
    onSaveBusiness: (
        businessEnabled: Boolean,
        category: String,
        greeting: String,
        awayMessage: String,
        awayEnabled: Boolean,
        catalog: List<CatalogProduct>
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var businessEnabled by remember(currentProfile) { mutableStateOf(currentProfile.businessAccount) }
    var category by remember(currentProfile) { mutableStateOf(currentProfile.businessCategory) }
    var greeting by remember(currentProfile) { mutableStateOf(currentProfile.businessGreeting) }
    var awayMessage by remember(currentProfile) { mutableStateOf(currentProfile.businessAwayMessage) }
    var awayEnabled by remember(currentProfile) { mutableStateOf(currentProfile.awayReplyEnabled) }
    var catalog by remember(currentProfile) { mutableStateOf(currentProfile.catalogItems) }

    var newTitle by remember { mutableStateOf("") }
    var newPrice by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Business & Creator Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Business Profile Mode", fontWeight = FontWeight.Bold)
                    Text("Enable catalog, order cards & auto-replies", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = businessEnabled, onCheckedChange = { businessEnabled = it })
            }

            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                label = { Text("Business Category (e.g. Boutique, Tech, Creator)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = greeting,
                onValueChange = { greeting = it },
                label = { Text("Greeting Message (auto-welcome)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Away Auto-Reply", fontWeight = FontWeight.SemiBold)
                    Text("Auto-reply when customers message you", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = awayEnabled, onCheckedChange = { awayEnabled = it })
            }
            if (awayEnabled) {
                OutlinedTextField(
                    value = awayMessage,
                    onValueChange = { awayMessage = it },
                    label = { Text("Away Message Text") },
                    placeholder = { Text("Thanks for contacting us! We'll reply shortly.") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider()
            Text("Product Catalog (${catalog.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Item") },
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
                OutlinedTextField(
                    value = newPrice,
                    onValueChange = { newPrice = it },
                    label = { Text("Price") },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
                IconButton(
                    onClick = {
                        if (newTitle.isNotBlank() && newPrice.isNotBlank()) {
                            catalog = catalog + CatalogProduct(
                                id = UUID.randomUUID().toString(),
                                title = newTitle.trim(),
                                priceLabel = newPrice.trim(),
                                description = newDesc.trim()
                            )
                            newTitle = ""
                            newPrice = ""
                            newDesc = ""
                        }
                    }
                ) {
                    Icon(Icons.Default.AddCircle, contentDescription = "Add Catalog Item", tint = MaterialTheme.colorScheme.primary)
                }
            }
            OutlinedTextField(
                value = newDesc,
                onValueChange = { newDesc = it },
                label = { Text("Short item description (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (catalog.isNotEmpty()) {
                LazyColumn(modifier = Modifier.heightIn(max = 150.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(catalog, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    Text("${item.priceLabel}${if (item.description.isNotBlank()) " • ${item.description}" else ""}", style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { catalog = catalog.filterNot { it.id == item.id } }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove Item", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    onSaveBusiness(businessEnabled, category, greeting, awayMessage, awayEnabled, catalog)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Save Business Studio", fontWeight = FontWeight.Bold)
            }
        }
    }
}
