package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.PasswordVaultStore
import com.example.model.SavedPasswordItem
import com.example.ui.theme.ShieldEmerald

@Composable
fun CredentialVaultDialog(
    currentUrl: String,
    matchingPasswords: List<SavedPasswordItem>,
    allPasswords: List<SavedPasswordItem>,
    isVaultLocked: Boolean,
    isVaultPinEnabled: Boolean,
    isSystemLockEnabled: Boolean,
    isDeviceSecure: Boolean,
    onUnlockPin: (String) -> Boolean,
    onLaunchSystemLock: () -> Unit,
    onAutofill: (SavedPasswordItem) -> Unit,
    onSavePassword: (id: String?, siteName: String, siteUrl: String, username: String, password: String, notes: String) -> Unit,
    onDeletePassword: (String) -> Unit,
    onShowToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val currentDomain = remember(currentUrl) {
        PasswordVaultStore.normalizeDomain(currentUrl)
    }
    var searchQuery by remember { mutableStateOf("") }
    var editingItem by remember { mutableStateOf<SavedPasswordItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var showPinChars by remember { mutableStateOf(false) }

    val otherPasswords by remember(allPasswords, matchingPasswords, searchQuery) {
        derivedStateOf {
            val matchedIds = matchingPasswords.map { it.id }.toSet()
            val q = searchQuery.trim()
            allPasswords
                .filterNot { it.id in matchedIds && q.isBlank() }
                .filter {
                    q.isBlank() ||
                        it.siteName.contains(q, ignoreCase = true) ||
                        it.siteUrl.contains(q, ignoreCase = true) ||
                        it.username.contains(q, ignoreCase = true)
                }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 640.dp)
                .testTag("credential_vault_dialog")
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(
                            imageVector = if (isVaultLocked) Icons.Filled.Lock else Icons.Filled.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (showEditor) {
                                if (editingItem == null) "Add Saved Login" else "Edit Login"
                            } else {
                                "Encrypted Credential Vault"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = ShieldEmerald,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "AES-256-GCM · Hardware Keystore",
                                style = MaterialTheme.typography.labelSmall,
                                color = ShieldEmerald,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("vault_dialog_close")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close vault dialog")
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(12.dp))

                when {
                    showEditor -> {
                        CredentialEditorForm(
                            initialItem = editingItem,
                            defaultSiteUrl = currentUrl.takeIf { it.startsWith("http", true) }.orEmpty(),
                            defaultSiteName = currentDomain.replaceFirstChar { it.uppercase() },
                            onCancel = {
                                showEditor = false
                                editingItem = null
                            },
                            onSave = { siteName, siteUrl, username, password, notes ->
                                onSavePassword(editingItem?.id, siteName, siteUrl, username, password, notes)
                                showEditor = false
                                editingItem = null
                                if (isVaultLocked) {
                                    onDismiss()
                                }
                            }
                        )
                    }

                    isVaultLocked -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Unlock your vault to view or auto-fill saved logins — or save a new login directly into encrypted storage.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isVaultPinEnabled) {
                                OutlinedTextField(
                                    value = pinInput,
                                    onValueChange = {
                                        pinInput = it
                                        pinError = null
                                    },
                                    label = { Text("Master Vault PIN") },
                                    singleLine = true,
                                    isError = pinError != null,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Done
                                    ),
                                    visualTransformation = if (showPinChars) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showPinChars = !showPinChars }) {
                                            Icon(
                                                if (showPinChars) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = "Toggle PIN visibility"
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("vault_dialog_pin_input")
                                )
                                if (pinError != null) {
                                    Text(
                                        text = pinError!!,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (onUnlockPin(pinInput)) {
                                            pinInput = ""
                                            pinError = null
                                        } else {
                                            pinError = "Incorrect Master PIN"
                                        }
                                    },
                                    enabled = pinInput.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vault_dialog_unlock_btn")
                                ) {
                                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Unlock Vault", fontWeight = FontWeight.Bold)
                                }
                            }
                            if (isSystemLockEnabled && isDeviceSecure) {
                                OutlinedButton(
                                    onClick = onLaunchSystemLock,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Icon(Icons.Filled.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Unlock with Device Lock")
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            OutlinedButton(
                                onClick = {
                                    editingItem = null
                                    showEditor = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vault_dialog_quick_save_btn")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Save New Login Without Unlocking", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search logins...") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).testTag("vault_dialog_search")
                            )
                            Button(
                                onClick = {
                                    editingItem = null
                                    showEditor = true
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.height(52.dp).testTag("vault_dialog_add_btn")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Add login", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                        ) {
                            if (searchQuery.isBlank() && matchingPasswords.isNotEmpty()) {
                                item(key = "matching_header") {
                                    Text(
                                        text = "Matching $currentDomain (${matchingPasswords.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                items(matchingPasswords, key = { "match_${it.id}" }) { entry ->
                                    VaultEntryRow(
                                        item = entry,
                                        highlightMatch = true,
                                        onAutofill = {
                                            onAutofill(entry)
                                            onDismiss()
                                        },
                                        onCopyUser = {
                                            clipboard.setText(AnnotatedString(entry.username))
                                            onShowToast("Username copied")
                                        },
                                        onCopyPass = {
                                            clipboard.setText(AnnotatedString(entry.password))
                                            onShowToast("Password copied")
                                        },
                                        onEdit = {
                                            editingItem = entry
                                            showEditor = true
                                        },
                                        onDelete = { onDeletePassword(entry.id) }
                                    )
                                }
                            }

                            if (otherPasswords.isNotEmpty()) {
                                item(key = "all_header") {
                                    Text(
                                        text = if (searchQuery.isBlank()) "All Saved Logins (${otherPasswords.size})"
                                        else "Matches (${otherPasswords.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                                items(otherPasswords, key = { "all_${it.id}" }) { entry ->
                                    val canFillHere = matchingPasswords.any { it.id == entry.id }
                                    VaultEntryRow(
                                        item = entry,
                                        highlightMatch = canFillHere,
                                        onAutofill = if (canFillHere) {
                                            {
                                                onAutofill(entry)
                                                onDismiss()
                                            }
                                        } else null,
                                        onCopyUser = {
                                            clipboard.setText(AnnotatedString(entry.username))
                                            onShowToast("Username copied")
                                        },
                                        onCopyPass = {
                                            clipboard.setText(AnnotatedString(entry.password))
                                            onShowToast("Password copied")
                                        },
                                        onEdit = {
                                            editingItem = entry
                                            showEditor = true
                                        },
                                        onDelete = { onDeletePassword(entry.id) }
                                    )
                                }
                            } else if (matchingPasswords.isEmpty()) {
                                item(key = "empty_vault") {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = if (searchQuery.isBlank()) "No logins saved yet. Tap Add to store encrypted website credentials."
                                            else "No saved logins match \"$searchQuery\".",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultEntryRow(
    item: SavedPasswordItem,
    highlightMatch: Boolean,
    onAutofill: (() -> Unit)?,
    onCopyUser: () -> Unit,
    onCopyPass: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var revealPass by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (highlightMatch) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = BorderStroke(
            width = if (highlightMatch) 1.dp else 0.5.dp,
            color = if (highlightMatch) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .let { mod -> if (onAutofill != null) mod.clickable(onClick = onAutofill) else mod }
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.siteName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.username.ifBlank { "(no username)" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (revealPass) item.password else "•".repeat(item.password.length.coerceIn(6, 12)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (onAutofill != null) {
                    Button(
                        onClick = onAutofill,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("vault_fill_${item.id}")
                    ) {
                        Text("Fill", fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = { revealPass = !revealPass }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        if (revealPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = "Toggle password",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onCopyUser, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy username", modifier = Modifier.size(17.dp))
                }
                TextButton(onClick = onCopyPass) {
                    Text("Copy PW", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = onEdit, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit login", modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Delete login",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CredentialEditorForm(
    initialItem: SavedPasswordItem?,
    defaultSiteUrl: String,
    defaultSiteName: String,
    onCancel: () -> Unit,
    onSave: (siteName: String, siteUrl: String, username: String, password: String, notes: String) -> Unit
) {
    var siteName by remember(initialItem) { mutableStateOf(initialItem?.siteName ?: defaultSiteName) }
    var siteUrl by remember(initialItem) { mutableStateOf(initialItem?.siteUrl ?: defaultSiteUrl) }
    var username by remember(initialItem) { mutableStateOf(initialItem?.username.orEmpty()) }
    var password by remember(initialItem) { mutableStateOf(initialItem?.password.orEmpty()) }
    var notes by remember(initialItem) { mutableStateOf(initialItem?.notes.orEmpty()) }
    var showPw by remember { mutableStateOf(false) }

    val strength = remember(password) {
        if (password.isEmpty()) "" else PasswordVaultStore.passwordStrengthLabel(password)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = siteName,
            onValueChange = { siteName = it },
            label = { Text("Site Name") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = siteUrl,
            onValueChange = { siteUrl = it },
            label = { Text("Website URL") },
            placeholder = { Text("https://example.com") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username or Email") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password${if (strength.isNotBlank()) " · $strength" else ""}") },
            singleLine = true,
            visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                Row {
                    IconButton(onClick = { password = PasswordVaultStore.generateStrongPassword() }) {
                        Icon(Icons.Filled.AutoFixHigh, contentDescription = "Generate strong password")
                    }
                    IconButton(onClick = { showPw = !showPw }) {
                        Icon(
                            if (showPw) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = "Toggle password"
                        )
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes (optional)") },
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        ) {
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("Cancel")
            }
            Button(
                onClick = { onSave(siteName, siteUrl, username, password, notes) },
                enabled = siteUrl.isNotBlank() && password.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("vault_editor_save_btn")
            ) {
                Text("Save Encrypted", fontWeight = FontWeight.Bold)
            }
        }
    }
}
