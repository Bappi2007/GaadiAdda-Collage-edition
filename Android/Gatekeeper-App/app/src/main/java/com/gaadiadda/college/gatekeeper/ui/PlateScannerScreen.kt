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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gaadiadda.college.gatekeeper.R
import com.gaadiadda.college.gatekeeper.domain.IndianPlateParser
import com.gaadiadda.college.gatekeeper.domain.PlateCheckResult
import com.gaadiadda.college.gatekeeper.domain.PlateCheckStatus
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
import java.util.concurrent.Executors

/**
 * Offline vehicle number plate scanner using CameraX + Google ML Kit bundled Latin OCR model.
 *
 * Security & privacy invariants:
 * - Strict 4-colour palette (#082B68, #FF6900, #FFFFFF, #F3F6FA).
 * - Frames are analyzed strictly in memory and closed immediately; NO image is ever saved.
 * - Read-only screening helper for non-students/visitors and visual verification.
 * - OCR NEVER authorizes entry or exit; RFID + server rules remain mandatory.
 */
@Composable
fun PlateScannerScreen(
    result: PlateCheckResult?,
    onCheckPlate: (String) -> Unit,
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
    var lastOcrCorrected by remember { mutableStateOf(false) }
    var lastOcrSeries by remember { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val ocrAnalyzer = remember {
        PlateOcrAnalyzer(
            onPlateDetected = { parsed: IndianPlateParser.ParsedPlate ->
                // Freeze preview on confident 2-frame read so gatekeeper can inspect & manually correct.
                plateInput = parsed.plateDisplay
                lastOcrCorrected = parsed.correctedFromOcr
                lastOcrSeries = parsed.seriesType
                scanningActive = false
            },
            isPaused = { !scanningActive },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { cameraRef?.cameraControl?.enableTorch(false) }
            ocrAnalyzer.close()
            analyzerExecutor.shutdown()
        }
    }

    // Header card
    BrandCard(spacing = GaadiAddaSpacing.Sm) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Offline Plate Check",
                style = MaterialTheme.typography.titleLarge,
                color = GaadiAddaColors.Navy,
            )
            StatusPill(
                label = "READ-ONLY OCR",
                tone = PillTone.ORANGE_ACCENT,
                iconRes = R.drawable.ic_nav_camera,
            )
        }
        Text(
            text = "For non-student/visitor screening & visual plate lookup. Runs 100% offline using bundled ML Kit. No vehicle images are stored.",
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
        )
        BannerCard(
            title = "OCR Cannot Authorize Entry or Exit",
            body = "Registered vehicles still require the driver's college RFID card. Unregistered/visitor plates must follow campus security desk procedure.",
            iconRes = R.drawable.ic_status_lock,
            highlighted = false,
        )
    }

    // CameraX preview card
    BrandCard(spacing = GaadiAddaSpacing.Sm, padding = GaadiAddaSpacing.Md) {
        if (!hasCameraPermission) {
            BannerCard(
                title = "Camera Permission Needed",
                body = if (permissionDeniedOnce) {
                    "Camera access was denied. You can still type and verify any plate manually below."
                } else {
                    "Grant camera access to scan Indian vehicle plates offline. Frames stay in memory only."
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
                    .height(220.dp)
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
                                    val cam = provider.bindToLifecycle(
                                        lifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        analysis,
                                    )
                                    cameraRef = cam
                                }.onFailure {
                                    cameraError = "Could not start camera preview. Use manual input below."
                                }
                            },
                            ContextCompat.getMainExecutor(ctx),
                        )
                        previewView
                    },
                )

                // High-contrast plate framing guide (Navy/Orange only)
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .height(74.dp)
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
                        text = if (scanningActive) "ALIGN PLATE INSIDE FRAME" else "CAPTURED — VERIFY BELOW",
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
                    text = if (scanningActive) "Pause Scan" else "Resume Scan",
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

    // Manual correction & confirmation card
    BrandCard(highlighted = plateInput.isNotBlank(), spacing = GaadiAddaSpacing.Sm) {
        Text(
            text = "Confirm or Correct Plate Number",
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
                lastOcrSeries = null
            },
            label = { Text("Indian Plate (e.g. MH12AB1234 or 22BH1234AA)") },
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
            AccentActionButton(
                text = "Check Plate",
                enabled = plateInput.isNotBlank(),
                iconRes = R.drawable.ic_status_check,
                height = 50.dp,
                onClick = {
                    focus.clearFocus()
                    onCheckPlate(plateInput)
                },
                modifier = Modifier.weight(1f),
            )
            SecondaryOutlinedButton(
                text = "Clear",
                height = 50.dp,
                onClick = {
                    plateInput = ""
                    lastOcrCorrected = false
                    lastOcrSeries = null
                    ocrAnalyzer.resetConsensus()
                    onClearResult()
                    scanningActive = true
                },
                modifier = Modifier.weight(0.6f),
            )
        }
    }

    // Read-only screening result card (ZERO authorization button!)
    if (result != null) {
        val isMatched = result.status == PlateCheckStatus.MATCHED_AUTHORIZED
        BrandCard(
            highlighted = !isMatched,
            spacing = GaadiAddaSpacing.Sm,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when (result.status) {
                        PlateCheckStatus.MATCHED_AUTHORIZED -> "Registered Vehicle"
                        PlateCheckStatus.UNREGISTERED_VISITOR -> "Unregistered / Visitor"
                        PlateCheckStatus.INVALID_FORMAT -> "Invalid Plate Format"
                        PlateCheckStatus.INITIAL_SYNC_REQUIRED -> "Sync Required"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = GaadiAddaColors.Navy,
                )
                StatusPill(
                    label = when (result.status) {
                        PlateCheckStatus.MATCHED_AUTHORIZED -> "MATCHED"
                        PlateCheckStatus.UNREGISTERED_VISITOR -> "VISITOR"
                        PlateCheckStatus.INVALID_FORMAT -> "INVALID"
                        PlateCheckStatus.INITIAL_SYNC_REQUIRED -> "NO DATA"
                    },
                    tone = if (isMatched) PillTone.NAVY_SOLID else PillTone.ORANGE_ACCENT,
                    iconRes = if (isMatched) R.drawable.ic_status_check else R.drawable.ic_status_alert,
                )
            }
            if (result.plateDisplay.isNotBlank()) {
                PlateDisplayBadge(plate = result.plateDisplay, large = true)
            }
            if (isMatched) {
                DetailRow("Status", result.vehicleStatus ?: "ACTIVE")
                DetailRow("Type", result.vehicleType ?: "Not specified")
                DetailRow("Exit Lock", if (result.exitLocked) "LOCKED (NO EXIT)" else "UNLOCKED")
                DetailRow("Campus Presence", if (result.hasOpenVisit) "INSIDE" else "OUTSIDE")
            }
            if (!lastOcrSeries.isNullOrBlank()) {
                DetailRow("Plate Series", lastOcrSeries ?: "STATE")
            }
            Text(
                text = result.message,
                style = MaterialTheme.typography.bodySmall,
                color = GaadiAddaColors.Navy,
            )
            PrimaryActionButton(
                text = "Scan Next Plate",
                iconRes = R.drawable.ic_nav_camera,
                height = 48.dp,
                onClick = {
                    plateInput = ""
                    lastOcrCorrected = false
                    lastOcrSeries = null
                    ocrAnalyzer.resetConsensus()
                    onClearResult()
                    scanningActive = true
                },
            )
        }
    }

    SecondaryOutlinedButton(
        text = "Back to Gate Home",
        onClick = onBackToHome,
    )
}
