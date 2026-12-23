package com.gaadiadda.college.gatekeeper.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gaadiadda.college.gatekeeper.R
import com.gaadiadda.college.gatekeeper.data.local.VisitorEntryEntity
import com.gaadiadda.college.gatekeeper.domain.IndianPlateParser
import com.gaadiadda.college.gatekeeper.domain.PlateCheckResult
import com.gaadiadda.college.gatekeeper.domain.PlateCheckStatus
import com.gaadiadda.college.gatekeeper.domain.VisitorScanMode
import com.gaadiadda.college.gatekeeper.ocr.PlateOcrAnalyzer
import com.gaadiadda.college.gatekeeper.ui.components.AccentActionButton
import com.gaadiadda.college.gatekeeper.ui.components.BannerCard
import com.gaadiadda.college.gatekeeper.ui.components.BrandCard
import com.gaadiadda.college.gatekeeper.ui.components.DetailRow
import com.gaadiadda.college.gatekeeper.ui.components.PillTone
import com.gaadiadda.college.gatekeeper.ui.components.PlateDisplayBadge
import com.gaadiadda.college.gatekeeper.ui.components.PrimaryActionButton
import com.gaadiadda.college.gatekeeper.ui.components.SecondaryOutlinedButton
import com.gaadiadda.college.gatekeeper.ui.components.StatusPill
import com.gaadiadda.college.gatekeeper.ui.components.brandTextFieldColors
import com.gaadiadda.college.gatekeeper.ui.theme.GaadiAddaColors
import com.gaadiadda.college.gatekeeper.ui.theme.GaadiAddaSpacing
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

private val VISITOR_IST: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM, HH:mm 'IST'").withZone(ZoneId.of("Asia/Kolkata"))

private fun formatVisitorTime(iso: String?): String =
    iso?.let { runCatching { VISITOR_IST.format(Instant.parse(it)) }.getOrDefault(it) } ?: "—"

/**
 * Offline manual Entry / Exit workflow for non-students / visitors using CameraX + bundled ML Kit OCR.
 *
 * Security & privacy invariants:
 * - Strict 4-colour palette (#082B68, #FF6900, #FFFFFF, #F3F6FA).
 * - Frames are analyzed strictly in memory and closed immediately; NO image is ever saved.
 * - Entry: scan plate -> verify/edit plate -> enter visitor name -> Confirm Visitor Entry.
 * - Exit:  scan plate -> search open visitor entries -> Confirm Visitor Exit.
 * - Registered student/faculty plates are BLOCKED from Visitor mode (must use RFID + lock rules).
 */
