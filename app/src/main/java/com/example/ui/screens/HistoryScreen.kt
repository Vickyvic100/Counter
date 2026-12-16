package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BatchSummary
import com.example.ui.FoamViewModel
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: FoamViewModel,
    onBack: () -> Unit,
    onBatchClick: (Int) -> Unit,
    onResumeBatch: (Int) -> Unit
) {
    val summaries by viewModel.batchSummaries.collectAsState(initial = emptyList())
    var searchQuery by remember { mutableStateOf("") }

    var batchToRename by remember { mutableStateOf<BatchSummary?>(null) }
    var batchToDelete by remember { mutableStateOf<BatchSummary?>(null) }
    var batchToReopen by remember { mutableStateOf<BatchSummary?>(null) }

    val filteredSummaries = remember(summaries, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) summaries
        else summaries.filter {
            it.name.contains(q, ignoreCase = true) || it.notes.contains(q, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Count History") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("history_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (summaries.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search batches...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("history_search_input")
                )
            }

            if (filteredSummaries.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            if (summaries.isEmpty()) "No previous counts yet." else "No matching batches."
                        )
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(filteredSummaries, key = { it.id }) { summary ->
                        var menuExpanded by remember { mutableStateOf(false) }

                        ListItem(
                            headlineContent = {
                                Text(summary.name, fontWeight = FontWeight.Bold)
                            },
                            supportingContent = {
                                val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
                                    .format(Date(summary.date))
                                Column {
                                    Text("$dateStr • ${summary.totalScanned} foams (${summary.differentCodes} codes)")
                                    if (summary.notes.isNotBlank()) {
                                        Text(
                                            summary.notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1
                                        )
                                    }
                                }
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        color = if (summary.status == "ACTIVE") {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Text(
                                            summary.status,
                                            color = if (summary.status == "ACTIVE") {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }

                                    Box {
                                        IconButton(
                                            onClick = { menuExpanded = true },
                                            modifier = Modifier.testTag("batch_menu_${summary.id}")
                                        ) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "Batch options")
                                        }

                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false }
                                        ) {
                                            if (summary.status == "ACTIVE") {
                                                DropdownMenuItem(
                                                    text = { Text("Resume Scanning") },
                                                    leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        onResumeBatch(summary.id)
                                                    }
                                                )
                                            } else {
                                                DropdownMenuItem(
                                                    text = { Text("Reopen & Resume") },
                                                    leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        batchToReopen = summary
                                                    }
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = { Text("Rename / Edit Notes") },
                                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    batchToRename = summary
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete Batch", color = MaterialTheme.colorScheme.error) },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Default.Delete,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    batchToDelete = summary
                                                }
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .clickable { onBatchClick(summary.id) }
                                .testTag("history_batch_${summary.id}")
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    batchToRename?.let { target ->
        RenameBatchDialog(
            initialName = target.name,
            initialNotes = target.notes,
            onDismiss = { batchToRename = null },
            onSave = { newName, newNotes ->
                viewModel.renameBatch(target.id, newName, newNotes)
                batchToRename = null
            }
        )
    }

    batchToReopen?.let { target ->
        AlertDialog(
            onDismissRequest = { batchToReopen = null },
            title = { Text("Reopen Batch?") },
            text = { Text("Reopening \"${target.name}\" will set it back to ACTIVE so you can scan additional foams into it.") },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id
                    batchToReopen = null
                    viewModel.reopenBatch(id) {
                        onResumeBatch(id)
                    }
                }) {
                    Text("REOPEN & SCAN", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { batchToReopen = null }) {
                    Text("CANCEL")
                }
            }
        )
    }

    batchToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { batchToDelete = null },
            title = { Text("Delete Batch?") },
            text = {
                Text("Deleting \"${target.name}\" will permanently remove this batch and all ${target.totalScanned} scanned SKUs inside it.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteBatch(target.id)
                    batchToDelete = null
                }) {
                    Text("DELETE", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { batchToDelete = null }) {
                    Text("CANCEL")
                }
            }
        )
    }
}

@Composable
fun RenameBatchDialog(
    initialName: String,
    initialNotes: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var notes by remember(initialNotes) { mutableStateOf(initialNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Batch Details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Batch Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_batch_name_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_batch_notes_input")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onSave(name, notes) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("save_rename_button")
            ) {
                Text("SAVE", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL")
            }
        }
    )
}
