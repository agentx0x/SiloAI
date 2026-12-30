package com.aihub.proxyapp.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aihub.proxyapp.R
import com.aihub.proxyapp.model.AccountCategory
import com.aihub.proxyapp.model.AiAccount
import com.aihub.proxyapp.model.AiProvider
import com.aihub.proxyapp.model.AppStateSnapshot
import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyPool
import com.aihub.proxyapp.ui.components.ProviderBadge
import com.aihub.proxyapp.ui.theme.EmeraldStatus
import com.aihub.proxyapp.ui.theme.LimeAccent
import com.aihub.proxyapp.ui.theme.LimeOnAccent
import com.aihub.proxyapp.ui.theme.RoyalBlue

@Composable
fun HomeScreen(
    snapshot: AppStateSnapshot,
    onOpenAccount: (AiAccount) -> Unit,
    onQuickPromptSubmit: (String) -> Unit,
    onNewAccountClick: () -> Unit,
    onNewAccountForProvider: (AiProvider) -> Unit,
    onNavigateToAccounts: () -> Unit,
    onNavigateToAskAll: () -> Unit,
    onOpenSplitView: () -> Unit,
    onOpenNotes: () -> Unit,
    onNavigateToProxies: () -> Unit,
) {
    val proxyById = remember(snapshot.proxies) { snapshot.proxies.associateBy { it.id } }
    val poolById = remember(snapshot.proxyPools) { snapshot.proxyPools.associateBy { it.id } }

    var selectedCategory by remember { mutableStateOf<AccountCategory?>(null) }
    var quickPrompt by remember { mutableStateOf("") }

    val filteredAccounts = remember(snapshot.accounts, selectedCategory) {
        val base = if (selectedCategory == null) snapshot.accounts else {
            snapshot.accounts.filter { it.category == selectedCategory }
        }
        base.sortedByDescending { it.lastOpenedAt }
    }
    val continueAccount = remember(snapshot.accounts) {
        snapshot.accounts.maxByOrNull { it.lastOpenedAt }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher),
                    contentDescription = "SiloAI",
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Text(
                    text = "SiloAI",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = onOpenNotes,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Notes",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Continue Hero Card (solid brand color, single dominant anchor)
        if (continueAccount != null) {
            item {
                val routeLabel = resolveAccountProxyLabel(continueAccount, proxyById, poolById)
                ContinueCard(
                    account = continueAccount,
                    hasProxy = continueAccount.hasAnyProxyBinding,
                    routeLabel = routeLabel,
                    onOpen = { onOpenAccount(continueAccount) },
                )
            }
        }

        // Quick Prompt Bar (single clean field, no nested borders)
        item {
            OutlinedTextField(
                value = quickPrompt,
                onValueChange = { quickPrompt = it },
                placeholder = {
                    Text(
                        text = "Ask all AIs",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        onQuickPromptSubmit(quickPrompt)
                        quickPrompt = ""
                    }
                ),
                trailingIcon = {
                    IconButton(
                        onClick = {
                            onQuickPromptSubmit(quickPrompt)
                            quickPrompt = ""
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send prompt to Ask all",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Quick Actions (clean borderless tiles, no nested icon boxes)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickActionTile(
                    icon = Icons.Rounded.Add,
                    label = "New account",
                    onClick = onNewAccountClick,
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    icon = Icons.Rounded.Forum,
                    label = "Ask all",
                    onClick = onNavigateToAskAll,
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    icon = Icons.Rounded.ViewAgenda,
                    label = "Split view",
                    onClick = onOpenSplitView,
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    icon = Icons.Rounded.Public,
                    label = "Proxies",
                    onClick = onNavigateToProxies,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Recent Accounts + Category Filter
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Recent",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    TextButton(
                        onClick = onNavigateToAccounts,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text(
                            text = "See all",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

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

                val topSix = filteredAccounts.take(6)
                if (topSix.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "No accounts in this category yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onNewAccountClick) {
                                Text("New account")
                            }
                        }
                    }
                } else {
                    val rows = topSix.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowItems.forEach { account ->
                                    val routeLabel = resolveAccountProxyLabel(account, proxyById, poolById)
                                    RecentAccountCard(
                                        account = account,
                                        hasProxy = account.hasAnyProxyBinding,
                                        routeLabel = routeLabel,
                                        onClick = { onOpenAccount(account) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Providers 3-column grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Providers",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )

                val countsByProvider = snapshot.accounts.groupingBy { it.provider }.eachCount()
                val sortedAll = snapshot.accounts.sortedByDescending { it.lastOpenedAt }
                val providerRows = AiProvider.entries.chunked(3)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    providerRows.forEach { rowProviders ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowProviders.forEach { provider ->
                                val count = countsByProvider[provider] ?: 0
                                ProviderGroupCard(
                                    provider = provider,
                                    count = count,
                                    onClick = {
                                        val match = sortedAll.firstOrNull { it.provider == provider }
                                        if (match != null) {
                                            onOpenAccount(match)
                                        } else {
                                            onNewAccountForProvider(provider)
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(3 - rowProviders.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

fun resolveAccountProxyLabel(
    account: AiAccount,
    proxyById: Map<String, ProxyConfig>,
    poolById: Map<String, ProxyPool>,
): String {
    val pool = account.proxyPoolId?.let { poolById[it] }
    if (pool != null) {
        return pool.name
    }
    val proxy = account.proxyId?.let { proxyById[it] }
    if (proxy != null) {
        return proxy.name
    }
    return "Direct"
}

@Composable
private fun ContinueCard(
    account: AiAccount,
    hasProxy: Boolean,
    routeLabel: String,
    onOpen: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(RoyalBlue)
            .clickable(onClick = onOpen)
            .padding(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            ProviderBadge(provider = account.provider, size = 42.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = account.label,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (hasProxy) routeLabel else account.provider.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Button(
                onClick = onOpen,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LimeAccent,
                    contentColor = LimeOnAccent,
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "Open",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentAccountCard(
    account: AiAccount,
    hasProxy: Boolean,
    routeLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ProviderBadge(provider = account.provider, size = 34.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = account.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (hasProxy) routeLabel else account.category.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasProxy) EmeraldStatus else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ProviderGroupCard(
    provider: AiProvider,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ProviderBadge(provider = provider, size = 34.dp)
            Text(
                text = provider.displayName,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (count == 0) "Add" else "$count",
                style = MaterialTheme.typography.labelMedium,
                color = if (count == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
