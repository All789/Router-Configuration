package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import android.util.Size
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.QrImageDecoder
import com.example.data.RouterQrParser
import com.example.model.ScannedRouterConfig
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScannerScreen(
    currentGatewayIp: String,
    initialResult: ScannedRouterConfig? = null,
    onQrScanned: (ScannedRouterConfig) -> Unit,
    onOpenRouterAdmin: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isChinese = remember { Locale.getDefault().language.equals("zh", ignoreCase = true) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var scannedConfig by remember { mutableStateOf(initialResult) }
    var isTorchOn by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isZoomed2x by remember { mutableStateOf(false) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val qrDecoder = remember { QrImageDecoder() }
    val isProcessingLock = remember { AtomicBoolean(false) }

    BackHandler {
        if (scannedConfig != null && initialResult == null) {
            scannedConfig = null
            isProcessingLock.set(false)
        } else {
            onClose()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            permissionDeniedOnce = true
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.Default) {
                    qrDecoder.decodeUri(context, uri)
                }
                if (!decoded.isNullOrBlank()) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val parsed = RouterQrParser.parse(decoded)
                    scannedConfig = parsed
                    onQrScanned(parsed)
                } else {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        if (isChinese) "未在所选图片中检测到清晰的二维码，请重试"
                        else "No readable QR code found in that image. Try a clearer photo of the router label."
                    )
                }
            }
        }
    }

    val connectToScannedWifi: (ScannedRouterConfig) -> Unit = { config ->
        val ssid = config.ssid.orEmpty()
        val password = config.password
        if (!password.isNullOrBlank()) {
            onCopyText("Wi-Fi Password", password)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && ssid.isNotBlank()) {
            try {
                val builder = WifiNetworkSuggestion.Builder().setSsid(ssid)
                val sec = config.securityType.orEmpty().uppercase()
                if (!password.isNullOrBlank() && sec != "OPEN") {
                    if (sec.contains("WPA3") || sec.contains("SAE")) {
                        builder.setWpa3Passphrase(password)
                    } else {
                        builder.setWpa2Passphrase(password)
                    }
                }
                if (config.isHidden) {
                    builder.setIsHiddenSsid(true)
                }
                val suggestions = arrayListOf(builder.build())
                val intent = Intent(Settings.ACTION_WIFI_ADD_NETWORKS).apply {
                    putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, suggestions)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                try {
                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                } catch (_: Exception) {
                }
            }
        } else {
            try {
                context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        if (isChinese) "密码已复制，请在系统 Wi-Fi 设置中连接 $ssid"
                        else "Password copied. Select $ssid in Wi-Fi Settings to connect."
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isChinese) "扫描路由器标签二维码" else "Scan Router QR Label",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = if (isChinese) "自动识别默认 Wi-Fi 名称与密码" else "Auto-fetch default SSID & password",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("qr_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isChinese) "返回" else "Back"
                        )
                    }
                },
                actions = {
                    if (hasCameraPermission && scannedConfig == null && hasFlashUnit) {
                        IconButton(
                            onClick = {
                                val next = !isTorchOn
                                isTorchOn = next
                                cameraRef?.cameraControl?.enableTorch(next)
                            },
                            modifier = Modifier.testTag("qr_torch_button")
                        ) {
                            Icon(
                                imageVector = if (isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                contentDescription = if (isChinese) "手电筒" else "Toggle Flashlight",
                                tint = if (isTorchOn) WarningAmber else CyanPrimary
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("qr_gallery_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = if (isChinese) "从相册选择标签照片" else "Pick Label Photo",
                            tint = CyanPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF060B16))
        ) {
            if (scannedConfig != null) {
                ScannedRouterResultView(
                    config = scannedConfig!!,
                    currentGatewayIp = currentGatewayIp,
                    isChinese = isChinese,
                    onCopyText = onCopyText,
                    onConnectWifi = { connectToScannedWifi(scannedConfig!!) },
                    onOpenRouterAdmin = { targetUrl ->
                        onOpenRouterAdmin(targetUrl)
                    },
                    onScanAgain = {
                        scannedConfig = null
                        isProcessingLock.set(false)
                    }
                )
            } else if (!hasCameraPermission) {
                CameraPermissionPrompt(
                    isChinese = isChinese,
                    permissionDeniedOnce = permissionDeniedOnce,
                    onRequestPermission = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onOpenSettings = {
                        try {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            context.startActivity(intent)
                        } catch (_: Exception) {
                        }
                    },
                    onPickFromGallery = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
            } else {
                // Live CameraX Preview + Analyzer
                Box(modifier = Modifier.fillMaxSize()) {
                    val previewView = remember {
                        PreviewView(context).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                    }

                    DisposableEffect(lifecycleOwner, hasCameraPermission) {
                        val analysisExecutor = Executors.newSingleThreadExecutor()
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                        var activeProvider: ProcessCameraProvider? = null

                        cameraProviderFuture.addListener({
                            try {
                                val provider = cameraProviderFuture.get()
                                activeProvider = provider
                                val preview = Preview.Builder().build().also {
                                    it.setSurfaceProvider(previewView.surfaceProvider)
                                }

                                val imageAnalysis = ImageAnalysis.Builder()
                                    .setTargetResolution(Size(1280, 720))
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()

                                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                    try {
                                        if (isProcessingLock.compareAndSet(false, true)) {
                                            val decoded = qrDecoder.decodeImageProxy(imageProxy)
                                            if (!decoded.isNullOrBlank()) {
                                                val parsed = RouterQrParser.parse(decoded)
                                                ContextCompat.getMainExecutor(context).execute {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    isTorchOn = false
                                                    cameraRef?.cameraControl?.enableTorch(false)
                                                    scannedConfig = parsed
                                                    onQrScanned(parsed)
                                                }
                                            } else {
                                                isProcessingLock.set(false)
                                            }
                                        }
                                    } catch (_: Throwable) {
                                        isProcessingLock.set(false)
                                    } finally {
                                        imageProxy.close()
                                    }
                                }

                                provider.unbindAll()
                                val camera = provider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageAnalysis
                                )
                                cameraRef = camera
                                hasFlashUnit = camera.cameraInfo.hasFlashUnit()
                                cameraError = null

                                // Support tap-to-focus for small close-up router stickers
                                previewView.setOnTouchListener { v, event ->
                                    if (event.action == MotionEvent.ACTION_UP) {
                                        val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                                        val action = FocusMeteringAction.Builder(point).build()
                                        camera.cameraControl.startFocusAndMetering(action)
                                        v.performClick()
                                    }
                                    true
                                }
                            } catch (t: Throwable) {
                                cameraError = t.localizedMessage ?: "Camera unavailable"
                            }
                        }, ContextCompat.getMainExecutor(context))

                        onDispose {
                            try {
                                cameraRef?.cameraControl?.enableTorch(false)
                                activeProvider?.unbindAll()
                            } catch (_: Throwable) {
                            }
                            analysisExecutor.shutdown()
                        }
                    }

                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Scanner Reticle Overlay
                    ScannerReticleOverlay(modifier = Modifier.fillMaxSize())

                    // Top Instruction Pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 20.dp, start = 20.dp, end = 20.dp)
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                            .border(1.dp, CyanPrimary.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = cameraError ?: if (isChinese) {
                                "将摄像头对准路由器背面或底部的二维码标签（点击屏幕可对焦）"
                            } else {
                                "Align the QR code on the back or bottom of your router inside the frame (tap to focus)"
                            },
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }

                    // Bottom Quick Controls Bar (Flash, 1x/2x Zoom, Pick Photo)
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 28.dp, start = 20.dp, end = 20.dp)
                            .background(Color(0xCC0D1829), RoundedCornerShape(24.dp))
                            .border(1.dp, CyanPrimary.copy(alpha = 0.3f), RoundedCornerShape(24.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasFlashUnit) {
                            OutlinedButton(
                                onClick = {
                                    val next = !isTorchOn
                                    isTorchOn = next
                                    cameraRef?.cameraControl?.enableTorch(next)
                                },
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                    contentDescription = null,
                                    tint = if (isTorchOn) WarningAmber else CyanPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isChinese) "闪光灯" else if (isTorchOn) "Light On" else "Light",
                                    color = Color.White,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val nextZoom = !isZoomed2x
                                isZoomed2x = nextZoom
                                val zoomState = cameraRef?.cameraInfo?.zoomState?.value
                                val maxZoom = zoomState?.maxZoomRatio ?: 2f
                                val target = if (nextZoom) minOf(2.0f, maxZoom) else 1.0f
                                cameraRef?.cameraControl?.setZoomRatio(target)
                            },
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomIn,
                                contentDescription = null,
                                tint = if (isZoomed2x) CyanAccent else CyanPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isZoomed2x) "2.0x" else "1.0x",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoLibrary,
                                contentDescription = null,
                                tint = Color(0xFF003644),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isChinese) "相册" else "Photo",
                                color = Color(0xFF003644),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerReticleOverlay(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "qrScanLine")
    val laserProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laserOffset"
    )

    Canvas(
        modifier = modifier.graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
        }
    ) {
        val boxSide = (minOf(size.width, size.height) * 0.66f).coerceIn(180f, 760f)
        val left = (size.width - boxSide) / 2f
        val top = (size.height - boxSide) / 2f
        val cornerPx = 24.dp.toPx()

        // Dim surrounding background outside scan box
        drawRect(color = Color.Black.copy(alpha = 0.54f))
        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = ComposeSize(boxSide, boxSide),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            blendMode = BlendMode.Clear
        )

        // Subtle inner guide outline
        drawRoundRect(
            color = Color.White.copy(alpha = 0.22f),
            topLeft = Offset(left, top),
            size = ComposeSize(boxSide, boxSide),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = 1.5.dp.toPx())
        )

        // Glowing cyan corner brackets
        val strokeW = 4.dp.toPx()
        val arm = boxSide * 0.16f
        val right = left + boxSide
        val bottom = top + boxSide

        val bracketColor = CyanAccent
        // Top-left
        drawLine(bracketColor, Offset(left, top + arm), Offset(left, top), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top), Offset(left + arm, top), strokeW, StrokeCap.Round)
        // Top-right
        drawLine(bracketColor, Offset(right - arm, top), Offset(right, top), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, top), Offset(right, top + arm), strokeW, StrokeCap.Round)
        // Bottom-left
        drawLine(bracketColor, Offset(left, bottom - arm), Offset(left, bottom), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, bottom), Offset(left + arm, bottom), strokeW, StrokeCap.Round)
        // Bottom-right
        drawLine(bracketColor, Offset(right - arm, bottom), Offset(right, bottom), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom - arm), Offset(right, bottom), strokeW, StrokeCap.Round)

        // Animated laser beam
        val laserY = top + (boxSide * 0.1f) + (boxSide * 0.8f * laserProgress)
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, CyanAccent, Color.White, CyanAccent, Color.Transparent),
                startX = left + 16f,
                endX = right - 16f
            ),
            start = Offset(left + 16f, laserY),
            end = Offset(right - 16f, laserY),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun CameraPermissionPrompt(
    isChinese: Boolean,
    permissionDeniedOnce: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onPickFromGallery: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .background(CyanPrimary.copy(alpha = 0.16f), CircleShape)
                .border(1.5.dp, CyanPrimary.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.QrCodeScanner,
                contentDescription = null,
                tint = CyanAccent,
                modifier = Modifier.size(42.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = if (isChinese) "需要相机权限以扫描路由器二维码" else "Camera Permission Required",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = if (isChinese) {
                "请允许使用相机以扫描路由器背面或底部标签上的二维码，从而自动获取默认 Wi-Fi 名称 (SSID) 和密码。您也可以直接从相册选择标签照片。"
            } else {
                "Allow camera access to scan the QR code printed on your router's label and automatically fetch the default Wi-Fi SSID, password, and login info. Or pick an existing photo of the label."
            },
            fontSize = 13.sp,
            color = Color(0xFFB4C2D8),
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = onRequestPermission,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("qr_allow_camera_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary)
        ) {
            Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = null,
                tint = Color(0xFF003644),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isChinese) "允许相机权限" else "Allow Camera Access",
                fontWeight = FontWeight.Bold,
                color = Color(0xFF003644)
            )
        }

        if (permissionDeniedOnce) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = CyanPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isChinese) "前往应用设置开启权限" else "Open App Settings",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onPickFromGallery,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("qr_pick_photo_fallback_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PhotoLibrary,
                contentDescription = null,
                tint = CyanPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isChinese) "从相册选择标签照片 (无需相机权限)" else "Scan from Saved Photo (No Camera Needed)",
                color = CyanAccent,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ScannedRouterResultView(
    config: ScannedRouterConfig,
    currentGatewayIp: String,
    isChinese: Boolean,
    onCopyText: (String, String) -> Unit,
    onConnectWifi: () -> Unit,
    onOpenRouterAdmin: (String) -> Unit,
    onScanAgain: () -> Unit
) {
    var showWifiPassword by remember { mutableStateOf(true) }
    var showAdminPassword by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    val effectiveAdminUrl = remember(config.adminUrl, currentGatewayIp) {
        config.adminUrl ?: if (currentGatewayIp != "0.0.0.0" && currentGatewayIp.isNotBlank()) {
            "http://$currentGatewayIp"
        } else {
            "http://192.168.1.1"
        }
    }

    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + slideInVertically { it / 6 },
        exit = fadeOut()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Success Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qr_result_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .background(SuccessGreen.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isChinese) "路由器标签识别成功" else "Router Label Scanned",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BadgePill(text = config.formatLabel, color = CyanPrimary)
                            config.securityType?.let { sec ->
                                BadgePill(text = sec, color = ElectricBlue)
                            }
                            if (config.isHidden) {
                                BadgePill(
                                    text = if (isChinese) "隐藏网络" else "Hidden",
                                    color = WarningAmber
                                )
                            }
                        }
                    }
                }
            }

            // Primary Wi-Fi Credentials Card (SSID & Password)
            if (config.hasWifiCredentials) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (isChinese) "默认 Wi-Fi 配置" else "Default Wi-Fi Configuration",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        config.ssid?.let { ssid ->
                            ScannedFieldRow(
                                icon = Icons.Default.Wifi,
                                label = if (isChinese) "默认 Wi-Fi 名称 (SSID)" else "Default Wi-Fi Name (SSID)",
                                value = ssid,
                                copyTag = "qr_copy_ssid_button",
                                onCopy = { onCopyText("SSID", ssid) }
                            )
                        }

                        config.password?.let { pwd ->
                            ScannedSecretFieldRow(
                                icon = Icons.Default.Lock,
                                label = if (isChinese) "默认 Wi-Fi 密码" else "Default Wi-Fi Password",
                                value = pwd,
                                isVisible = showWifiPassword,
                                onToggleVisibility = { showWifiPassword = !showWifiPassword },
                                copyTag = "qr_copy_password_button",
                                onCopy = { onCopyText("Wi-Fi Password", pwd) }
                            )
                        }

                        if (!config.ssid.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onConnectWifi,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("qr_connect_wifi_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = null,
                                    tint = Color(0xFF003644),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isChinese) "连接此 Wi-Fi" else "Connect to Wi-Fi",
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF003644)
                                )
                            }
                        }
                    }
                }
            }

            // Router Hardware & Admin Details Card
            val hasAdminOrHardware = config.adminUrl != null || config.adminUsername != null ||
                config.adminPassword != null || config.routerModel != null ||
                config.macAddress != null || config.wpsPin != null || config.extraFields.isNotEmpty()

            if (hasAdminOrHardware) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (isChinese) "路由器管理与硬件信息" else "Router Admin & Hardware Info",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        config.adminUrl?.let { url ->
                            ScannedFieldRow(
                                icon = Icons.Default.Router,
                                label = if (isChinese) "后台管理地址" else "Admin Portal / IP",
                                value = url,
                                copyTag = "qr_copy_admin_url_button",
                                onCopy = { onCopyText("Router URL", url) }
                            )
                        }

                        config.adminUsername?.let { user ->
                            ScannedFieldRow(
                                icon = Icons.Default.Person,
                                label = if (isChinese) "默认管理账号" else "Default Admin Username",
                                value = user,
                                copyTag = "qr_copy_admin_user_button",
                                onCopy = { onCopyText("Admin User", user) }
                            )
                        }

                        config.adminPassword?.let { adminPwd ->
                            ScannedSecretFieldRow(
                                icon = Icons.Default.Key,
                                label = if (isChinese) "默认管理密码" else "Default Admin Password",
                                value = adminPwd,
                                isVisible = showAdminPassword,
                                onToggleVisibility = { showAdminPassword = !showAdminPassword },
                                copyTag = "qr_copy_admin_pass_button",
                                onCopy = { onCopyText("Admin Password", adminPwd) }
                            )
                        }

                        config.routerModel?.let { model ->
                            ScannedFieldRow(
                                icon = Icons.Default.Devices,
                                label = if (isChinese) "路由器型号" else "Router Model",
                                value = model,
                                onCopy = { onCopyText("Model", model) }
                            )
                        }

                        config.macAddress?.let { mac ->
                            ScannedFieldRow(
                                icon = Icons.Default.Devices,
                                label = "MAC / BSSID",
                                value = mac,
                                onCopy = { onCopyText("MAC", mac) }
                            )
                        }

                        config.wpsPin?.let { pin ->
                            ScannedFieldRow(
                                icon = Icons.Default.Pin,
                                label = "WPS PIN",
                                value = pin,
                                onCopy = { onCopyText("WPS PIN", pin) }
                            )
                        }

                        config.extraFields.forEach { (k, v) ->
                            ScannedFieldRow(
                                icon = Icons.Default.QrCodeScanner,
                                label = k,
                                value = v,
                                onCopy = { onCopyText(k, v) }
                            )
                        }
                    }
                }
            }

            // Primary Actions: Open Router Admin & Scan Another
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onOpenRouterAdmin(effectiveAdminUrl) },
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp)
                        .testTag("qr_open_admin_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                ) {
                    Icon(
                        imageVector = Icons.Default.Router,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isChinese) "打开路由后台" else "Router Admin",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onScanAgain,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("qr_scan_another_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isChinese) "重新扫描" else "Scan Again",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            // Raw QR Payload Box
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isChinese) "原始二维码内容" else "Raw QR Data",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = config.rawContent,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = { onCopyText("Raw QR", config.rawContent) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("qr_copy_raw_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = if (isChinese) "复制原始内容" else "Copy Raw QR Data",
                            tint = CyanPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BadgePill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
private fun ScannedFieldRow(
    icon: ImageVector,
    label: String,
    value: String,
    copyTag: String? = null,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = CyanPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier
                .size(48.dp)
                .then(if (copyTag != null) Modifier.testTag(copyTag) else Modifier)
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = "Copy $label",
                tint = CyanPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ScannedSecretFieldRow(
    icon: ImageVector,
    label: String,
    value: String,
    isVisible: Boolean,
    onToggleVisibility: () -> Unit,
    copyTag: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = CyanPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (isVisible) value else "•".repeat(value.length.coerceIn(6, 16)),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = if (isVisible) FontFamily.Monospace else FontFamily.Default,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        IconButton(
            onClick = onToggleVisibility,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = if (isVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                contentDescription = if (isVisible) "Hide $label" else "Show $label",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier
                .size(48.dp)
                .testTag(copyTag)
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = "Copy $label",
                tint = CyanPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
