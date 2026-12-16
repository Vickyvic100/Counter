package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.Batch
import com.example.data.Scan
import com.example.data.ScanAggregation
import com.example.ui.FoamViewModel
import com.example.util.ReportExporter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchDetailScreen(
    batchId: Int,
    viewModel: FoamViewModel,
    onBack: () -> Unit,
    onResumeScanning: () -> Unit,
    onBatchDeleted: () -> Unit
) {
    LaunchedEffect(batchId) {
        viewModel.ensureBatchLoaded(batchId)
    }

    val activeBatch by viewModel.activeBatch.collectAsState()
    val liveBatch by viewModel.observeBatch(batchId).collectAsState(initial = activeBatch)
    val batch = liveBatch ?: activeBatch?.takeIf { it.id == batchId } ?: return

    val aggregation by viewModel.getAggregation(batchId).collectAsState(initial = emptyList())
    val scans by viewModel.getScans(batchId).collectAsState(initial = emptyList())

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteBatchDialog by remember { mutableStateOf(false) }
    var showReopenDialog by remember { mutableStateOf(false) }
    var showDeleteScanConfirm by remember { mutableStateOf<Scan?>(null) }
    var isExporting by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(batch.name, maxLines = 1)
                        Text(
                            "${batch.status} • ${scans.size} foams",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showExportDialog = true },
                        enabled = !isExporting,
                        modifier = Modifier.testTag("export_report_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Export Audit Report")
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("detail_more_button")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Batch Actions")
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Rename / Edit Notes") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    showRenameDialog = true
                                }
                            )
                            if (batch.status == "COMPLETED") {
                                DropdownMenuItem(
                                    text = { Text("Reopen Batch") },
                                    leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showReopenDialog = true
                                    }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Resume Scanning") },
                                    leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        onResumeScanning()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Mark Completed") },
                                    leadingIcon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        viewModel.finishBatch()
                                    }
                                )
                            }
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
                                    showMenu = false
                                    showDeleteBatchDialog = true
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (batch.status == "ACTIVE") {
                Surface(tonalElevation = 3.dp) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Button(
                            onClick = onResumeScanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("detail_resume_scanning_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("RESUME SCANNING", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.testTag("tab_report")
                ) {
                    Text("Report", modifier = Modifier.padding(16.dp))
                }
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.testTag("tab_sku_log")
                ) {
                    Text("SKU Log (${scans.size})", modifier = Modifier.padding(16.dp))
                }
            }

            if (selectedTab == 0) {
                ReportTab(batch = batch, aggregation = aggregation, total = scans.size)
            } else {
                HistoryTab(
                    scans = scans,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    onDelete = { showDeleteScanConfirm = it }
                )
            }
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { if (!isExporting) showExportDialog = false },
            title = { Text("Export Audit Report") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Choose an offline report format for \"${batch.name}\" (${scans.size} unique SKUs):",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                isExporting = true
                                try {
                                    val pdfFile = ReportExporter.exportAuditPdf(context, batch, aggregation, scans)
                                    showExportDialog = false
                                    ReportExporter.shareFile(
                                        context,
                                        pdfFile,
                                        "application/pdf",
                                        "Share PDF Audit Report"
                                    )
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("PDF export failed: ${e.message}")
                                } finally {
                                    isExporting = false
                                }
                            }
                        },
                        enabled = !isExporting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("export_pdf_button")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("PDF AUDIT REPORT")
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isExporting = true
                                try {
                                    val csvFile = ReportExporter.exportFullAuditCsv(context, batch, aggregation, scans)
                                    showExportDialog = false
                                    ReportExporter.shareFile(
                                        context,
                                        csvFile,
                                        "text/csv",
                                        "Share Full Audit CSV"
                                    )
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("CSV export failed: ${e.message}")
                                } finally {
                                    isExporting = false
                                }
                            }
                        },
                        enabled = !isExporting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("export_csv_button")
                    ) {
                        Icon(Icons.Default.TableChart, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("FULL AUDIT CSV (SUMMARY + SKUs)")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { showExportDialog = false },
                    enabled = !isExporting
                ) {
                    Text("CLOSE")
                }
            }
        )
    }

    if (showRenameDialog) {
        RenameBatchDialog(
            initialName = batch.name,
            initialNotes = batch.notes,
            onDismiss = { showRenameDialog = false },
            onSave = { newName, newNotes ->
                viewModel.renameBatch(batch.id, newName, newNotes)
                showRenameDialog = false
            }
        )
    }

    if (showReopenDialog) {
        AlertDialog(
            onDismissRequest = { showReopenDialog = false },
            title = { Text("Reopen Batch?") },
            text = {
                Text("Setting \"${batch.name}\" back to ACTIVE allows you to resume scanning more foams into this batch.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showReopenDialog = false
                        viewModel.reopenBatch(batch.id)
                    },
                    modifier = Modifier.testTag("confirm_reopen_button")
                ) {
                    Text("REOPEN", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showReopenDialog = false }) {
                    Text("CANCEL")
                }
            }
        )
    }

    if (showDeleteBatchDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteBatchDialog = false },
            title = { Text("Delete Batch?") },
            text = {
                Text("This will permanently delete \"${batch.name}\" and all ${scans.size} scanned SKUs.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteBatchDialog = false
                        viewModel.deleteBatch(batch.id) {
                            onBatchDeleted()
                        }
                    },
                    modifier = Modifier.testTag("confirm_delete_batch_button")
                ) {
                    Text("DELETE", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteBatchDialog = false }) {
                    Text("CANCEL")
                }
            }
        )
    }

    showDeleteScanConfirm?.let { targetScan ->
        AlertDialog(
            onDismissRequest = { showDeleteScanConfirm = null },
            title = { Text("Remove Scan?") },
            text = { Text("Removing SKU ${targetScan.sku} (${targetScan.code}) will reduce the count for this batch.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteScan(targetScan)
                    showDeleteScanConfirm = null
                }) {
                    Text("REMOVE", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteScanConfirm = null }) {
                    Text("CANCEL")
                }
            }
        )
    }
}

