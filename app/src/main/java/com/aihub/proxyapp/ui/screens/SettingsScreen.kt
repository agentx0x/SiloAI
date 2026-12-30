package com.aihub.proxyapp.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.webkit.WebViewCompat
import com.aihub.proxyapp.BuildConfig
import com.aihub.proxyapp.model.AppSettings
import com.aihub.proxyapp.model.ThemeMode
import com.aihub.proxyapp.model.WebViewRenderMode
import com.aihub.proxyapp.proxy.ProxyManager
import com.aihub.proxyapp.security.SecurityUtils
import com.aihub.proxyapp.ui.theme.AmberWarningBg
import com.aihub.proxyapp.ui.theme.AmberWarningText
import com.aihub.proxyapp.ui.theme.EmeraldSoft
import com.aihub.proxyapp.ui.theme.EmeraldStatus
import com.aihub.proxyapp.ui.theme.ErrorRed
import com.aihub.proxyapp.ui.theme.ErrorRedSoft
import com.aihub.proxyapp.ui.theme.RoyalBlue
import kotlin.math.roundToInt

private enum class BackupScope(val label: String, val fileName: String) {
    FULL("Full backup", "siloai-backup.json"),
    PROXIES("Proxies only", "siloai-proxies.json"),
    PROMPTS("Templates only", "siloai-templates.json"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    proxyManager: ProxyManager,
    settings: AppSettings,
    isEncryptedStorage: Boolean,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onUpdateSettingsDebounced: ((AppSettings) -> AppSettings) -> Unit,
    onExportRedactedJson: () -> String,
    onExportFullSnapshotJson: () -> String,
    onExportProxiesOnlyJson: () -> String,
    onExportPromptsOnlyJson: () -> String,
    onImportSnapshotJson: (String) -> Result<Unit>,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val multiProfileSupported = remember { proxyManager.isMultiProfileSupported }
    val proxyOverrideSupported = remember { proxyManager.isProxyOverrideSupported }
    val biometricHardwareAvailable = remember(context) {
        BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
    }
    val webViewPackageInfo = remember(context) {
        try {
            val pkg = WebViewCompat.getCurrentWebViewPackage(context)
            if (pkg != null) "${pkg.packageName} (${pkg.versionName})" else "Unavailable"
        } catch (_: Throwable) {
            "Unavailable"
        }
    }

    var copiedFeedback by remember { mutableStateOf<String?>(null) }
    var lastExportPreview by remember { mutableStateOf<String?>(null) }

    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showExportBackupDialog by remember { mutableStateOf(false) }
    var showImportBackupDialog by remember { mutableStateOf(false) }
    var qrPreviewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var pendingFileExportPayload by remember { mutableStateOf<String?>(null) }
    var importedFilePayload by remember { mutableStateOf<String?>(null) }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val payload = pendingFileExportPayload
        pendingFileExportPayload = null
        if (uri != null && payload != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                copiedFeedback = "Backup saved."
            }.onFailure {
                copiedFeedback = "Could not save backup: ${it.message}"
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { text ->
                if (!text.isNullOrBlank()) {
                    importedFilePayload = text
                    showImportBackupDialog = true
                }
            }.onFailure {
                copiedFeedback = "Could not read backup file: ${it.message}"
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Appearance
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = {
                                    onUpdateSettings { it.copy(themeMode = mode) }
                                },
                                label = { Text(mode.displayName) },
                            )
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Text zoom",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${settings.webViewTextZoom}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = settings.webViewTextZoom.toFloat(),
                            onValueChange = { v ->
                                val rounded = (v / 5f).roundToInt() * 5
                                onUpdateSettingsDebounced { it.copy(webViewTextZoom = rounded.coerceIn(80, 140)) }
                            },
                            valueRange = 80f..140f,
                            steps = 11,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Renderer",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WebViewRenderMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.webViewRenderMode == mode,
                                    onClick = {
                                        onUpdateSettings { it.copy(webViewRenderMode = mode) }
                                    },
                                    label = { Text(mode.displayName) },
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Sound and haptics",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.soundAndHapticsEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(soundAndHapticsEnabled = enabled) }
                            },
                        )
                    }
                }
            }
        }

        // Privacy & App Lock
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Privacy and lock",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Text(
                        text = if (settings.isPinEnabled) {
                            "PIN lock is active."
                        } else {
                            "Require a 4-digit PIN to open SiloAI."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showPinSetupDialog = true },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(if (settings.isPinEnabled) "Change PIN" else "Set PIN")
                        }
                        if (settings.isPinEnabled) {
                            TextButton(
                                onClick = {
                                    onUpdateSettings {
                                        it.copy(
                                            pinHash = null,
                                            pinSalt = null,
                                            biometricEnabled = false,
                                            lockOnResume = false,
                                        )
                                    }
                                    copiedFeedback = "PIN lock removed."
                                },
                            ) {
                                Text(
                                    text = "Remove PIN",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (settings.isPinEnabled) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Biometric unlock",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (!biometricHardwareAvailable) {
                                    Text(
                                        text = "Not enrolled on this device",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = settings.biometricEnabled && biometricHardwareAvailable,
                                enabled = biometricHardwareAvailable,
                                onCheckedChange = { enabled ->
                                    onUpdateSettings { it.copy(biometricEnabled = enabled) }
                                },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Lock on background",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = settings.lockOnResume,
                                onCheckedChange = { enabled ->
                                    onUpdateSettings { it.copy(lockOnResume = enabled) }
                                },
                            )
                        }

                        if (settings.lockOnResume) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Auto-lock delay",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val delays = listOf(0 to "Immediate", 60 to "1 min", 300 to "5 min")
                                    delays.forEach { (sec, label) ->
                                        FilterChip(
                                            selected = settings.lockTimeoutSeconds == sec,
                                            onClick = {
                                                onUpdateSettings { it.copy(lockTimeoutSeconds = sec) }
                                            },
                                            label = { Text(label) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Hide screen in recent apps",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.blockScreenshots,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(blockScreenshots = enabled) }
                            },
                        )
                    }
                }
            }
        }

        // Backup & Sync
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Backup and sync",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Text(
                        text = "Move your accounts, proxies, and notes between devices with an encrypted backup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { showExportBackupDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export")
                        }

                        OutlinedButton(
                            onClick = {
                                importedFilePayload = null
                                showImportBackupDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import")
                        }
                    }

                    TextButton(
                        onClick = {
                            val json = onExportRedactedJson()
                            clipboard.setText(AnnotatedString(json))
                            lastExportPreview = json
                            copiedFeedback = "Redacted config copied."
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy redacted config")
                    }

                    if (copiedFeedback != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldSoft,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = copiedFeedback!!,
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldStatus,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }

                    lastExportPreview?.let { preview ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = preview.take(1000) + if (preview.length > 1000) "\n..." else "",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        }

        // Device Capabilities
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Device capabilities",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    CapabilityRow(
                        label = "Profile isolation",
                        statusText = if (multiProfileSupported) "Active" else "Fallback",
                        isException = !multiProfileSupported,
                        isError = false,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    CapabilityRow(
                        label = "Proxy routing",
                        statusText = if (proxyOverrideSupported) "Supported" else "Unsupported",
                        isException = !proxyOverrideSupported,
                        isError = !proxyOverrideSupported,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    CapabilityRow(
                        label = "Encrypted storage",
                        statusText = if (isEncryptedStorage) "Active" else "Fallback",
                        isException = !isEncryptedStorage,
                        isError = false,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "WebView engine",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = webViewPackageInfo,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Text(
                        text = "SiloAI ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (showPinSetupDialog) {
        PinSetupDialog(
            onDismiss = { showPinSetupDialog = false },
            onPinConfirmed = { pin ->
                val salt = SecurityUtils.generateSaltHex()
                val hash = SecurityUtils.hashPin(pin, salt)
                onUpdateSettings { it.copy(pinSalt = salt, pinHash = hash) }
                showPinSetupDialog = false
                copiedFeedback = "PIN saved."
            },
        )
    }

    if (showExportBackupDialog) {
        var passphrase by remember { mutableStateOf("") }
        var exportScope by remember { mutableStateOf(BackupScope.FULL) }
        var exportError by remember { mutableStateOf<String?>(null) }

        fun exportJsonForScope(): String = when (exportScope) {
            BackupScope.FULL -> onExportFullSnapshotJson()
            BackupScope.PROXIES -> onExportProxiesOnlyJson()
            BackupScope.PROMPTS -> onExportPromptsOnlyJson()
        }

        AlertDialog(
            onDismissRequest = { showExportBackupDialog = false },
            title = { Text("Export backup") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BackupScope.entries.forEach { scopeItem ->
                            FilterChip(
                                selected = exportScope == scopeItem,
                                onClick = { exportScope = scopeItem },
                                label = { Text(scopeItem.label) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = {
                            passphrase = it
                            exportError = null
                        },
                        label = { Text("Passphrase") },
                        placeholder = { Text("At least 4 characters") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (exportError != null) {
                        Text(exportError!!, style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                SecurityUtils.encryptBackup(exportJsonForScope(), passphrase).fold(
                                    onSuccess = { encrypted ->
                                        clipboard.setText(AnnotatedString(encrypted))
                                        copiedFeedback = "Encrypted backup copied."
                                        showExportBackupDialog = false
                                    },
                                    onFailure = { exportError = it.message },
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy")
                        }
                        OutlinedButton(
                            onClick = {
                                SecurityUtils.encryptBackup(exportJsonForScope(), passphrase).fold(
                                    onSuccess = { encrypted ->
                                        val qr = SecurityUtils.generateQrBitmap(encrypted)
                                        if (qr != null) {
                                            qrPreviewBitmap = qr
                                            showExportBackupDialog = false
                                        } else {
                                            exportError = "Backup is too large for a QR code. Use Save file or Copy."
                                        }
                                    },
                                    onFailure = { exportError = it.message },
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Show QR")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        SecurityUtils.encryptBackup(exportJsonForScope(), passphrase).fold(
                            onSuccess = { encrypted ->
                                pendingFileExportPayload = encrypted
                                showExportBackupDialog = false
                                saveBackupLauncher.launch(exportScope.fileName)
                            },
                            onFailure = { exportError = it.message },
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
                ) {
                    Text("Save file")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportBackupDialog = false }) { Text("Cancel") }
            },
        )
    }

    qrPreviewBitmap?.let { bmp ->
        AlertDialog(
            onDismissRequest = { qrPreviewBitmap = null },
            title = { Text("Backup QR code") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .background(Color.White, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    ) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Encrypted backup QR code",
                            modifier = Modifier.size(220.dp),
                        )
                    }
                    Text(
                        text = "Scan on another device, then paste the text into Import.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { qrPreviewBitmap = null }) { Text("Close") }
            },
        )
    }

    if (showImportBackupDialog) {
        var bundleInput by remember(importedFilePayload) { mutableStateOf(importedFilePayload.orEmpty()) }
        var passphrase by remember { mutableStateOf("") }
        var importError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showImportBackupDialog = false },
            title = { Text("Import backup") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            showImportBackupDialog = false
                            openBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Choose backup file")
                    }
                    OutlinedTextField(
                        value = bundleInput,
                        onValueChange = {
                            bundleInput = it
                            importError = null
                        },
                        label = { Text("Backup text") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = {
                            passphrase = it
                            importError = null
                        },
                        label = { Text("Passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (importError != null) {
                        Text(importError!!, style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (bundleInput.isBlank()) {
                            importError = "Choose a file or paste backup text first."
                            return@Button
                        }
                        SecurityUtils.decryptBackup(bundleInput, passphrase).fold(
                            onSuccess = { plainJson ->
                                onImportSnapshotJson(plainJson).fold(
                                    onSuccess = {
                                        showImportBackupDialog = false
                                        importedFilePayload = null
                                        copiedFeedback = "Backup restored."
                                    },
                                    onFailure = { importError = "Invalid backup data: ${it.message}" },
                                )
                            },
                            onFailure = { importError = it.message },
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
                ) {
                    Text("Restore backup")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportBackupDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun PinSetupDialog(
    onDismiss: () -> Unit,
    onPinConfirmed: (String) -> Unit,
) {
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set PIN") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = pin1,
                    onValueChange = {
                        pin1 = it.filter { ch -> ch.isDigit() }.take(4)
                        error = null
                    },
                    label = { Text("4-digit PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pin2,
                    onValueChange = {
                        pin2 = it.filter { ch -> ch.isDigit() }.take(4)
                        error = null
                    },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pin1.length != 4 -> error = "PIN must be 4 digits."
                        pin1 != pin2 -> error = "PINs do not match."
                        else -> onPinConfirmed(pin1)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
            ) {
                Text("Save PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun CapabilityRow(
    label: String,
    statusText: String,
    isException: Boolean,
    isError: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        if (isException) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isError) ErrorRedSoft else AmberWarningBg,
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isError) ErrorRed else AmberWarningText,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        } else {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