@Composable
fun PlateScannerScreen(
    mode: VisitorScanMode,
    result: PlateCheckResult?,
    openVisitors: List<VisitorEntryEntity>,
    busy: Boolean,
    onModeChanged: (VisitorScanMode) -> Unit,
    onCheckPlate: (String) -> Unit,
    onConfirmVisitorEntry: (plate: String, visitorName: String) -> Unit,
    onConfirmVisitorExit: (plate: String, entryId: String?) -> Unit,
    onSelectOpenVisitorForExit: (VisitorEntryEntity) -> Unit,
    onClearResult: () -> Unit,
    onBackToHome: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focus = LocalFocusManager.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    var scanningActive by remember { mutableStateOf(true) }
    var torchEnabled by remember { mutableStateOf(false) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var plateInput by remember { mutableStateOf("") }
    var visitorNameInput by remember { mutableStateOf("") }
    var lastOcrCorrected by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val ocrAnalyzer = remember(mode) {
        PlateOcrAnalyzer(
            onPlateDetected = { parsed: IndianPlateParser.ParsedPlate ->
                plateInput = parsed.plateDisplay
                lastOcrCorrected = parsed.correctedFromOcr
                scanningActive = false
                // Immediately look up the detected plate in local DB (and search open entries on exit!).
                onCheckPlate(parsed.plateDisplay)
            },
            isPaused = { !scanningActive },
        )
    }

    DisposableEffect(ocrAnalyzer) {
        onDispose {
            runCatching { cameraRef?.cameraControl?.enableTorch(false) }
            ocrAnalyzer.close()
        }
    }
    DisposableEffect(Unit) {
        onDispose { analyzerExecutor.shutdown() }
    }

    fun resetScan() {
        plateInput = ""
        visitorNameInput = ""
        lastOcrCorrected = false
        ocrAnalyzer.resetConsensus()
        onClearResult()
        scanningActive = true
    }

    // Header + Visitor Entry / Exit mode switcher
    BrandCard(spacing = GaadiAddaSpacing.Sm) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Visitor Gate (OCR)",
                style = MaterialTheme.typography.titleLarge,
                color = GaadiAddaColors.Navy,
            )
            StatusPill(
                label = "NON-STUDENT",
                tone = PillTone.OUTLINED_LIGHT,
                iconRes = R.drawable.ic_nav_camera,
            )
        }
        Text(
            text = "Scan number plate offline (no images saved). Entry requires visitor name; Exit matches open entries for confirmation.",
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
        ) {
            listOf(VisitorScanMode.ENTRY to "Visitor Entry", VisitorScanMode.EXIT to "Visitor Exit").forEach { (m, label) ->
                val isSelected = mode == m
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !busy) {
                            onModeChanged(m)
                            resetScan()
                        }
                        .semantics {
                            role = Role.RadioButton
                            selected = isSelected
                        },
                    color = if (isSelected) GaadiAddaColors.Orange else GaadiAddaColors.LightGrey,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        if (isSelected) 2.dp else 1.dp,
                        GaadiAddaColors.Navy,
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = GaadiAddaColors.Navy,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    // CameraX live scanner
    BrandCard(spacing = GaadiAddaSpacing.Sm, padding = GaadiAddaSpacing.Md) {
        if (!hasCameraPermission) {
            BannerCard(
                title = "Camera Permission Needed",
                body = if (permissionDeniedOnce) {
                    "Camera denied. You can type the number plate manually below."
                } else {
                    "Allow camera access to detect number plates offline. Frames stay in memory only."
                },
                iconRes = R.drawable.ic_nav_camera,
                highlighted = false,
            )
            PrimaryActionButton(
                text = "Allow Camera Access",
                iconRes = R.drawable.ic_nav_camera,
                onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
            )
        } else if (cameraError != null) {
            BannerCard(
                title = "Camera Unavailable",
                body = cameraError,
                iconRes = R.drawable.ic_status_alert,
                highlighted = true,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(GaadiAddaColors.Navy)
                    .border(2.dp, GaadiAddaColors.Navy, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                        val future = ProcessCameraProvider.getInstance(ctx)
                        future.addListener(
                            {
                                runCatching {
                                    val provider = future.get()
                                    val preview = Preview.Builder().build().also {
                                        it.setSurfaceProvider(previewView.surfaceProvider)
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                        .also { it.setAnalyzer(analyzerExecutor, ocrAnalyzer) }
                                    provider.unbindAll()
                                    cameraRef = provider.bindToLifecycle(
                                        lifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        analysis,
                                    )
                                }.onFailure {
                                    cameraError = "Could not start camera preview. Use manual input below."
                                }
                            },
                            ContextCompat.getMainExecutor(ctx),
                        )
                        previewView
                    },
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .height(70.dp)
                        .border(
                            width = 2.5.dp,
                            color = if (scanningActive) GaadiAddaColors.Orange else GaadiAddaColors.White,
                            shape = RoundedCornerShape(8.dp),
                        ),
                )
                Surface(
                    color = if (scanningActive) GaadiAddaColors.Orange else GaadiAddaColors.Navy,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp),
                ) {
                    Text(
                        text = if (scanningActive) "SCAN ${mode.name} PLATE" else "CAPTURED — CONFIRM BELOW",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (scanningActive) GaadiAddaColors.Navy else GaadiAddaColors.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
            ) {
                SecondaryOutlinedButton(
                    text = if (scanningActive) "Pause" else "Rescan",
                    iconRes = R.drawable.ic_nav_camera,
                    height = 46.dp,
                    onClick = {
                        if (!scanningActive) {
                            ocrAnalyzer.resetConsensus()
                            onClearResult()
                        }
                        scanningActive = !scanningActive
                    },
                    modifier = Modifier.weight(1f),
                )
                SecondaryOutlinedButton(
                    text = if (torchEnabled) "Flash Off" else "Flash On",
                    height = 46.dp,
                    onClick = {
                        val next = !torchEnabled
                        runCatching { cameraRef?.cameraControl?.enableTorch(next) }
                        torchEnabled = next
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    // Plate input + check button
    BrandCard(highlighted = plateInput.isNotBlank(), spacing = GaadiAddaSpacing.Sm) {
        Text(
            text = if (mode == VisitorScanMode.ENTRY) "1. Verify Detected Plate" else "1. Scan or Search Open Entry",
            style = MaterialTheme.typography.titleMedium,
            color = GaadiAddaColors.Navy,
        )
        if (lastOcrCorrected && plateInput.isNotBlank()) {
            StatusPill(
                label = "OCR AUTO-CORRECTED — VERIFY DIGITS",
                tone = PillTone.ORANGE_ACCENT,
                iconRes = R.drawable.ic_status_alert,
            )
        }
        OutlinedTextField(
            value = plateInput,
            onValueChange = {
                plateInput = it.uppercase()
                lastOcrCorrected = false
            },
            label = { Text("Vehicle Plate (e.g. MH12AB1234)") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = brandTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(
                onSearch = {
                    focus.clearFocus()
                    if (plateInput.isNotBlank()) onCheckPlate(plateInput)
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
        ) {
            PrimaryActionButton(
                text = if (mode == VisitorScanMode.EXIT) "Search Open Entry" else "Check Plate",
                enabled = plateInput.isNotBlank() && !busy,
                iconRes = R.drawable.ic_status_check,
                height = 48.dp,
                onClick = {
                    focus.clearFocus()
                    onCheckPlate(plateInput)
                },
                modifier = Modifier.weight(1f),
            )
            SecondaryOutlinedButton(
                text = "Clear",
                height = 48.dp,
                onClick = { resetScan() },
                modifier = Modifier.weight(0.55f),
            )
        }
    }

    // Actionable result / confirmation card
    if (result != null) {
        when (result.status) {
            PlateCheckStatus.UNREGISTERED_VISITOR -> {
                if (mode == VisitorScanMode.ENTRY) {
                    BrandCard(highlighted = true, spacing = GaadiAddaSpacing.Sm) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("2. Enter Visitor Name", style = MaterialTheme.typography.titleMedium, color = GaadiAddaColors.Navy)
                            StatusPill("READY TO LOG", PillTone.ORANGE_ACCENT, R.drawable.ic_status_check)
                        }
                        PlateDisplayBadge(plate = result.plateDisplay, large = true)
                        OutlinedTextField(
                            value = visitorNameInput,
                            onValueChange = { visitorNameInput = it },
                            enabled = !busy,
                            label = { Text("Visitor Full Name (required)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = brandTextFieldColors(),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AccentActionButton(
                            text = if (busy) "Saving Entry…" else "Confirm Visitor Entry",
                            loading = busy,
                            enabled = visitorNameInput.trim().length >= 2,
                            iconRes = R.drawable.ic_mode_entry,
                            height = 54.dp,
                            onClick = {
                                focus.clearFocus()
                                onConfirmVisitorEntry(result.plateDisplay, visitorNameInput.trim())
                            },
                        )
                    }
                }
            }

            PlateCheckStatus.VISITOR_OPEN_FOUND -> {
                BrandCard(highlighted = true, spacing = GaadiAddaSpacing.Sm) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Open Visitor Entry Found", style = MaterialTheme.typography.titleLarge, color = GaadiAddaColors.Navy)
                        StatusPill("INSIDE", PillTone.ORANGE_ACCENT, R.drawable.ic_status_check)
                    }
                    PlateDisplayBadge(plate = result.plateDisplay, large = true)
                    DetailRow("Visitor Name", result.visitorName ?: "—")
                    DetailRow("Entered At", formatVisitorTime(result.enteredAtIso))
                    AccentActionButton(
                        text = if (busy) "Recording Exit…" else "Confirm Visitor Exit",
                        loading = busy,
                        iconRes = R.drawable.ic_mode_exit,
                        height = 54.dp,
                        onClick = { onConfirmVisitorExit(result.plateDisplay, result.visitorEntryId) },
                    )
                }
            }

            PlateCheckStatus.VISITOR_ENTRY_CONFIRMED, PlateCheckStatus.VISITOR_EXIT_CONFIRMED -> {
                val isEntry = result.status == PlateCheckStatus.VISITOR_ENTRY_CONFIRMED
                BrandCard(spacing = GaadiAddaSpacing.Sm) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isEntry) "Visitor Entry Recorded" else "Visitor Exit Confirmed",
                            style = MaterialTheme.typography.titleLarge,
                            color = GaadiAddaColors.Navy,
                        )
                        StatusPill(
                            label = if (isEntry) "OPEN" else "CLOSED",
                            tone = PillTone.NAVY_SOLID,
                            iconRes = R.drawable.ic_status_check,
                        )
                    }
                    PlateDisplayBadge(plate = result.plateDisplay, large = true)
                    DetailRow("Visitor Name", result.visitorName ?: "—")
                    Text(result.message, style = MaterialTheme.typography.bodySmall, color = GaadiAddaColors.Navy)
                    PrimaryActionButton(
                        text = if (isEntry) "Next Visitor Entry" else "Next Visitor Exit",
                        iconRes = R.drawable.ic_nav_camera,
                        height = 50.dp,
                        onClick = { resetScan() },
                    )
                }
            }

            PlateCheckStatus.MATCHED_AUTHORIZED -> {
                BrandCard(highlighted = true, spacing = GaadiAddaSpacing.Sm) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Registered Vehicle", style = MaterialTheme.typography.titleLarge, color = GaadiAddaColors.Navy)
                        StatusPill("USE RFID", PillTone.NAVY_SOLID, R.drawable.ic_status_lock)
                    }
                    PlateDisplayBadge(plate = result.plateDisplay, large = true)
                    DetailRow("Exit Lock", if (result.exitLocked) "LOCKED (NO EXIT)" else "UNLOCKED")
                    DetailRow("Campus Presence", if (result.hasOpenVisit) "INSIDE" else "OUTSIDE")
                    Text(result.message, style = MaterialTheme.typography.bodySmall, color = GaadiAddaColors.Navy)
                }
            }

            else -> {
                BannerCard(
                    title = when (result.status) {
                        PlateCheckStatus.VISITOR_ALREADY_INSIDE -> "Visitor Already Inside"
                        PlateCheckStatus.VISITOR_NOT_FOUND -> "No Open Visitor Entry"
                        PlateCheckStatus.INVALID_FORMAT -> "Invalid Plate Format"
                        else -> "Action Needed"
                    },
                    body = result.message,
                    iconRes = R.drawable.ic_status_alert,
                    highlighted = true,
                )
            }
        }
    }

    // Active open visitor entries (quick fallback for unreadable/muddy plates on exit)
    BrandCard(secondarySurface = true, spacing = GaadiAddaSpacing.Sm) {
        Text(
            text = "Currently Inside Visitors (${openVisitors.size})",
            style = MaterialTheme.typography.titleMedium,
            color = GaadiAddaColors.Navy,
        )
        if (openVisitors.isEmpty()) {
            Text(
                text = "No open visitor vehicles recorded on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = GaadiAddaColors.Navy,
            )
        } else {
            openVisitors.forEach { v ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            plateInput = v.plateDisplay
                            scanningActive = false
                            onSelectOpenVisitorForExit(v)
                        },
                    color = GaadiAddaColors.White,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, GaadiAddaColors.Navy),
                ) {
                    Column(
                        modifier = Modifier.padding(GaadiAddaSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlateDisplayBadge(plate = v.plateDisplay, large = false)
                            StatusPill(
                                label = if (v.entrySyncStatus == "PENDING") "PENDING SYNC" else "INSIDE",
                                tone = if (v.entrySyncStatus == "PENDING") PillTone.ORANGE_ACCENT else PillTone.OUTLINED_LIGHT,
                            )
                        }
                        DetailRow("Name", v.visitorName)
                        DetailRow("Entered", formatVisitorTime(v.enteredAtIso))
                    }
                }
            }
        }
    }

    SecondaryOutlinedButton(
        text = "Back to Gate Home",
        onClick = onBackToHome,
    )
}
