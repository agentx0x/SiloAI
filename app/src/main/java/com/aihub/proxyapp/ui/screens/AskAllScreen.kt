package com.aihub.proxyapp.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aihub.proxyapp.model.AiAccount
import com.aihub.proxyapp.model.BroadcastHistoryItem
import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyPool
import com.aihub.proxyapp.model.SavedPrompt
import com.aihub.proxyapp.ui.components.ProviderBadge
import com.aihub.proxyapp.ui.theme.EmeraldSoft
import com.aihub.proxyapp.ui.theme.EmeraldStatus
import com.aihub.proxyapp.ui.theme.RoyalBlue

private val TEMPLATE_VAR_REGEX = Regex("\\{\\{\\s*([A-Za-z0-9_\\- ]+?)\\s*\\}\\}")

@Composable
fun AskAllScreen(
    promptText: String,
    onPromptChange: (String) -> Unit,
    accounts: List<AiAccount>,
    proxies: List<ProxyConfig>,
    proxyPools: List<ProxyPool>,
    savedPrompts: List<SavedPrompt>,
    broadcastHistory: List<BroadcastHistoryItem>,
    openedBatchIds: Set<String>,
    onMarkBatchOpened: (String) -> Unit,
    onResetBatch: () -> Unit,
    onRecordBroadcast: (prompt: String, targetNames: List<String>) -> Unit,
    onDeleteBroadcastHistory: (String) -> Unit,
    onSavePrompt: (SavedPrompt) -> Unit,
    onUpdatePrompt: (SavedPrompt) -> Unit,
    onDeletePrompt: (String) -> Unit,
    onOpenAccountWithPrompt: (account: AiAccount, resolvedPrompt: String, selectedBatchIds: List<String>) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val proxyById = remember(proxies) { proxies.associateBy { it.id } }
    val poolById = remember(proxyPools) { proxyPools.associateBy { it.id } }
    val selectedIds = remember { mutableStateMapOf<String, Boolean>() }
    val variableValues = remember { mutableStateMapOf<String, String>() }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }
    var showAllHistory by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<SavedPrompt?>(null) }

    LaunchedEffect(accounts) {
        accounts.forEach { account ->
            if (account.id !in selectedIds) {
                selectedIds[account.id] = true
            }
        }
    }

    val templateVars = remember(promptText) {
        TEMPLATE_VAR_REGEX.findAll(promptText).map { it.groupValues[1].trim() }.distinct().toList()
    }

    val resolvedPrompt = remember(promptText, templateVars, variableValues.toMap()) {
        if (templateVars.isEmpty()) {
            promptText
        } else {
            TEMPLATE_VAR_REGEX.replace(promptText) { match ->
                val key = match.groupValues[1].trim()
                val replacement = variableValues[key].orEmpty()
                if (replacement.isNotBlank()) replacement else match.value
            }
        }
    }

    val selectedAccounts = accounts.filter { selectedIds[it.id] == true }
    val openedInSelected = selectedAccounts.count { it.id in openedBatchIds }
    val visibleHistory = if (showAllHistory) broadcastHistory else broadcastHistory.take(5)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                text = "Ask all",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Prompt composer (borderless surface, single filled primary button on screen)
        item {
            Surface(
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
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = {
                            onPromptChange(it)
                            feedbackBanner = null
                        },
                        label = { Text("Prompt") },
                        placeholder = { Text("Write a prompt or use {{variable}} placeholders") },
                        minLines = 3,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (templateVars.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Variables",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            templateVars.forEach { varName ->
                                OutlinedTextField(
                                    value = variableValues[varName].orEmpty(),
                                    onValueChange = { variableValues[varName] = it },
                                    label = { Text(varName) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                if (resolvedPrompt.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(resolvedPrompt))
                                    onRecordBroadcast(resolvedPrompt, selectedAccounts.map { it.label })
                                    feedbackBanner = "Prompt copied."
                                } else {
                                    feedbackBanner = "Enter a prompt first."
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RoyalBlue,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy prompt")
                        }

                        TextButton(
                            onClick = {
                                val trimmed = promptText.trim()
                                if (trimmed.isNotBlank()) {
                                    val title = trimmed.lineSequence().first().take(36)
                                    onSavePrompt(SavedPrompt(title = title, content = trimmed))
                                    feedbackBanner = "Template saved."
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Save")
                        }
                    }

                    if (feedbackBanner != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldSoft,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = feedbackBanner!!,
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldStatus,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        // Accounts Queue Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Accounts",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (openedInSelected > 0) {
                        Text(
                            text = "$openedInSelected of ${selectedAccounts.size} opened",
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldStatus,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (openedBatchIds.isNotEmpty()) {
                        IconButton(onClick = onResetBatch) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Reset opened status",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TextButton(
                        onClick = { accounts.forEach { selectedIds[it.id] = true } },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("All")
                    }
                    TextButton(
                        onClick = { accounts.forEach { selectedIds[it.id] = false } },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("None")
                    }
                }
            }
        }

        // Account queue rows
        items(accounts, key = { it.id }) { account ->
            val isChecked = selectedIds[account.id] == true
            val isOpened = account.id in openedBatchIds
            val routeLabel = resolveAccountProxyLabel(account, proxyById, poolById)

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { selectedIds[account.id] = !isChecked },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = { checked -> selectedIds[account.id] = checked },
                        colors = CheckboxDefaults.colors(checkedColor = RoyalBlue),
                    )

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
                            text = if (isOpened) "Opened" else if (account.hasAnyProxyBinding) routeLabel else account.provider.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isOpened || account.hasAnyProxyBinding) EmeraldStatus else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    TextButton(
                        onClick = {
                            if (resolvedPrompt.isNotBlank()) {
                                clipboard.setText(AnnotatedString(resolvedPrompt))
                                onRecordBroadcast(resolvedPrompt, selectedAccounts.map { it.label })
                            }
                            onMarkBatchOpened(account.id)
                            onOpenAccountWithPrompt(
                                account,
                                resolvedPrompt.trim(),
                                selectedAccounts.map { it.id },
                            )
                        },
                        enabled = isChecked,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (isOpened) "Reopen" else "Open",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        // Templates
        if (savedPrompts.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Templates",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            items(savedPrompts, key = { "tmpl_${it.id}" }) { saved ->
                Surface(
                    onClick = {
                        onPromptChange(saved.content)
                        onResetBatch()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = saved.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = saved.content,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { editingTemplate = saved }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit template",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(onClick = { onDeletePrompt(saved.id) }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete template",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Recent Broadcasts
        if (broadcastHistory.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Recent prompts",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            items(visibleHistory, key = { "hist_${it.id}" }) { item ->
                Surface(
                    onClick = {
                        onPromptChange(item.prompt)
                        onResetBatch()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.targetNames.isNotEmpty()) {
                                Text(
                                    text = item.targetNames.joinToString(", "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(onClick = { onDeleteBroadcastHistory(item.id) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete prompt history",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            if (broadcastHistory.size > 5) {
                item {
                    TextButton(
                        onClick = { showAllHistory = !showAllHistory },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (showAllHistory) "Show less" else "Show more")
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    editingTemplate?.let { target ->
        var editTitle by remember(target.id) { mutableStateOf(target.title) }
        var editContent by remember(target.id) { mutableStateOf(target.content) }

        AlertDialog(
            onDismissRequest = { editingTemplate = null },
            title = { Text("Edit template") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = editContent,
                        onValueChange = { editContent = it },
                        label = { Text("Prompt") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanContent = editContent.trim()
                        if (cleanContent.isNotBlank()) {
                            val cleanTitle = editTitle.trim().ifBlank { cleanContent.lineSequence().first().take(36) }
                            onUpdatePrompt(target.copy(title = cleanTitle, content = cleanContent))
                            editingTemplate = null
                            feedbackBanner = "Template updated."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
                ) {
                    Text("Save changes")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTemplate = null }) { Text("Cancel") }
            },
        )
    }
}
