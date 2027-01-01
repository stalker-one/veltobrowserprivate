package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.WebExtensionFlags
import com.example.browser.WebViewPool
import com.example.model.PendingPasswordSavePrompt
import com.example.model.SavedPasswordItem
import com.example.model.ShieldBlockCategory
import com.example.model.VeltoPageError
import com.example.ui.components.CredentialVaultDialog
import com.example.ui.components.VeltoErrorOverlay
import com.example.ui.components.WebContentContextSheet
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun WebPageScreen(
    tabId: String,
    url: String,
    isIncognito: Boolean,
    isDesktopSite: Boolean,
    zoomPercent: Int,
    savedBundle: Bundle?,
    progressProvider: () -> Int,
    extensionFlags: WebExtensionFlags,
    showFindInPage: Boolean,
    findQuery: String,
    findActiveOrdinal: Int,
    findTotalMatches: Int,
    onFindQueryChange: (String) -> Unit,
    onFindStep: (Boolean) -> Unit,
    onCloseFindInPage: () -> Unit,
    matchingPasswords: List<SavedPasswordItem>,
    allSavedPasswords: List<SavedPasswordItem> = emptyList(),
    isVaultLocked: Boolean = false,
    isVaultPinEnabled: Boolean = false,
    isSystemLockEnabled: Boolean = false,
    isLoginFieldFocused: Boolean = false,
    pendingPasswordSavePrompt: PendingPasswordSavePrompt?,
    onSaveWebBundle: (Bundle) -> Unit,
    onMetadataUpdate: (title: String?, isLoading: Boolean, currentUrl: String?, progress: Int) -> Unit,
    onTrackerBlocked: (category: ShieldBlockCategory, host: String, bytesSaved: Long) -> Unit,
    onStartDownload: (url: String, fileName: String, mimeType: String) -> Unit,
    onCredentialsCaptured: (url: String, username: String, password: String) -> Unit,
    onLoginFieldFocused: (url: String, isPasswordField: Boolean) -> Unit = { _, _ -> },
    onUnlockVaultPin: (String) -> Boolean = { false },
    onUnlockVaultWithSystemLock: () -> Unit = {},
    onAutofillCredentials: (SavedPasswordItem) -> Unit,
    onAddOrUpdatePassword: (id: String?, siteName: String, siteUrl: String, username: String, password: String, notes: String) -> Unit = { _, _, _, _, _, _ -> },
    onDeletePassword: (String) -> Unit = {},
    onConfirmSavePassword: () -> Unit,
    onDismissSavePassword: () -> Unit,
    onOpenNewTab: (String) -> Unit = {},
    onOpenInIncognito: (String) -> Unit = {},
    onOpenInSplitView: (String) -> Unit = {},
    onSearchSelection: (String) -> Unit = {},
    onShowPageQr: () -> Unit = {},
    onGoBack: () -> Unit = {},
    onGoHome: () -> Unit = {},
    onOpenSpeedTest: () -> Unit = {},
    onShowToast: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val keyguardManager = remember(context) { context.getSystemService(KeyguardManager::class.java) }
    val isDeviceSecure = remember(keyguardManager) { keyguardManager?.isDeviceSecure == true }
    val latestFlags by rememberUpdatedState(extensionFlags)
    val latestMetadataCallback by rememberUpdatedState(onMetadataUpdate)
    val latestTrackerCallback by rememberUpdatedState(onTrackerBlocked)
    val latestDownloadCallback by rememberUpdatedState(onStartDownload)
    val latestCredentialsCallback by rememberUpdatedState(onCredentialsCaptured)
    val latestLoginFocusCallback by rememberUpdatedState(onLoginFieldFocused)
    val latestOpenNewTabCallback by rememberUpdatedState(onOpenNewTab)
    val latestSaveBundle by rememberUpdatedState(onSaveWebBundle)
    val clipboard = LocalClipboardManager.current
    var showAutofillMenu by remember { mutableStateOf(false) }
    var showUnlockDialog by remember { mutableStateOf(false) }
    var showVaultDialog by remember { mutableStateOf(false) }
    var pageError by remember(tabId) { mutableStateOf<VeltoPageError?>(null) }
    var unlockPinInput by remember { mutableStateOf("") }
    var unlockError by remember { mutableStateOf<String?>(null) }
    var showPinChars by remember { mutableStateOf(false) }
    var fullscreenCustomView by remember(tabId) { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember(tabId) { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingWebPermission by remember { mutableStateOf<PermissionRequest?>(null) }
    var activeContextHit by remember { mutableStateOf<WebViewPool.WebHitTestInfo?>(null) }
    var activeContextSelection by remember { mutableStateOf("") }
    var pullProgress by remember(tabId) { mutableFloatStateOf(0f) }
    var isPullRefreshing by remember(tabId) { mutableStateOf(false) }
    val density = LocalDensity.current
    val currentLoadProgress = progressProvider()
    val currentUrlState by rememberUpdatedState(url)

    LaunchedEffect(isPullRefreshing, currentLoadProgress) {
        if (!isPullRefreshing) return@LaunchedEffect
        if (currentLoadProgress >= 100) {
            delay(250)
            isPullRefreshing = false
            return@LaunchedEffect
        }
        delay(4500)
        isPullRefreshing = false
        if (progressProvider() in 1..99) {
            latestMetadataCallback(null, false, currentUrlState, 100)
        }
    }

    LaunchedEffect(tabId, currentLoadProgress) {
        if (currentLoadProgress in 1..99) {
            delay(8000)
            if (progressProvider() == currentLoadProgress) {
                latestMetadataCallback(null, false, currentUrlState, 100)
            }
        }
    }

    val openMultipleFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        pendingFileCallback = null
    }
    val openSingleFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        pendingFileCallback?.onReceiveValue(uri?.let { arrayOf(it) })
        pendingFileCallback = null
    }
    val webPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val req = pendingWebPermission
        pendingWebPermission = null
        if (req != null) {
            val allowed = buildList {
                if (req.resources.contains(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)) {
                    add(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)
                }
                if (req.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE) &&
                    results[Manifest.permission.CAMERA] == true
                ) {
                    add(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                }
                if (req.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE) &&
                    results[Manifest.permission.RECORD_AUDIO] == true
                ) {
                    add(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                }
            }
            if (allowed.isNotEmpty()) req.grant(allowed.toTypedArray()) else req.deny()
        }
    }

    val exitFullscreen: () -> Unit = {
        fullscreenCustomView = null
        val cb = fullscreenCallback
        fullscreenCallback = null
        cb?.onCustomViewHidden()
    }
    BackHandler(enabled = fullscreenCustomView != null) {
        exitFullscreen()
    }

    val deviceLockLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            showUnlockDialog = false
            unlockPinInput = ""
            unlockError = null
            onUnlockVaultWithSystemLock()
        }
    }
    val launchSystemLock: () -> Unit = {
        @Suppress("DEPRECATION")
        val intent = keyguardManager?.createConfirmDeviceCredentialIntent(
            "Unlock Velto Password Vault",
            "Verify your device PIN, pattern, or biometric to decrypt passwords"
        )
        if (intent != null) {
            deviceLockLauncher.launch(intent)
        } else {
            unlockError = "Device lock is not configured on this Android device."
        }
    }

    DisposableEffect(tabId) {
        onDispose {
            WebViewPool.saveTabState(tabId)?.let { bundle ->
                latestSaveBundle(bundle)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            WebLoadProgressBar(progressProvider = progressProvider)

            AnimatedVisibility(visible = showFindInPage, enter = fadeIn(), exit = fadeOut()) {
                FindInPageBar(
                    query = findQuery,
                    activeOrdinal = findActiveOrdinal,
                    totalMatches = findTotalMatches,
                    onQueryChange = onFindQueryChange,
                    onPrevious = { onFindStep(false) },
                    onNext = { onFindStep(true) },
                    onClose = onCloseFindInPage
                )
            }

            AnimatedVisibility(visible = pendingPasswordSavePrompt != null && !isIncognito) {
                pendingPasswordSavePrompt?.let { prompt ->
                    SavePasswordPromptBanner(
                        prompt = prompt,
                        onSave = onConfirmSavePassword,
                        onDismiss = onDismissSavePassword
                    )
                }
            }

            key(tabId) {
                val triggerPx = with(density) { 78.dp.toPx() }
                Box(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        factory = { context ->
                            val container = PullToRefreshWebContainer(
                                context = context,
                                triggerDistancePx = triggerPx,
                                isCurrentlyRefreshing = { isPullRefreshing },
                                onPullProgress = { fraction -> pullProgress = fraction },
                                onTriggerRefresh = {
                                    pullProgress = 0f
                                    isPullRefreshing = true
                                    pageError = null
                                    latestMetadataCallback(null, true, currentUrlState, 15)
                                    WebViewPool.reloadOrLoad(tabId, currentUrlState)
                                }
                            )
                            val childView = try {
                                val webView = WebViewPool.getOrCreate(
                                    context = context,
                                    tabId = tabId,
                                    initialUrl = url,
                                    savedBundle = savedBundle,
                                    isIncognito = isIncognito,
                                    isDesktopSite = isDesktopSite,
                                    zoomPercent = zoomPercent,
                                    extensionFlagsProvider = { latestFlags },
                                    onMetadataUpdate = { title, loading, currentUrl, progress ->
                                        latestMetadataCallback(title, loading, currentUrl, progress)
                                    },
                                    onTrackerBlocked = { category, host, bytesSaved ->
                                        latestTrackerCallback(category, host, bytesSaved)
                                    },
                                    onStartDownload = { dlUrl, fileName, mimeType ->
                                        latestDownloadCallback(dlUrl, fileName, mimeType)
                                    },
                                    onCredentialsCaptured = { pageUrl, username, password ->
                                        latestCredentialsCallback(pageUrl, username, password)
                                    },
                                    onLoginFieldFocused = { pageUrl, isPass ->
                                        latestLoginFocusCallback(pageUrl, isPass)
                                    },
                                    onPageError = { err ->
                                        pageError = err
                                    },
                                    onOpenNewTab = { newTabUrl ->
                                        latestOpenNewTabCallback(newTabUrl)
                                    },
                                    onFullscreenViewChanged = { customView, callback ->
                                        fullscreenCustomView = customView
                                        fullscreenCallback = callback
                                    },
                                    onShowFileChooser = { callback, params ->
                                        pendingFileCallback?.onReceiveValue(null)
                                        pendingFileCallback = callback
                                        val acceptTypes = params?.acceptTypes
                                            ?.mapNotNull { it?.trim()?.takeIf { t -> t.isNotBlank() && t != "*/*" } }
                                            ?.toTypedArray()
                                            ?.takeIf { it.isNotEmpty() }
                                            ?: arrayOf("*/*")
                                        val allowMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
                                        runCatching {
                                            if (allowMultiple) {
                                                openMultipleFilesLauncher.launch(acceptTypes)
                                            } else {
                                                openSingleFileLauncher.launch(acceptTypes)
                                            }
                                        }.onFailure {
                                            pendingFileCallback?.onReceiveValue(null)
                                            pendingFileCallback = null
                                        }.isSuccess
                                    },
                                    onWebPermissionRequest = { request ->
                                        val needsCamera = request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                                        val needsMic = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                                        val hasCamera = !needsCamera || ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                        val hasMic = !needsMic || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                        val runtimeNeeded = buildList {
                                            if (needsCamera && !hasCamera) add(Manifest.permission.CAMERA)
                                            if (needsMic && !hasMic) add(Manifest.permission.RECORD_AUDIO)
                                        }
                                        if (runtimeNeeded.isEmpty()) {
                                            request.grant(request.resources)
                                        } else {
                                            pendingWebPermission = request
                                            webPermissionLauncher.launch(runtimeNeeded.toTypedArray())
                                        }
                                    },
                                    onExternalIntent = { externalUri ->
                                        runCatching {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(externalUri)).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                        }.onFailure {
                                            onShowToast("No app available to open this link")
                                        }
                                    },
                                    onContextMenuRequested = { hitInfo ->
                                        WebViewPool.readSelectedText(tabId) { sel ->
                                            activeContextSelection = sel
                                            activeContextHit = hitInfo
                                        }
                                    }
                                )
                                (webView.parent as? ViewGroup)?.removeView(webView)
                                container.attachWebView(webView)
                                webView
                            } catch (_: Throwable) {
                                TextView(context).apply {
                                    text = "Android System WebView is unavailable or currently updating. Please retry in a moment."
                                    gravity = Gravity.CENTER
                                    setPadding(48, 48, 48, 48)
                                }
                            }
                            if (childView !is WebView) {
                                container.addView(
                                    childView,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                            container
                        },
                        update = { container ->
                            container.attachedWebView?.let { wv ->
                                WebViewPool.applySettingsIfChanged(
                                    webView = wv,
                                    isDesktopSite = isDesktopSite,
                                    zoomPercent = zoomPercent,
                                    extensions = latestFlags
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    val showIndicator = isPullRefreshing || pullProgress > 0.08f
                    if (showIndicator) {
                        val targetOffsetDp = if (isPullRefreshing) 16f else (pullProgress * 56f - 40f)
                        val animatedOffset by animateFloatAsState(
                            targetValue = targetOffsetDp,
                            label = "pull_refresh_offset"
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 1f),
                            shadowElevation = 6.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset { IntOffset(0, with(density) { animatedOffset.dp.toPx() }.roundToInt()) }
                                .size(40.dp)
                                .testTag("web_pull_to_refresh_indicator")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isPullRefreshing) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.5.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Pull to refresh",
                                        tint = if (pullProgress >= 1f) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .rotate(pullProgress * 270f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!isIncognito && isVaultLocked && isLoginFieldFocused) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        if (isSystemLockEnabled && !isVaultPinEnabled && isDeviceSecure) {
                            launchSystemLock()
                        } else {
                            unlockPinInput = ""
                            unlockError = null
                            showUnlockDialog = true
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.testTag("web_unlock_vault_fab")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = "Unlock Encrypted Vault", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Unlock Vault",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        } else if (!isIncognito && !isVaultLocked && matchingPasswords.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        if (matchingPasswords.size == 1) {
                            onAutofillCredentials(matchingPasswords.first())
                        } else {
                            showAutofillMenu = true
                        }
                    },
                    containerColor = if (isLoginFieldFocused) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (isLoginFieldFocused) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    modifier = Modifier.testTag("web_autofill_fab")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = "Autofill Password", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (matchingPasswords.size == 1) {
                                "Fill ${matchingPasswords.first().username.ifBlank { "Login" }}"
                            } else {
                                "Autofill (${matchingPasswords.size})"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                DropdownMenu(
                    expanded = showAutofillMenu,
                    onDismissRequest = { showAutofillMenu = false }
                ) {
                    matchingPasswords.forEach { entry ->
                        DropdownMenuItem(
                            text = { Text("${entry.username.ifBlank { "(no username)" }} · ${entry.siteName}") },
                            leadingIcon = { Icon(Icons.Filled.Key, null, modifier = Modifier.size(16.dp)) },
                            onClick = {
                                showAutofillMenu = false
                                onAutofillCredentials(entry)
                            }
                        )
                    }
                }
            }
        }

        // Branded Velto-Browser Error / 404 / Offline / SSL Warning Overlay (replaces Chromium default error pages)
        pageError?.let { activeErr ->
            VeltoErrorOverlay(
                error = activeErr,
                onRetry = {
                    pageError = null
                    WebViewPool.reloadOrLoad(tabId, activeErr.url.ifBlank { url })
                },
                onGoBack = {
                    pageError = null
                    onGoBack()
                },
                onGoHome = {
                    pageError = null
                    onGoHome()
                },
                onOpenSpeedTest = {
                    pageError = null
                    onOpenSpeedTest()
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Compact Credential Vault trigger pill on login fields (when no error page is covering viewport)
        if (pageError == null && !isIncognito && (isLoginFieldFocused || (!isVaultLocked && matchingPasswords.isNotEmpty()))) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = { showVaultDialog = true },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.testTag("web_open_vault_dialog_fab")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = if (isVaultLocked) Icons.Filled.Lock else Icons.Filled.Key,
                            contentDescription = "Open Encrypted Credential Vault",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isVaultLocked) "Vault" else "Vault (${allSavedPasswords.size})",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        // Fullscreen HTML5 video container overlay (YouTube, TikTok, Facebook, Instagram)
        fullscreenCustomView?.let { customView ->
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            (customView.parent as? ViewGroup)?.removeView(customView)
                            addView(
                                customView,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    },
                    onRelease = { container ->
                        container.removeAllViews()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    activeContextHit?.let { hit ->
        val linkCandidate = when {
            hit.isLink && hit.extra.startsWith("http", true) -> hit.extra
            hit.isEmail -> "mailto:${hit.extra}"
            hit.isPhone -> "tel:${hit.extra}"
            else -> null
        }
        val imageCandidate = if (hit.isImage && hit.extra.startsWith("http", true)) hit.extra else null
        WebContentContextSheet(
            pageUrl = url,
            linkUrl = linkCandidate,
            imageUrl = imageCandidate,
            selectedText = activeContextSelection.takeIf { it.isNotBlank() },
            onDismiss = { activeContextHit = null },
            onOpenInNewTab = onOpenNewTab,
            onOpenInIncognito = onOpenInIncognito,
            onOpenInSplitView = onOpenInSplitView,
            onCopyText = { text, toast ->
                clipboard.setText(AnnotatedString(text))
                onShowToast(toast)
            },
            onShareUrl = { shareTarget ->
                runCatching {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareTarget)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share Link"))
                }
            },
            onSearchSelection = onSearchSelection,
            onDownloadImage = { imgUrl ->
                val guessed = imgUrl.substringAfterLast('/').substringBefore('?').ifBlank { "velto_image.jpg" }
                onStartDownload(imgUrl, guessed, "image/*")
            },
            onShowPageQr = onShowPageQr,
            onReloadPage = { WebViewPool.reloadOrLoad(tabId, url) }
        )
    }

    if (showVaultDialog) {
        CredentialVaultDialog(
            currentUrl = url,
            matchingPasswords = matchingPasswords,
            allPasswords = allSavedPasswords,
            isVaultLocked = isVaultLocked,
            isVaultPinEnabled = isVaultPinEnabled,
            isSystemLockEnabled = isSystemLockEnabled,
            isDeviceSecure = isDeviceSecure,
            onUnlockPin = onUnlockVaultPin,
            onLaunchSystemLock = launchSystemLock,
            onAutofill = onAutofillCredentials,
            onSavePassword = onAddOrUpdatePassword,
            onDeletePassword = onDeletePassword,
            onShowToast = onShowToast,
            onDismiss = { showVaultDialog = false }
        )
    }

    if (showUnlockDialog) {
        AlertDialog(
            onDismissRequest = { showUnlockDialog = false },
            title = { Text("Unlock Password Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isVaultPinEnabled) {
                            "Enter your Master Vault PIN or verify with Device Lock to autofill saved logins."
                        } else {
                            "Verify with Device Lock to decrypt and autofill saved logins."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isVaultPinEnabled) {
                        OutlinedTextField(
                            value = unlockPinInput,
                            onValueChange = {
                                unlockPinInput = it
                                unlockError = null
                            },
                            label = { Text("Master PIN") },
                            singleLine = true,
                            isError = unlockError != null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            visualTransformation = if (showPinChars) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPinChars = !showPinChars }) {
                                    Icon(
                                        if (showPinChars) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "Toggle PIN visibility"
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("web_unlock_pin_input")
                        )
                    }
                    if (isSystemLockEnabled && isDeviceSecure) {
                        OutlinedButton(
                            onClick = launchSystemLock,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("web_unlock_system_lock_button")
                        ) {
                            Icon(Icons.Filled.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock with Device Lock")
                        }
                    }
                    if (unlockError != null) {
                        Text(
                            text = unlockError!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                if (isVaultPinEnabled) {
                    Button(
                        onClick = {
                            if (onUnlockVaultPin(unlockPinInput)) {
                                showUnlockDialog = false
                                unlockPinInput = ""
                                unlockError = null
                            } else {
                                unlockError = "Incorrect Vault PIN"
                            }
                        },
                        enabled = unlockPinInput.isNotBlank(),
                        modifier = Modifier.testTag("web_unlock_pin_confirm")
                    ) {
                        Text("Unlock")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlockDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun FindInPageBar(
    query: String,
    activeOrdinal: Int,
    totalMatches: Int,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("find_in_page_bar")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onNext() }),
                decorationBox = { inner ->
                    if (query.isEmpty()) {
                        Text(
                            "Find in page...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    inner()
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("find_in_page_input")
            )
            if (query.isNotBlank()) {
                Text(
                    text = "$activeOrdinal/$totalMatches",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
            IconButton(onClick = onPrevious, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onNext, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize().testTag("find_in_page_close")) {
                Icon(Icons.Filled.Close, contentDescription = "Close find bar", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SavePasswordPromptBanner(
    prompt: PendingPasswordSavePrompt,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("save_password_prompt_banner")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                Icons.Filled.Key,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (prompt.isUpdate) {
                        "Update password for ${prompt.domain}?"
                    } else {
                        "Save password for ${prompt.domain}?"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (prompt.username.isNotBlank()) {
                    Text(
                        text = prompt.username,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            TextButton(onClick = onDismiss) {
                Text("Never")
            }
            Button(
                onClick = onSave,
                modifier = Modifier.testTag("confirm_save_password_button")
            ) {
                Text(if (prompt.isUpdate) "Update" else "Save")
            }
        }
    }
}

@Composable
private fun WebLoadProgressBar(
    progressProvider: () -> Int
) {
    val loadProgress = progressProvider()
    if (loadProgress in 1..99) {
        LinearProgressIndicator(
            progress = { loadProgress / 100f },
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .testTag("web_load_progress_bar")
        )
    }
}

/**
 * Robust FrameLayout wrapper that detects single-finger pull-down gestures ONLY when
 * the child WebView is already scrolled to the very top (scrollY == 0 and !canScrollVertically(-1)),
 * and no active text selection, editable field, long-press, or scrolled nested container owns the gesture.
 */
private class PullToRefreshWebContainer(
    context: Context,
    private val triggerDistancePx: Float,
    private val isCurrentlyRefreshing: () -> Boolean,
    private val onPullProgress: (Float) -> Unit,
    private val onTriggerRefresh: () -> Unit
) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong()
    var attachedWebView: WebView? = null
        private set

    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var startX = 0f
    private var startY = 0f
    private var downTimeMs = 0L
    private var trackingPull = false
    private var isPulling = false
    private var cancelDispatchedToChild = false
    private var blockedByWebContent = false
    private var probeGeneration = 0

    fun attachWebView(webView: WebView) {
        attachedWebView = webView
        removeAllViews()
        addView(
            webView,
            LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun probeNestedScrollOrSelection(wv: WebView, touchX: Float, touchY: Float) {
        val gen = ++probeGeneration
        blockedByWebContent = false
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val cssX = (touchX / density).toInt()
        val cssY = (touchY / density).toInt()
        val script = """
            (function(){
              try {
                var sel = window.getSelection ? window.getSelection() : null;
                if (sel && sel.toString().length > 0) return true;
                var el = document.elementFromPoint($cssX, $cssY);
                while (el && el !== document.body && el !== document.documentElement) {
                  var tag = (el.tagName || '').toLowerCase();
                  if (tag === 'input' || tag === 'textarea' || tag === 'select' || el.isContentEditable) return true;
                  var st = window.getComputedStyle(el);
                  var oy = st ? st.overflowY : '';
                  if ((oy === 'auto' || oy === 'scroll' || oy === 'overlay') && el.scrollTop > 1) return true;
                  el = el.parentElement;
                }
                return false;
              } catch(e) { return false; }
            })();
        """.trimIndent()
        runCatching {
            wv.evaluateJavascript(script) { result ->
                if (gen == probeGeneration && result == "true") {
                    blockedByWebContent = true
                    if (!isPulling) {
                        trackingPull = false
                    }
                }
            }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val wv = attachedWebView
        if (wv == null || isCurrentlyRefreshing()) {
            resetPull()
            return super.dispatchTouchEvent(ev)
        }
        // Never hijack desktop mouse drags / right-drag gestures or trackpad selection
        if (ev.pointerCount > 0 && ev.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) {
            resetPull()
            return super.dispatchTouchEvent(ev)
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = ev.getPointerId(0)
                startX = ev.x
                startY = ev.y
                downTimeMs = ev.eventTime
                isPulling = false
                cancelDispatchedToChild = false
                trackingPull = wv.scrollY <= 0 && !wv.canScrollVertically(-1)
                if (trackingPull) {
                    probeNestedScrollOrSelection(wv, ev.x, ev.y)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch (pinch zoom) — immediately release pull tracking to WebView
                resetPull()
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val liftedPointerId = ev.getPointerId(ev.actionIndex)
                if (liftedPointerId == activePointerId) {
                    resetPull()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (trackingPull && activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    val idx = ev.findPointerIndex(activePointerId)
                    if (idx < 0) {
                        resetPull()
                    } else {
                        val dx = ev.getX(idx) - startX
                        val dy = ev.getY(idx) - startY
                        if (!isPulling) {
                            val heldTooLong = (ev.eventTime - downTimeMs) >= longPressTimeoutMs
                            if (blockedByWebContent || heldTooLong ||
                                dy < -touchSlop ||
                                kotlin.math.abs(dx) > kotlin.math.abs(dy) * 0.85f
                            ) {
                                trackingPull = false
                            } else if (dy > touchSlop * 2f && wv.scrollY <= 0 && !wv.canScrollVertically(-1)) {
                                isPulling = true
                                if (!cancelDispatchedToChild) {
                                    cancelDispatchedToChild = true
                                    val cancelEv = MotionEvent.obtain(ev).apply {
                                        action = MotionEvent.ACTION_CANCEL
                                    }
                                    super.dispatchTouchEvent(cancelEv)
                                    cancelEv.recycle()
                                }
                            }
                        }
                        if (isPulling) {
                            val effectiveDy = (dy - touchSlop * 2f).coerceAtLeast(0f)
                            val fraction = (effectiveDy * 0.55f / triggerDistancePx).coerceIn(0f, 1.35f)
                            onPullProgress(fraction)
                            return true
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isPulling) {
                    val idx = if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                        ev.findPointerIndex(activePointerId)
                    } else -1
                    val dy = if (idx >= 0) ev.getY(idx) - startY else 0f
                    val effectiveDy = (dy - touchSlop * 2f).coerceAtLeast(0f)
                    val fraction = effectiveDy * 0.55f / triggerDistancePx
                    val shouldRefresh = ev.actionMasked == MotionEvent.ACTION_UP && fraction >= 1f
                    resetPull(notifyReset = !shouldRefresh)
                    if (shouldRefresh) {
                        onTriggerRefresh()
                    }
                    return true
                }
                resetPull()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun resetPull(notifyReset: Boolean = true) {
        if (isPulling && notifyReset) {
            onPullProgress(0f)
        }
        activePointerId = MotionEvent.INVALID_POINTER_ID
        trackingPull = false
        isPulling = false
        cancelDispatchedToChild = false
        blockedByWebContent = false
    }
}
