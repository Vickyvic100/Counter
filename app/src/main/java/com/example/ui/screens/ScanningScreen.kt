package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.Scan
import com.example.ui.FoamViewModel
import com.example.ui.ScanEvent
import com.example.ui.components.CameraPreview
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class FeedbackBannerType { NONE, SUCCESS, DUPLICATE }

@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ScanningScreen(
    batchId: Int,
    viewModel: FoamViewModel,
    onBack: () -> Unit,
    onViewResults: () -> Unit
) {
    LaunchedEffect(batchId) {
        viewModel.ensureBatchLoaded(batchId)
    }

    val context = LocalContext.current
    val activeBatch by viewModel.activeBatch.collectAsState()
    val totalScanned by viewModel.getCount(batchId).collectAsState(initial = 0)
    val differentCodes by viewModel.getDifferentCodesCount(batchId).collectAsState(initial = 0)
    val lastScan by viewModel.lastScan.collectAsState()

    val cameraPermissionState = rememberPermissionState(Manifest.permission.CAMERA)
    val snackbarHostState = remember { SnackbarHostState() }

    var torchEnabled by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var showFinishConfirm by remember { mutableStateOf(false) }

    var feedbackType by remember { mutableStateOf(FeedbackBannerType.NONE) }
    var feedbackTrigger by remember { mutableIntStateOf(0) }
    var successScan by remember { mutableStateOf<Scan?>(null) }
    var duplicateInfo by remember { mutableStateOf<ScanEvent.Duplicate?>(null) }

    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100) }.getOrNull()
    }
    val vibrator = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { toneGenerator?.release() }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.scanEvents.collect { event ->
            when (event) {
                is ScanEvent.Success -> {
                    runCatching { toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 150) }
                    successScan = event.scan
                    duplicateInfo = null
                    feedbackType = FeedbackBannerType.SUCCESS
                    feedbackTrigger++
                }
                is ScanEvent.Duplicate -> {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            vibrator.vibrate(
                                VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE)
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            vibrator.vibrate(500)
                        }
                    }
                    duplicateInfo = event
                    feedbackType = FeedbackBannerType.DUPLICATE
                    feedbackTrigger++
                }
                is ScanEvent.Error -> {
                    runCatching { toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 200) }
                    snackbarHostState.showSnackbar(event.message)
                }
                is ScanEvent.Undone -> {
                    feedbackType = FeedbackBannerType.NONE
                    snackbarHostState.showSnackbar("Undid last scan (${event.sku})")
                }
            }
        }
    }

    LaunchedEffect(feedbackTrigger) {
        if (feedbackTrigger > 0 && feedbackType != FeedbackBannerType.NONE) {
            delay(1600)
            feedbackType = FeedbackBannerType.NONE
        }
    }

    if (cameraPermissionState.status.isGranted) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = activeBatch?.name ?: "Scanning",
                                maxLines = 1
                            )
                            Text(
                                text = "Duplicate protection active",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("scan_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (hasTorch) {
                            IconButton(
                                onClick = { torchEnabled = !torchEnabled },
                                modifier = Modifier.testTag("torch_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                    contentDescription = if (torchEnabled) "Turn off flashlight" else "Turn on flashlight",
                                    tint = if (torchEnabled) Color(0xFFFFD700) else Color.White
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Black.copy(alpha = 0.6f),
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White
                    )
                )
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize()) {
                CameraPreview(
                    torchEnabled = torchEnabled,
                    onTorchAvailabilityChanged = { available -> hasTorch = available },
                    onBarcodeDetected = { qrText -> viewModel.processScan(qrText) }
                )

                // Center Aiming Reticle Overlay
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(bottom = 170.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val reticleColor = when (feedbackType) {
                        FeedbackBannerType.SUCCESS -> Color(0xFF4CAF50)
                        FeedbackBannerType.DUPLICATE -> Color(0xFFEF5350)
                        FeedbackBannerType.NONE -> Color(0xFFFFD700)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ScannerReticle(
                            color = reticleColor,
                            modifier = Modifier.size(220.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = Color.Black.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = "Align QR code inside frame",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Bottom Overlay Controls
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    Spacer(modifier = Modifier.weight(1f))

                    // Live Stats + Last Scan + Undo
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color.Black.copy(alpha = 0.78f),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        "Scanned",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.75f)
                                    )
                                    Text(
                                        totalScanned.toString(),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "Unique Codes",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.75f)
                                    )
                                    Text(
                                        differentCodes.toString(),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            if (lastScan != null) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    color = Color.White.copy(alpha = 0.2f)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Last Counted",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.75f)
                                        )
                                        Text(
                                            "Code: ${lastScan!!.code}",
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFFFD700)
                                        )
                                        Text(
                                            "SKU: ${lastScan!!.sku}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.9f)
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { viewModel.undoLastScan() },
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("undo_last_scan_button"),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = Color.White.copy(alpha = 0.16f),
                                            contentColor = Color.White
                                        )
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.Undo,
                                            contentDescription = "Undo last scan",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("UNDO")
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = onViewResults,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("scan_results_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary
                            )
                        ) {
                            Icon(Icons.Default.BarChart, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("RESULTS", fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = { showFinishConfirm = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("scan_finish_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Text("FINISH", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Success Overlay Card
                AnimatedVisibility(
                    visible = feedbackType == FeedbackBannerType.SUCCESS && successScan != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    successScan?.let { scan ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0xFF1B5E20).copy(alpha = 0.94f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(20.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Counted",
                                    modifier = Modifier.size(56.dp),
                                    tint = Color(0xFFA5D6A7)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "COUNTED",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(scan.code, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    scan.sku,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }

                // Unmistakable Duplicate Blocked Card
                AnimatedVisibility(
                    visible = feedbackType == FeedbackBannerType.DUPLICATE && duplicateInfo != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    duplicateInfo?.let { dup ->
                        val originalTimeStr = dup.originalTimestamp?.let {
                            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
                        }
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0xFFB71C1C).copy(alpha = 0.95f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(20.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 300.dp)
                                    .padding(horizontal = 28.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = "Duplicate Blocked",
                                    modifier = Modifier.size(56.dp),
                                    tint = Color(0xFFFFD54F)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "DUPLICATE BLOCKED",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "SKU: ${dup.sku}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                if (originalTimeStr != null) {
                                    Text(
                                        "Already counted at $originalTimeStr",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.9f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showFinishConfirm) {
            AlertDialog(
                onDismissRequest = { showFinishConfirm = false },
                title = { Text("Finish Count Session?") },
                text = {
                    Text(
                        "This will mark \"${activeBatch?.name ?: "this batch"}\" as COMPLETED with $totalScanned unique foams counted. You can reopen it later from Count History if needed."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showFinishConfirm = false
                            viewModel.finishBatch()
                            onBack()
                        },
                        modifier = Modifier.testTag("confirm_finish_button")
                    ) {
                        Text("FINISH", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showFinishConfirm = false }) {
                        Text("KEEP SCANNING")
                    }
                }
            )
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Camera permission is required to scan foam QR codes.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { cameraPermissionState.launchPermissionRequest() },
                    modifier = Modifier.testTag("grant_camera_permission_button")
                ) {
                    Text("Grant Camera Permission")
                }
            }
        }
    }
}

@Composable
private fun ScannerReticle(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokeWidth = 5.dp.toPx()
        val cornerLength = 34.dp.toPx()
        val w = size.width
        val h = size.height

        // Top-Left
        drawLine(color, Offset(0f, 0f), Offset(cornerLength, 0f), strokeWidth, StrokeCap.Round)
        drawLine(color, Offset(0f, 0f), Offset(0f, cornerLength), strokeWidth, StrokeCap.Round)

        // Top-Right
        drawLine(color, Offset(w - cornerLength, 0f), Offset(w, 0f), strokeWidth, StrokeCap.Round)
        drawLine(color, Offset(w, 0f), Offset(w, cornerLength), strokeWidth, StrokeCap.Round)

        // Bottom-Left
        drawLine(color, Offset(0f, h - cornerLength), Offset(0f, h), strokeWidth, StrokeCap.Round)
        drawLine(color, Offset(0f, h), Offset(cornerLength, h), strokeWidth, StrokeCap.Round)

        // Bottom-Right
        drawLine(color, Offset(w, h - cornerLength), Offset(w, h), strokeWidth, StrokeCap.Round)
        drawLine(color, Offset(w - cornerLength, h), Offset(w, h), strokeWidth, StrokeCap.Round)
    }
}
