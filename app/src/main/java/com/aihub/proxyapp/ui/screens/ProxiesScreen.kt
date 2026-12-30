package com.aihub.proxyapp.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyPool
import com.aihub.proxyapp.model.ProxyProtocol
import com.aihub.proxyapp.model.ProxyProviderPreset
import com.aihub.proxyapp.proxy.ProxyManager
import com.aihub.proxyapp.proxy.ProxyTester
import com.aihub.proxyapp.proxy.SessionRotator
import com.aihub.proxyapp.ui.FeedbackHelper
import com.aihub.proxyapp.ui.theme.EmeraldStatus
import com.aihub.proxyapp.ui.theme.ErrorRed
import com.aihub.proxyapp.ui.theme.ErrorRedSoft
import com.aihub.proxyapp.ui.theme.RoyalBlue
import kotlinx.coroutines.launch

@Composable
fun ProxiesScreen(
    proxies: List<ProxyConfig>,
    proxyPools: List<ProxyPool>,
    soundAndHapticsEnabled: Boolean,
    onAddProxy: (ProxyConfig) -> Unit,
    onAddProxiesBulk: (List<ProxyConfig>) -> Unit,
    onUpdateProxy: (ProxyConfig) -> Unit,
    onDeleteProxy: (String) -> Unit,
    onAddPool: (ProxyPool) -> Unit,
    onUpdatePool: (ProxyPool) -> Unit,
    onDeletePool: (String) -> Unit,
    onProxyTestCompleted: (proxyId: String, exitIp: String?, latencyMs: Long?, country: String?, isp: String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showCreateProxyDialog by remember { mutableStateOf(false) }
    var showBulkImportDialog by remember { mutableStateOf(false) }
    var editingProxy by remember { mutableStateOf<ProxyConfig?>(null) }
    var proxyPendingDelete by remember { mutableStateOf<ProxyConfig?>(null) }

    var showCreatePoolDialog by remember { mutableStateOf(false) }
    var editingPool by remember { mutableStateOf<ProxyPool?>(null) }
    var poolPendingDelete by remember { mutableStateOf<ProxyPool?>(null) }

    val testingIds = remember { mutableStateMapOf<String, Boolean>() }
    val testErrors = remember { mutableStateMapOf<String, String>() }
    var isBatchTesting by remember { mutableStateOf(false) }
    var batchProgressText by remember { mutableStateOf<String?>(null) }
    var sortByFastest by remember { mutableStateOf(false) }

    val proxyById = remember(proxies) { proxies.associateBy { it.id } }
    val displayedProxies = remember(proxies, sortByFastest) {
        if (!sortByFastest) proxies else proxies.sortedBy { it.lastLatencyMs ?: Long.MAX_VALUE }
    }
    val hasAnyTestedLatency = remember(proxies) { proxies.any { it.lastLatencyMs != null } }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Proxies",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { showCreateProxyDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RoyalBlue,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add proxy")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            onClick = { showBulkImportDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text("Bulk import", style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        if (proxies.isNotEmpty()) {
                            Surface(
                                onClick = {
                                    if (!isBatchTesting) {
                                        isBatchTesting = true
                                        scope.launch {
                                            var passed = 0
                                            proxies.forEachIndexed { idx, proxy ->
                                                batchProgressText = "Testing ${idx + 1} of ${proxies.size}: ${proxy.name}"
                                                testingIds[proxy.id] = true
                                                testErrors.remove(proxy.id)
                                                val result = ProxyTester.testProxy(proxy)
                                                testingIds[proxy.id] = false
                                                if (result.success) {
                                                    passed++
                                                    onProxyTestCompleted(
                                                        proxy.id,
                                                        result.exitIp,
                                                        result.latencyMs,
                                                        result.country,
                                                        result.isp,
                                                    )
                                                } else {
                                                    testErrors[proxy.id] = result.error ?: "Failed"
                                                }
                                            }
                                            batchProgressText = "$passed of ${proxies.size} proxies healthy"
                                            isBatchTesting = false
                                            FeedbackHelper.triggerSuccess(context, soundAndHapticsEnabled)
                                        }
                                    }
                                },
                                enabled = !isBatchTesting,
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (isBatchTesting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Text("Testing...", style = MaterialTheme.typography.labelLarge)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Speed,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Text("Test all", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }

                            Surface(
                                onClick = { showCreatePoolDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Hub,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text("New pool", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }

                    if (batchProgressText != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = batchProgressText!!,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            // Failover Proxy Pools section
            if (proxyPools.isNotEmpty()) {
                item {
                    Text(
                        text = "Pools",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                items(proxyPools, key = { "pool_${it.id}" }) { pool ->
                    val resolvedNames = pool.proxyIds.mapNotNull { proxyById[it]?.name }
                    Surface(
                        onClick = { editingPool = pool },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = pool.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (resolvedNames.isEmpty()) {
                                        "No active nodes"
                                    } else {
                                        resolvedNames.joinToString(", ")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { editingPool = pool }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit pool",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(onClick = { poolPendingDelete = pool }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete pool",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Endpoints header & latency sort when relevant
            if ((proxyPools.isNotEmpty() || hasAnyTestedLatency) && proxies.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Endpoints",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (hasAnyTestedLatency) {
                            FilterChip(
                                selected = sortByFastest,
                                onClick = { sortByFastest = !sortByFastest },
                                label = { Text("Fastest") },
                            )
                        }
                    }
                }
            }

            if (proxies.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Route AI accounts through their own IP address",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Add HTTP/S or SOCKS5 proxies to test exit location and latency, rotate sticky sessions, and build failover pools.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = { showCreateProxyDialog = true },
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text("Add proxy")
                                }
                                TextButton(
                                    onClick = { showBulkImportDialog = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                ) {
                                    Text("Bulk import")
                                }
                            }
                        }
                    }
                }
            } else {
                items(displayedProxies, key = { it.id }) { proxy ->
                    val isTesting = testingIds[proxy.id] == true
                    val errorMsg = testErrors[proxy.id]

                    ProxyCard(
                        proxy = proxy,
                        isTesting = isTesting,
                        errorMsg = errorMsg,
                        onTest = {
                            if (!isTesting) {
                                testingIds[proxy.id] = true
                                testErrors.remove(proxy.id)
                                scope.launch {
                                    val result = ProxyTester.testProxy(proxy)
                                    testingIds[proxy.id] = false
                                    if (result.success) {
                                        onProxyTestCompleted(
                                            proxy.id,
                                            result.exitIp,
                                            result.latencyMs,
                                            result.country,
                                            result.isp,
                                        )
                                        FeedbackHelper.triggerSuccess(context, soundAndHapticsEnabled)
                                    } else {
                                        testErrors[proxy.id] = result.error ?: "Proxy test failed"
                                        FeedbackHelper.triggerError(context, soundAndHapticsEnabled)
                                    }
                                }
                            }
                        },
                        onRotateIp = {
                            val rotated = SessionRotator.rotateSession(proxy)
                            onUpdateProxy(rotated)
                            testErrors.remove(proxy.id)
                            FeedbackHelper.triggerTap(context, soundAndHapticsEnabled)
                        },
                        onEdit = { editingProxy = proxy },
                        onDelete = { proxyPendingDelete = proxy },
                    )
                }
            }
        }
    }

    if (showCreateProxyDialog) {
        ProxyEditorDialog(
            initialProxy = null,
            onDismiss = { showCreateProxyDialog = false },
            onSave = { created ->
                onAddProxy(created)
                showCreateProxyDialog = false
            },
        )
    }

    if (showBulkImportDialog) {
        BulkProxyImportDialog(
            onDismiss = { showBulkImportDialog = false },
            onImport = { imported ->
                onAddProxiesBulk(imported)
                batchProgressText = "Imported ${imported.size} proxies."
                showBulkImportDialog = false
            },
        )
    }

    editingProxy?.let { target ->
        ProxyEditorDialog(
            initialProxy = target,
            onDismiss = { editingProxy = null },
            onSave = { updated ->
                onUpdateProxy(updated)
                editingProxy = null
            },
        )
    }

    if (showCreatePoolDialog) {
        ProxyPoolEditorDialog(
            initialPool = null,
            proxies = proxies,
            onDismiss = { showCreatePoolDialog = false },
            onSave = { created ->
                onAddPool(created)
                showCreatePoolDialog = false
            },
        )
    }

    editingPool?.let { target ->
        ProxyPoolEditorDialog(
            initialPool = target,
            proxies = proxies,
            onDismiss = { editingPool = null },
            onSave = { updated ->
                onUpdatePool(updated)
                editingPool = null
            },
        )
    }

    proxyPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { proxyPendingDelete = null },
            title = { Text("Delete proxy?") },
            text = {
                Text("Delete \"${target.name}\"? Accounts using it will switch to a direct connection.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteProxy(target.id)
                        proxyPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                ) {
                    Text("Delete proxy")
                }
            },
            dismissButton = {
                TextButton(onClick = { proxyPendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    poolPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { poolPendingDelete = null },
            title = { Text("Delete pool?") },
            text = {
                Text("Delete \"${target.name}\"? Accounts using it will switch to a direct connection.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePool(target.id)
                        poolPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                ) {
                    Text("Delete pool")
                }
            },
            dismissButton = {
                TextButton(onClick = { poolPendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun ProxyCard(
    proxy: ProxyConfig,
    isTesting: Boolean,
    errorMsg: String?,
    onTest: () -> Unit,
    onRotateIp: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        onClick = onEdit,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = proxy.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = proxy.protocol.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = proxy.hostPort,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit proxy",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete proxy",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (proxy.lastTestedIp != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = proxy.lastTestedIp,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                            color = EmeraldStatus,
                        )
                        Text(
                            text = "${proxy.lastLatencyMs ?: 0} ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val geoSummary = listOfNotNull(
                        proxy.lastCountry?.takeIf { it.isNotBlank() },
                        proxy.lastIsp?.takeIf { it.isNotBlank() },
                    ).joinToString(", ")
                    if (geoSummary.isNotBlank()) {
                        Text(
                            text = geoSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (errorMsg != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ErrorRedSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorRed,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onTest,
                    enabled = !isTesting,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Testing...")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.NetworkCheck,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test IP")
                    }
                }

                if (SessionRotator.canRotate(proxy)) {
                    TextButton(
                        onClick = onRotateIp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Autorenew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Rotate IP")
                    }
                }
            }
        }
    }
}

@Composable
private fun BulkProxyImportDialog(
    onDismiss: () -> Unit,
    onImport: (List<ProxyConfig>) -> Unit,
) {
    var rawText by remember { mutableStateOf("") }
    var namePrefix by remember { mutableStateOf("Proxy") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsed = remember(rawText) { ProxyManager.parseBulkProxyList(rawText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bulk import proxies") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = namePrefix,
                    onValueChange = { namePrefix = it },
                    label = { Text("Name prefix") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rawText,
                    onValueChange = {
                        rawText = it
                        errorMsg = null
                    },
                    label = { Text("Proxy list (one per line)") },
                    placeholder = { Text("host:port:user:pass\nsocks5://user:pass@host:port") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (rawText.isNotBlank()) {
                    Text(
                        text = if (parsed.isNotEmpty()) {
                            "${parsed.size} valid proxies ready to import."
                        } else {
                            "No valid proxy lines detected."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (parsed.isNotEmpty()) EmeraldStatus else ErrorRed,
                    )
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsed.isEmpty()) {
                        errorMsg = "Paste at least one valid proxy line."
                        return@Button
                    }
                    val prefix = namePrefix.trim().ifBlank { "Proxy" }
                    val configs = parsed.mapIndexed { idx, p ->
                        ProxyConfig(
                            name = "$prefix ${idx + 1}",
                            preset = ProxyProviderPreset.CUSTOM,
                            protocol = p.protocol,
                            host = p.host,
                            port = p.port,
                            username = p.username,
                            password = p.password,
                        )
                    }
                    onImport(configs)
                },
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
            ) {
                Text(if (parsed.isEmpty()) "Import" else "Import ${parsed.size}")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProxyEditorDialog(
    initialProxy: ProxyConfig?,
    onDismiss: () -> Unit,
    onSave: (ProxyConfig) -> Unit,
) {
    var preset by remember { mutableStateOf(initialProxy?.preset ?: ProxyProviderPreset.OXYLABS) }
    var protocol by remember { mutableStateOf(initialProxy?.protocol ?: ProxyProtocol.HTTP) }
    var name by remember { mutableStateOf(initialProxy?.name ?: "") }
    var smartPaste by remember { mutableStateOf("") }
    var smartPasteFeedback by remember { mutableStateOf<String?>(null) }
    var host by remember { mutableStateOf(initialProxy?.host ?: preset.defaultHost) }
    var portText by remember { mutableStateOf((initialProxy?.port ?: preset.defaultPort).toString()) }
    var username by remember { mutableStateOf(initialProxy?.username ?: "") }
    var password by remember { mutableStateOf(initialProxy?.password ?: "") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialProxy == null) "Add proxy" else "Edit proxy")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Protocol",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProxyProtocol.entries.forEach { proto ->
                        FilterChip(
                            selected = protocol == proto,
                            onClick = { protocol = proto },
                            label = { Text(proto.displayName) },
                        )
                    }
                }

                Text(
                    text = "Provider",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ProxyProviderPreset.entries.forEach { item ->
                        FilterChip(
                            selected = preset == item,
                            onClick = {
                                preset = item
                                if (item.defaultHost.isNotBlank()) {
                                    host = item.defaultHost
                                }
                                portText = item.defaultPort.toString()
                                if (name.isBlank()) {
                                    name = item.displayName
                                }
                                validationError = null
                            },
                            label = { Text(item.displayName) },
                        )
                    }
                }

                // Quick paste row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = smartPaste,
                        onValueChange = {
                            smartPaste = it
                            smartPasteFeedback = null
                        },
                        label = { Text("Paste proxy string") },
                        placeholder = { Text("host:port:user:pass") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val parsed = ProxyManager.parseProxyString(smartPaste)
                            if (parsed != null) {
                                host = parsed.host
                                portText = parsed.port.toString()
                                username = parsed.username
                                password = parsed.password
                                protocol = parsed.protocol
                                if (name.isBlank()) {
                                    name = "${preset.displayName} (${parsed.host})"
                                }
                                smartPasteFeedback = "Parsed ${parsed.host}:${parsed.port}"
                                validationError = null
                            } else {
                                smartPasteFeedback = "Could not parse proxy format"
                            }
                        },
                    ) {
                        Text("Fill")
                    }
                }

                if (smartPasteFeedback != null) {
                    Text(
                        text = smartPasteFeedback!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (smartPasteFeedback!!.startsWith("Parsed")) EmeraldStatus else ErrorRed,
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    placeholder = { Text("Oxylabs US") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = {
                            host = it
                            validationError = null
                        },
                        label = { Text("Host") },
                        singleLine = true,
                        modifier = Modifier.weight(1.7f),
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = {
                            portText = it.filter { ch -> ch.isDigit() }
                            validationError = null
                        },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    placeholder = { Text(preset.credentialHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorRed,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanHost = host.trim()
                    val cleanPort = portText.trim().toIntOrNull()
                    if (cleanHost.isBlank()) {
                        validationError = "Host is required."
                        return@Button
                    }
                    if (cleanPort == null || cleanPort !in 1..65535) {
                        validationError = "Port must be between 1 and 65535."
                        return@Button
                    }
                    val cleanName = name.trim().ifBlank { "${preset.displayName} ($cleanHost)" }

                    val result = if (initialProxy != null) {
                        initialProxy.copy(
                            name = cleanName,
                            preset = preset,
                            protocol = protocol,
                            host = cleanHost,
                            port = cleanPort,
                            username = username.trim(),
                            password = password,
                        )
                    } else {
                        ProxyConfig(
                            name = cleanName,
                            preset = preset,
                            protocol = protocol,
                            host = cleanHost,
                            port = cleanPort,
                            username = username.trim(),
                            password = password,
                        )
                    }
                    onSave(result)
                },
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
            ) {
                Text(if (initialProxy == null) "Add proxy" else "Save changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun ProxyPoolEditorDialog(
    initialPool: ProxyPool?,
    proxies: List<ProxyConfig>,
    onDismiss: () -> Unit,
    onSave: (ProxyPool) -> Unit,
) {
    var name by remember { mutableStateOf(initialPool?.name ?: "") }
    val selected = remember {
        mutableStateMapOf<String, Boolean>().apply {
            initialPool?.proxyIds?.forEach { put(it, true) }
        }
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialPool == null) "New proxy pool" else "Edit proxy pool") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMsg = null
                    },
                    label = { Text("Pool name") },
                    placeholder = { Text("US Residential Pool") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Nodes",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                proxies.forEach { proxy ->
                    val checked = selected[proxy.id] == true
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected[proxy.id] = !checked
                                errorMsg = null
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                selected[proxy.id] = it
                                errorMsg = null
                            },
                        )
                        Column {
                            Text("${proxy.name} (${proxy.protocol.displayName})", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                proxy.hostPort,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosenIds = proxies.filter { selected[it.id] == true }.map { it.id }
                    if (chosenIds.isEmpty()) {
                        errorMsg = "Select at least 1 proxy."
                        return@Button
                    }
                    val cleanName = name.trim().ifBlank { "Proxy Pool (${chosenIds.size})" }
                    val result = if (initialPool != null) {
                        initialPool.copy(name = cleanName, proxyIds = chosenIds)
                    } else {
                        ProxyPool(name = cleanName, proxyIds = chosenIds)
                    }
                    onSave(result)
                },
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
            ) {
                Text(if (initialPool == null) "Create pool" else "Save pool")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