@Composable
private fun ReportTab(
    batch: Batch,
    aggregation: List<ScanAggregation>,
    total: Int
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "Started: ${dateFormat.format(Date(batch.date))}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    batch.completedAt?.let {
                        Text(
                            "Completed: ${dateFormat.format(Date(it))}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (batch.notes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Notes: ${batch.notes}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total Foams: $total", fontWeight = FontWeight.Bold)
                        Text("Unique Codes: ${aggregation.size}", fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Product Code", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.4f))
                Text("Qty", fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.6f))
                Text("Share", fontWeight = FontWeight.Bold)
            }
            HorizontalDivider()
        }

        if (aggregation.isEmpty()) {
            item {
                Text(
                    "No foams scanned in this batch yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        } else {
            items(aggregation, key = { it.code }) { item ->
                val pct = if (total > 0) String.format(Locale.US, "%.1f%%", (item.quantity * 100.0) / total) else "0.0%"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(item.code, modifier = Modifier.weight(1.4f))
                    Text(item.quantity.toString(), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.6f))
                    Text(pct, style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }

        item {
            HorizontalDivider(thickness = 2.dp, modifier = Modifier.padding(top = 4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("TOTAL", fontWeight = FontWeight.Bold)
                Text(total.toString(), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HistoryTab(
    scans: List<Scan>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onDelete: (Scan) -> Unit
) {
    val filteredScans = remember(scans, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) scans
        else scans.filter {
            it.sku.contains(q, ignoreCase = true) || it.code.contains(q, ignoreCase = true)
        }
    }
    val timeFormat = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize()) {
        if (scans.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search SKU or Code...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("sku_search_input")
            )
        }

        if (filteredScans.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (scans.isEmpty()) "No scans recorded." else "No matching SKUs.")
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filteredScans, key = { it.id }) { scan ->
                    ListItem(
                        headlineContent = { Text(scan.sku, fontWeight = FontWeight.SemiBold) },
                        supportingContent = {
                            Text("Code: ${scan.code} • ${timeFormat.format(Date(scan.scannedAt))}")
                        },
                        trailingContent = {
                            IconButton(onClick = { onDelete(scan) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete Scan",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
