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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aihub.proxyapp.model.AccountCategory
import com.aihub.proxyapp.model.AiAccount
import com.aihub.proxyapp.model.AiProvider
import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyPool
import com.aihub.proxyapp.ui.components.ProviderBadge
import com.aihub.proxyapp.ui.theme.EmeraldSoft
import com.aihub.proxyapp.ui.theme.EmeraldStatus
import com.aihub.proxyapp.ui.theme.ErrorRed
import com.aihub.proxyapp.ui.theme.RoyalBlue

@Composable
fun AccountsScreen(
    accounts: List<AiAccount>,
    proxies: List<ProxyConfig>,
    proxyPools: List<ProxyPool>,
    onOpenAccount: (AiAccount) -> Unit,
    onAddAccount: (AiAccount, openImmediately: Boolean) -> Unit,
    onUpdateAccount: (AiAccount) -> Unit,
    onDeleteAccount: (AiAccount) -> Unit,
    onClearAccountSession: (AiAccount) -> Unit,
    onMoveAccount: (accountId: String, delta: Int) -> Unit,
) {
    val proxyById = remember(proxies) { proxies.associateBy { it.id } }
    val poolById = remember(proxyPools) { proxyPools.associateBy { it.id } }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<AccountCategory?>(null) }
    var editingAccount by remember { mutableStateOf<AiAccount?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var accountPendingDelete by remember { mutableStateOf<AiAccount?>(null) }
    var accountPendingClear by remember { mutableStateOf<AiAccount?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    val filtered = remember(accounts, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        accounts.filter { acc ->
            val catOk = selectedCategory == null || acc.category == selectedCategory
            val qOk = q.isBlank() ||
                acc.label.lowercase().contains(q) ||
                acc.provider.displayName.lowercase().contains(q)
            catOk && qOk
        }
    }
    val canReorder = searchQuery.isBlank() && selectedCategory == null

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Accounts",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { showCreateDialog = true },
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
                        Text("New account")
                    }
                }
            }

            if (statusNotice != null) {
                item {
                    Surface(
                        color = EmeraldSoft,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = statusNotice!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldStatus,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text("Search accounts") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All") },
                    )
                    AccountCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text(cat.displayName) },
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Add an account to keep separate logins and proxy settings for each AI workspace.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = { showCreateDialog = true },
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text("New account")
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(filtered, key = { _, acc -> acc.id }) { index, account ->
                    val routeLabel = resolveAccountProxyLabel(account, proxyById, poolById)
                    AccountListCard(
                        account = account,
                        routeLabel = routeLabel,
                        canMoveUp = canReorder && index > 0,
                        canMoveDown = canReorder && index < filtered.lastIndex,
                        onOpen = { onOpenAccount(account) },
                        onMoveUp = { onMoveAccount(account.id, -1) },
                        onMoveDown = { onMoveAccount(account.id, 1) },
                        onClearSession = { accountPendingClear = account },
                        onEdit = { editingAccount = account },
                        onDelete = { accountPendingDelete = account },
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        AccountEditorDialog(
            initialAccount = null,
            initialProvider = null,
            existingAccounts = accounts,
            proxies = proxies,
            proxyPools = proxyPools,
            onDismiss = { showCreateDialog = false },
            onSave = { created, openNow ->
                onAddAccount(created, openNow)
                showCreateDialog = false
            },
        )
    }

    editingAccount?.let { target ->
        AccountEditorDialog(
            initialAccount = target,
            initialProvider = target.provider,
            existingAccounts = accounts,
            proxies = proxies,
            proxyPools = proxyPools,
            onDismiss = { editingAccount = null },
            onSave = { updated, _ ->
                onUpdateAccount(updated)
                editingAccount = null
            },
        )
    }

    accountPendingClear?.let { target ->
        AlertDialog(
            onDismissRequest = { accountPendingClear = null },
            title = { Text("Clear session data?") },
            text = {
                Text(
                    "Remove cookies and site data for \"${target.label}\"? Your account and proxy settings will stay."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAccountSession(target)
                        statusNotice = "Cleared session for ${target.label}."
                        accountPendingClear = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
                ) {
                    Text("Clear session")
                }
            },
            dismissButton = {
                TextButton(onClick = { accountPendingClear = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    accountPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { accountPendingDelete = null },
            title = { Text("Delete account?") },
            text = {
                Text(
                    "Remove \"${target.label}\" and delete its saved cookies and site data?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAccount(target)
                        accountPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                ) {
                    Text("Delete account")
                }
            },
            dismissButton = {
                TextButton(onClick = { accountPendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun AccountListCard(
    account: AiAccount,
    routeLabel: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpen: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onClearSession: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ProviderBadge(provider = account.provider, size = 40.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = account.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (account.provider == AiProvider.CUSTOM) {
                            account.resolvedUrl
                        } else {
                            account.provider.displayName
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = account.category.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (account.hasAnyProxyBinding) routeLabel else "Direct",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (account.hasAnyProxyBinding) EmeraldStatus else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canMoveUp) {
                        IconButton(onClick = onMoveUp, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = "Move up",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (canMoveDown) {
                        IconButton(onClick = onMoveDown, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDownward,
                                contentDescription = "Move down",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(onClick = onClearSession, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.CleaningServices,
                            contentDescription = "Clear session",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit account",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete account",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountEditorDialog(
    initialAccount: AiAccount?,
    initialProvider: AiProvider? = null,
    existingAccounts: List<AiAccount> = emptyList(),
    proxies: List<ProxyConfig>,
    proxyPools: List<ProxyPool>,
    onDismiss: () -> Unit,
    onSave: (AiAccount, openImmediately: Boolean) -> Unit,
) {
    val startProvider = initialAccount?.provider ?: initialProvider ?: AiProvider.CLAUDE
    fun nextDefaultLabel(p: AiProvider): String {
        val count = existingAccounts.count { it.provider == p } + 1
        return "${p.displayName} $count"
    }

    var provider by remember { mutableStateOf(startProvider) }
    var category by remember { mutableStateOf(initialAccount?.category ?: AccountCategory.PERSONAL) }
    var label by remember {
        mutableStateOf(initialAccount?.label ?: nextDefaultLabel(startProvider))
    }
    var userEditedLabel by remember { mutableStateOf(initialAccount != null) }
    var customUrl by remember { mutableStateOf(initialAccount?.customUrl ?: "https://") }
    var selectedProxyId by remember { mutableStateOf(initialAccount?.proxyId) }
    var selectedPoolId by remember { mutableStateOf(initialAccount?.proxyPoolId) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun buildAccountOrError(): AiAccount? {
        val cleanLabel = label.trim().ifBlank { nextDefaultLabel(provider) }
        val cleanUrl = if (provider == AiProvider.CUSTOM) {
            val trimmed = customUrl.trim()
            if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                errorText = "Custom URL must start with http:// or https://"
                return null
            }
            trimmed
        } else {
            ""
        }
        return if (initialAccount != null) {
            initialAccount.copy(
                provider = provider,
                category = category,
                label = cleanLabel,
                customUrl = cleanUrl,
                proxyId = selectedProxyId,
                proxyPoolId = selectedPoolId,
            )
        } else {
            AiAccount(
                provider = provider,
                category = category,
                label = cleanLabel,
                customUrl = cleanUrl,
                proxyId = selectedProxyId,
                proxyPoolId = selectedPoolId,
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialAccount == null) "New account" else "Edit account")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                    AiProvider.entries.forEach { item ->
                        FilterChip(
                            selected = provider == item,
                            onClick = {
                                provider = item
                                if (!userEditedLabel) {
                                    label = nextDefaultLabel(item)
                                }
                                errorText = null
                            },
                            label = { Text(item.displayName) },
                        )
                    }
                }

                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AccountCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.displayName) },
                        )
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = {
                        label = it
                        userEditedLabel = true
                        errorText = null
                    },
                    label = { Text("Account name") },
                    placeholder = { Text("Claude Work") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (provider == AiProvider.CUSTOM) {
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = {
                            customUrl = it
                            errorText = null
                        },
                        label = { Text("URL") },
                        placeholder = { Text("https://example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text(
                    text = "Connection",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedProxyId = null
                                selectedPoolId = null
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        RadioButton(
                            selected = selectedProxyId == null && selectedPoolId == null,
                            onClick = {
                                selectedProxyId = null
                                selectedPoolId = null
                            },
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Direct", style = MaterialTheme.typography.bodyMedium)
                    }

                    if (proxyPools.isNotEmpty()) {
                        Text(
                            text = "Pools",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp, top = 4.dp),
                        )
                        proxyPools.forEach { pool ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedPoolId = pool.id
                                        selectedProxyId = null
                                    }
                                    .padding(vertical = 4.dp),
                            ) {
                                RadioButton(
                                    selected = selectedPoolId == pool.id,
                                    onClick = {
                                        selectedPoolId = pool.id
                                        selectedProxyId = null
                                    },
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Column {
                                    Text(pool.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${pool.proxyIds.size} nodes",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (proxies.isNotEmpty()) {
                        Text(
                            text = "Proxies",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp, top = 4.dp),
                        )
                        proxies.forEach { proxy ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedProxyId = proxy.id
                                        selectedPoolId = null
                                    }
                                    .padding(vertical = 4.dp),
                            ) {
                                RadioButton(
                                    selected = selectedProxyId == proxy.id && selectedPoolId == null,
                                    onClick = {
                                        selectedProxyId = proxy.id
                                        selectedPoolId = null
                                    },
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Column {
                                    Text(
                                        "${proxy.name} (${proxy.protocol.displayName})",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        proxy.hostPort,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (proxies.isEmpty() && proxyPools.isEmpty()) {
                        Text(
                            text = "Add proxies in the Proxies tab to assign one here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorRed,
                    )
                }
            }
        },
        confirmButton = {
            if (initialAccount == null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("Cancel")
                    }
                    TextButton(
                        onClick = {
                            buildAccountOrError()?.let { onSave(it, false) }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("Create")
                    }
                    Button(
                        onClick = {
                            buildAccountOrError()?.let { onSave(it, true) }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text("Create & open")
                    }
                }
            } else {
                Button(
                    onClick = {
                        buildAccountOrError()?.let { onSave(it, false) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Save changes")
                }
            }
        },
        dismissButton = if (initialAccount != null) {
            {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        } else {
            null
        },
    )
}
