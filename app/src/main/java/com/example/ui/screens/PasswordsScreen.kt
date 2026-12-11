package com.example.ui.screens

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.data.PasswordVaultStore
import com.example.model.SavedPasswordItem
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.BrowserUiState
import java.io.File

@Composable
fun PasswordsScreen(
    uiState: BrowserUiState,
    onAddOrUpdatePassword: (id: String?, siteName: String, siteUrl: String, username: String, password: String, notes: String) -> Unit,
    onDeletePassword: (String) -> Unit,
    onImportPasswordsCsv: (String) -> Unit,
    onOpenWebsite: (String, String?) -> Unit,
    onShowToast: (String) -> Unit,
    onSetVaultPin: (String) -> Boolean = { false },
    onUnlockVault: (String) -> Boolean = { false },
    onUnlockWithSystemLock: () -> Unit = {},
    onToggleSystemLock: (Boolean) -> Unit = {},
    onLockVault: () -> Unit = {},
    onRemoveVaultPin: (String) -> Boolean = { false }
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val keyguardManager = remember(context) { context.getSystemService(KeyguardManager::class.java) }
    val isDeviceSecure = remember(keyguardManager) { keyguardManager?.isDeviceSecure == true }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var editingItem by remember { mutableStateOf<SavedPasswordItem?>(null) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var showGeneratorDialog by rememberSaveable { mutableStateOf(false) }
    var showSetPinDialog by rememberSaveable { mutableStateOf(false) }
    var showRemovePinDialog by rememberSaveable { mutableStateOf(false) }
    var unlockPin by remember { mutableStateOf("") }
    var unlockError by remember { mutableStateOf<String?>(null) }
    var unlockShowChars by remember { mutableStateOf(false) }

    val deviceLockLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            unlockPin = ""
            unlockError = null
            onUnlockWithSystemLock()
        }
    }

    val launchDeviceLock: () -> Unit = {
        @Suppress("DEPRECATION")
        val intent = keyguardManager?.createConfirmDeviceCredentialIntent(
            "Unlock Velto Password Vault",
            "Verify your device PIN, pattern, or biometric to access saved passwords"
        )
        if (intent != null) {
            deviceLockLauncher.launch(intent)
        } else {
            onShowToast("Set a device screen lock in Android Settings first")
        }
    }

    if (uiState.isVaultProtected && !uiState.isVaultUnlocked) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                tonalElevation = 2.dp,
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .testTag("vault_pin_unlock_card")
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(VeltoBlue.copy(alpha = 0.14f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Encrypted Vault Locked",
                            tint = VeltoBlue,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "Encrypted Password Vault",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = buildString {
                            append("Protected with Keystore AES-256-GCM")
                            if (uiState.isVaultPinEnabled) append(" + Master PIN")
                            if (uiState.isSystemLockEnabled) append(" + Device Lock")
                            append(" (${uiState.vaultEntryCount} encrypted logins).")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (uiState.isVaultPinEnabled) {
                        val submitUnlock = {
                            if (onUnlockVault(unlockPin)) {
                                unlockPin = ""
                                unlockError = null
                            } else {
                                unlockError = "Incorrect Vault PIN. Please try again."
                            }
                        }
                        OutlinedTextField(
                            value = unlockPin,
                            onValueChange = {
                                unlockPin = it
                                unlockError = null
                            },
                            label = { Text("Enter Master PIN") },
                            singleLine = true,
                            isError = unlockError != null,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = {
                                if (unlockPin.isNotBlank()) submitUnlock()
                            }),
                            visualTransformation = if (unlockShowChars) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { unlockShowChars = !unlockShowChars }) {
                                    Icon(
                                        imageVector = if (unlockShowChars) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (unlockShowChars) "Hide PIN" else "Show PIN"
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vault_unlock_pin_input")
                        )
                        if (unlockError != null) {
                            Text(
                                text = unlockError!!,
                                style = MaterialTheme.typography.labelMedium,
                                color = DangerRose
                            )
                        }
                        Button(
                            onClick = submitUnlock,
                            enabled = unlockPin.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = VeltoBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("vault_unlock_button")
                        ) {
                            Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock Vault")
                        }
                    }
                    if (uiState.isSystemLockEnabled && isDeviceSecure) {
                        OutlinedButton(
                            onClick = launchDeviceLock,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("vault_unlock_system_lock_button")
                        ) {
                            Icon(Icons.Filled.Fingerprint, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock with Device Lock")
                        }
                    }
                }
            }
        }
        return
    }

    val csvImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { text ->
                onImportPasswordsCsv(text)
            } ?: onShowToast("Unable to read selected CSV file")
        }
    }

    val filteredPasswords = remember(uiState.savedPasswords, searchQuery) {
        uiState.savedPasswords.filter { item ->
            searchQuery.isBlank() ||
                item.siteName.contains(searchQuery, ignoreCase = true) ||
                item.siteUrl.contains(searchQuery, ignoreCase = true) ||
                item.username.contains(searchQuery, ignoreCase = true)
        }
    }

    val weakCount = remember(uiState.savedPasswords) {
        uiState.savedPasswords.count {
            PasswordVaultStore.passwordStrengthLabel(it.password) == "Weak"
        }
    }
    val reusedCount = remember(uiState.savedPasswords) {
        uiState.savedPasswords
            .groupBy { it.password }
            .count { (pw, entries) -> pw.isNotBlank() && entries.size > 1 }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier
                .widthIn(max = 860.dp)
                .fillMaxSize()
        ) {
            item(key = "pw_banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(
                            Brush.linearGradient(
                                listOf(VeltoBlue, MaterialTheme.colorScheme.secondary)
                            )
                        )
                        .padding(20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Velto Password Manager",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${uiState.savedPasswords.size} saved logins · AES-256-GCM vault · ${if (uiState.isVaultPinEnabled) "PIN Locked Protection" else "Auto-save & Autofill"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                        Icon(
                            if (uiState.isVaultPinEnabled) Icons.Filled.Lock else Icons.Filled.Key,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }

            item(key = "pw_security_controls") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = ShieldEmerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = when {
                                    uiState.isVaultPinEnabled && uiState.isSystemLockEnabled -> "PIN + Device Lock Active · AES-256-GCM"
                                    uiState.isVaultPinEnabled -> "Master PIN Active · Keystore AES-256-GCM"
                                    uiState.isSystemLockEnabled -> "Device Lock Active · Keystore AES-256-GCM"
                                    else -> "Encrypted with Keystore AES-256-GCM"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!uiState.isVaultPinEnabled) {
                                OutlinedButton(
                                    onClick = { showSetPinDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("passwords_set_pin_button")
                                ) {
                                    Icon(Icons.Filled.Lock, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Set Vault PIN")
                                }
                            } else {
                                TextButton(
                                    onClick = { showRemovePinDialog = true },
                                    modifier = Modifier.testTag("passwords_remove_pin_button")
                                ) {
                                    Text("Remove PIN")
                                }
                            }
                            if (uiState.isVaultProtected) {
                                OutlinedButton(
                                    onClick = onLockVault,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("passwords_lock_vault_button")
                                ) {
                                    Icon(Icons.Filled.Lock, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Lock")
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "System Lock / Biometric Unlock",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isDeviceSecure) {
                                        "Require Android screen lock, PIN, or fingerprint to view or autofill"
                                    } else {
                                        "Set a screen lock in Android Settings to enable"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.isSystemLockEnabled,
                                onCheckedChange = { enable ->
                                    if (enable && !isDeviceSecure) {
                                        onShowToast("Set a device PIN, pattern, or fingerprint in Android Settings first")
                                    } else {
                                        onToggleSystemLock(enable)
                                    }
                                },
                                modifier = Modifier.testTag("passwords_system_lock_switch")
                            )
                        }
                    }
                }
            }

            item(key = "pw_actions") {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isWideActions = maxWidth >= 660.dp
                    val exportPasswordsCsv: () -> Unit = {
                        if (uiState.savedPasswords.isEmpty()) {
                            onShowToast("Save a password first before exporting")
                        } else {
                            runCatching {
                                val csv = PasswordVaultStore.exportChromePasswordsCsv(uiState.savedPasswords)
                                val outFile = File(context.cacheDir, "velto_passwords_export.csv")
                                outFile.writeText(csv)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    outFile
                                )
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "Export Chrome-compatible Passwords CSV"))
                            }.onFailure {
                                onShowToast("Failed to export CSV")
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (isWideActions) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = {
                                        editingItem = null
                                        showAddDialog = true
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = VeltoBlue),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("passwords_add_button")
                                ) {
                                    Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add Password", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { showGeneratorDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("passwords_generator_button")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Generator", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        csvImportLauncher.launch(arrayOf("text/*", "text/csv", "text/comma-separated-values", "*/*"))
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("passwords_import_csv_button")
                                ) {
                                    Icon(Icons.Filled.UploadFile, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Import CSV", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = exportPasswordsCsv,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("passwords_export_csv_button")
                                ) {
                                    Icon(Icons.Filled.Download, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export CSV", maxLines = 1)
                                }
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = {
                                        editingItem = null
                                        showAddDialog = true
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = VeltoBlue),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("passwords_add_button")
                                ) {
                                    Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add Password")
                                }

                                OutlinedButton(
                                    onClick = { showGeneratorDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("passwords_generator_button")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Generator")
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        csvImportLauncher.launch(arrayOf("text/*", "text/csv", "text/comma-separated-values", "*/*"))
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("passwords_import_csv_button")
                                ) {
                                    Icon(Icons.Filled.UploadFile, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Import Chrome CSV")
                                }

                                OutlinedButton(
                                    onClick = exportPasswordsCsv,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("passwords_export_csv_button")
                                ) {
                                    Icon(Icons.Filled.Download, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export CSV")
                                }
                            }
                        }

                    // Password Health Checkup
                    if (uiState.savedPasswords.isNotEmpty()) {
                        val allHealthy = weakCount == 0 && reusedCount == 0
                        val healthColor = if (allHealthy) ShieldEmerald else WarningAmber
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = healthColor.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, healthColor.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (allHealthy) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = healthColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = if (allHealthy) {
                                        "Password Checkup: All ${uiState.savedPasswords.size} saved passwords look strong and unique."
                                    } else {
                                        "Password Checkup: $weakCount weak · $reusedCount reused passwords detected."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search saved sites or usernames...") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("passwords_search_input")
                    )
                    }
                }
            }

            if (filteredPasswords.isEmpty()) {
                item(key = "pw_empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Icon(
                                Icons.Filled.Shield,
                                contentDescription = null,
                                tint = VeltoBlue,
                                modifier = Modifier.size(42.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "No saved passwords yet. Sign in on any website inside Velto-Browser to auto-save credentials, import Chrome's passwords.csv, or add one manually.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(filteredPasswords, key = { it.id }) { item ->
                    PasswordEntryCard(
                        item = item,
                        onCopyUsername = {
                            clipboard.setText(AnnotatedString(item.username))
                            onShowToast("Copied username for ${item.siteName}")
                        },
                        onCopyPassword = {
                            clipboard.setText(AnnotatedString(item.password))
                            onShowToast("Copied password for ${item.siteName}")
                        },
                        onOpenSite = { onOpenWebsite(item.siteUrl, item.siteName) },
                        onEdit = {
                            editingItem = item
                            showAddDialog = true
                        },
                        onDelete = { onDeletePassword(item.id) }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        PasswordEditDialog(
            initial = editingItem,
            onDismiss = {
                showAddDialog = false
                editingItem = null
            },
            onSave = { siteName, siteUrl, username, password, notes ->
                onAddOrUpdatePassword(editingItem?.id, siteName, siteUrl, username, password, notes)
                showAddDialog = false
                editingItem = null
            }
        )
    }

    if (showGeneratorDialog) {
        PasswordGeneratorDialog(
            onDismiss = { showGeneratorDialog = false },
            onCopy = { generated ->
                clipboard.setText(AnnotatedString(generated))
                onShowToast("Generated password copied to clipboard")
            }
        )
    }

    if (showSetPinDialog) {
        SetVaultPinDialog(
            onDismiss = { showSetPinDialog = false },
            onConfirm = { newPin ->
                if (onSetVaultPin(newPin)) {
                    showSetPinDialog = false
                }
            }
        )
    }

    if (showRemovePinDialog) {
        RemoveVaultPinDialog(
            onDismiss = { showRemovePinDialog = false },
            onConfirm = { currentPin ->
                onRemoveVaultPin(currentPin)
            }
        )
    }
}

@Composable
private fun PasswordEntryCard(
    item: SavedPasswordItem,
    onCopyUsername: () -> Unit,
    onCopyPassword: () -> Unit,
    onOpenSite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var revealed by rememberSaveable(item.id) { mutableStateOf(false) }
    val strength = PasswordVaultStore.passwordStrengthLabel(item.password)
    val strengthColor = when (strength) {
        "Strong" -> ShieldEmerald
        "Fair" -> WarningAmber
        else -> DangerRose
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("password_card_${item.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(VeltoBlue.copy(alpha = 0.14f))
                ) {
                    Text(
                        text = item.siteName.take(2).uppercase().ifBlank { "PW" },
                        style = MaterialTheme.typography.labelLarge,
                        color = VeltoBlue,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.siteName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strength,
                            style = MaterialTheme.typography.labelSmall,
                            color = strengthColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(strengthColor.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = item.siteUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onOpenSite, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = "Open website")
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit password")
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete password", tint = DangerRose)
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .clickable { onCopyUsername() }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "User: ${item.username.ifBlank { "(none)" }}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy username", modifier = Modifier.size(16.dp))
            }

            Spacer(Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
            ) {
                Text(
                    text = if (revealed) item.password else "•".repeat(item.password.length.coerceIn(8, 16)),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = if (revealed) FontFamily.Monospace else FontFamily.Default
                    ),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = { revealed = !revealed }, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (revealed) "Hide password" else "Show password",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onCopyPassword, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy password", modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun PasswordEditDialog(
    initial: SavedPasswordItem?,
    onDismiss: () -> Unit,
    onSave: (siteName: String, siteUrl: String, username: String, password: String, notes: String) -> Unit
) {
    var siteName by rememberSaveable { mutableStateOf(initial?.siteName ?: "") }
    var siteUrl by rememberSaveable { mutableStateOf(initial?.siteUrl ?: "") }
    var username by rememberSaveable { mutableStateOf(initial?.username ?: "") }
    var password by rememberSaveable { mutableStateOf(initial?.password ?: "") }
    var notes by rememberSaveable { mutableStateOf(initial?.notes ?: "") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Save New Password" else "Edit Saved Login") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = siteName,
                    onValueChange = { siteName = it },
                    label = { Text("Website Name (e.g. GitHub)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = siteUrl,
                    onValueChange = { siteUrl = it },
                    label = { Text("Website URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username or Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle password visibility"
                                )
                            }
                            IconButton(onClick = { password = PasswordVaultStore.generateStrongPassword(16) }) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = "Generate strong password", tint = VeltoBlue)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanUrl = siteUrl.trim().ifBlank {
                        "https://${siteName.trim().lowercase().replace(" ", "")}.com"
                    }
                    val cleanName = siteName.trim().ifBlank { PasswordVaultStore.normalizeDomain(cleanUrl) }
                    onSave(cleanName, cleanUrl, username.trim(), password, notes.trim())
                },
                enabled = (siteName.isNotBlank() || siteUrl.isNotBlank()) && password.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun PasswordGeneratorDialog(
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit
) {
    var length by remember { mutableFloatStateOf(16f) }
    var useUpper by remember { mutableStateOf(true) }
    var useDigits by remember { mutableStateOf(true) }
    var useSymbols by remember { mutableStateOf(true) }
    var generated by remember {
        mutableStateOf(PasswordVaultStore.generateStrongPassword(16, true, true, true))
    }

    fun regenerate() {
        generated = PasswordVaultStore.generateStrongPassword(
            length = length.toInt(),
            includeUppercase = useUpper,
            includeNumbers = useDigits,
            includeSymbols = useSymbols
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Strong Password Generator") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = generated,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Text("Length: ${length.toInt()} characters", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = length,
                    onValueChange = {
                        length = it
                        regenerate()
                    },
                    valueRange = 8f..32f
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Uppercase (A-Z)", modifier = Modifier.weight(1f))
                    Switch(checked = useUpper, onCheckedChange = { useUpper = it; regenerate() })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Numbers (0-9)", modifier = Modifier.weight(1f))
                    Switch(checked = useDigits, onCheckedChange = { useDigits = it; regenerate() })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Symbols (!@#\$%)", modifier = Modifier.weight(1f))
                    Switch(checked = useSymbols, onCheckedChange = { useSymbols = it; regenerate() })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onCopy(generated); onDismiss() }) {
                Text("Copy & Close")
            }
        },
        dismissButton = {
            TextButton(onClick = { regenerate() }) {
                Text("Regenerate")
            }
        }
    )
}

@Composable
private fun SetVaultPinDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Protect Vault with Master PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Set a 4+ character PIN or passphrase. Saved logins stay hidden & cannot be autofilled until unlocked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it; errorMsg = null },
                    label = { Text("New PIN (min 4 chars)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { confirmPin = it; errorMsg = null },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.labelSmall, color = DangerRose)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = pin.trim()
                    when {
                        trimmed.length < 4 -> errorMsg = "Use at least 4 characters"
                        trimmed != confirmPin.trim() -> errorMsg = "PINs do not match"
                        else -> onConfirm(trimmed)
                    }
                }
            ) {
                Text("Enable PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RemoveVaultPinDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Boolean
) {
    var currentPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove Master Vault PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter your current Master PIN to remove the vault lock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = currentPin,
                    onValueChange = { currentPin = it; errorMsg = null },
                    label = { Text("Current PIN") },
                    singleLine = true,
                    isError = errorMsg != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.labelSmall, color = DangerRose)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (onConfirm(currentPin)) {
                        onDismiss()
                    } else {
                        errorMsg = "Incorrect PIN"
                    }
                },
                enabled = currentPin.isNotBlank()
            ) {
                Text("Remove PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
