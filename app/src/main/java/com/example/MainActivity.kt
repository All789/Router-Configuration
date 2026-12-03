package com.example

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ads.AdConstants
import com.example.ads.AdMobBanner
import com.example.ads.InterstitialAdController
import com.example.data.ConsentPreferences
import com.example.model.ScannedRouterConfig
import com.example.ui.components.PrivacyConsentGate
import com.example.ui.components.PrivacyPolicyDialog
import com.example.ui.components.RouterLoginDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.OfflinePrivacyPolicyScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.RouterAdminWebScreen
import com.example.ui.screens.SpeedTestScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.MainViewModel
import java.util.Locale
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                RouterConfigurationApp()
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouterConfigurationApp(
    viewModel: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val consentPreferences = remember(context) { ConsentPreferences(context) }
    val isChinese = remember { Locale.getDefault().language.equals("zh", ignoreCase = true) }

    var isConsentAccepted by remember {
        mutableStateOf(consentPreferences.isPrivacyConsentAccepted())
    }
    var showOfflinePrivacyPolicy by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    // Open external browser helper (for Google Privacy Policy / Developer Website / Router links)
    val openExternalBrowser: (String) -> Unit = { url ->
        try {
            val formatted = when {
                url.startsWith("http://") || url.startsWith("https://") -> url
                else -> "https://$url"
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(formatted)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                if (isChinese) "未找到可用浏览器打开链接" else "No web browser found to open link",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // Complete Offline HTML Privacy Policy Viewer (English + Chinese, works in Mainland China & Airplane Mode)
    if (showOfflinePrivacyPolicy) {
        OfflinePrivacyPolicyScreen(
            onClose = { showOfflinePrivacyPolicy = false },
            onOpenExternalLink = { url -> openExternalBrowser(url) }
        )
        return
    }

    // Strict first-launch Privacy Policy Consent Gate before accessing any feature
    if (!isConsentAccepted) {
        PrivacyConsentGate(
            onAccept = {
                consentPreferences.setPrivacyConsentAccepted(true)
                isConsentAccepted = true
            },
            onOpenPrivacyPolicy = {
                showOfflinePrivacyPolicy = true
            },
            onExitApp = {
                activity?.finishAffinity()
            }
        )
        return
    }

    val networkInfo by viewModel.networkInfo.collectAsState()
    val publicIpInfo by viewModel.publicIpInfo.collectAsState()

    // Initialize Google Mobile Ads SDK off main thread & load network info after user consent
    val interstitialController = remember { InterstitialAdController() }
    LaunchedEffect(isConsentAccepted) {
        if (isConsentAccepted) {
            if (!publicIpInfo.querySuccess) {
                viewModel.refreshNetworkDetails()
            }
            AdConstants.initialize(context) {
                interstitialController.load(context)
            }
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val speedState by viewModel.speedTestState.collectAsState()
    val speedHistory by viewModel.speedHistory.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val lanDevices by viewModel.lanDevices.collectAsState()
    val isScanningLan by viewModel.isScanningLan.collectAsState()
    val lanScanStatus by viewModel.lanScanStatus.collectAsState()
    val pingResult by viewModel.pingResult.collectAsState()
    val scannedRouterConfigs by viewModel.scannedRouterConfigs.collectAsState()

    var showRouterLoginDialog by remember { mutableStateOf(false) }
    var inAppWebUrl by remember { mutableStateOf<String?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var selectedScannedConfig by remember { mutableStateOf<ScannedRouterConfig?>(null) }

    // Check location permission for SSID display
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasLocationPermission = isGranted
        if (isGranted) {
            viewModel.refreshNetworkDetails()
        }
    }

    // Copy to clipboard helper with immediate snackbar feedback
    val copyToClipboard: (String, String) -> Unit = { label, text ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, text)
        clipboard.setPrimaryClip(clip)
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                if (isChinese) "已复制 $label: $text" else "Copied $label: $text"
            )
        }
    }

    // Refresh helper with visible feedback
    val triggerRefresh: () -> Unit = {
        viewModel.refreshNetworkDetails()
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                if (isChinese) "正在刷新网络详情..." else "Refreshing network details..."
            )
        }
    }

    // Instant, non-blocking tab navigation (never hangs on HMS / EMUI / HarmonyOS / offline devices)
    val navigateToTab: (Int) -> Unit = { tabIndex ->
        if (selectedTab != tabIndex) {
            viewModel.setSelectedTab(tabIndex)
            interstitialController.showNonBlockingIfReady(activity)
        }
    }

    // If scanning router label QR code
    if (showQrScanner) {
        QrScannerScreen(
            currentGatewayIp = networkInfo.gatewayIp,
            initialResult = selectedScannedConfig,
            onQrScanned = { config ->
                viewModel.addScannedRouterConfig(config)
            },
            onOpenRouterAdmin = { adminUrl ->
                showQrScanner = false
                selectedScannedConfig = null
                inAppWebUrl = adminUrl
                interstitialController.showNonBlockingIfReady(activity)
            },
            onCopyText = copyToClipboard,
            onClose = {
                showQrScanner = false
                selectedScannedConfig = null
            }
        )
        return
    }

    // If viewing built-in router admin webview
    if (inAppWebUrl != null) {
        RouterAdminWebScreen(
            initialUrl = inAppWebUrl!!,
            onClose = {
                inAppWebUrl = null
                interstitialController.showNonBlockingIfReady(activity)
            },
            onOpenExternalBrowser = { url -> openExternalBrowser(url) },
            onCopyUrl = { url -> copyToClipboard("Router URL", url) }
        )
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.router_main_banner),
                            contentDescription = "App Logo",
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Router Configuration",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = triggerRefresh,
                        modifier = Modifier.testTag("app_bar_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = if (isChinese) "刷新" else "Refresh",
                            tint = CyanPrimary
                        )
                    }

                    IconButton(
                        onClick = { showOfflinePrivacyPolicy = true },
                        modifier = Modifier.testTag("app_bar_privacy_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Policy,
                            contentDescription = if (isChinese) "隐私政策" else "Privacy Policy",
                            tint = CyanPrimary
                        )
                    }

                    IconButton(
                        onClick = { showPrivacyDialog = true },
                        modifier = Modifier.testTag("app_bar_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = if (isChinese) "关于与隐私" else "About and Privacy",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar(
                modifier = Modifier.testTag("bottom_nav_bar"),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { navigateToTab(0) },
                    icon = { Icon(Icons.Default.Router, contentDescription = if (isChinese) "路由器" else "Dashboard") },
                    label = {
                        Text(
                            text = if (isChinese) "路由器" else "Router",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    modifier = Modifier.testTag("nav_tab_router"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF003644),
                        indicatorColor = CyanPrimary
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { navigateToTab(1) },
                    icon = { Icon(Icons.Default.Speed, contentDescription = if (isChinese) "测速" else "Speed Test") },
                    label = {
                        Text(
                            text = if (isChinese) "测速" else "Speed",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    modifier = Modifier.testTag("nav_tab_speed"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF003644),
                        indicatorColor = CyanPrimary
                    )
                )

                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { navigateToTab(2) },
                    icon = { Icon(Icons.Default.Build, contentDescription = if (isChinese) "工具" else "Tools") },
                    label = {
                        Text(
                            text = if (isChinese) "工具" else "Tools",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    modifier = Modifier.testTag("nav_tab_tools"),
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF003644),
                        indicatorColor = CyanPrimary
                    )
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "tabContent"
                ) { targetTab ->
                    when (targetTab) {
                        0 -> DashboardScreen(
                            networkInfo = networkInfo,
                            publicIpInfo = publicIpInfo,
                            isRefreshing = isRefreshing,
                            hasLocationPermission = hasLocationPermission,
                            latestScannedConfig = scannedRouterConfigs.firstOrNull(),
                            onRequestLocationPermission = {
                                permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                            },
                            onOpenRouterLogin = { showRouterLoginDialog = true },
                            onOpenQrScanner = {
                                selectedScannedConfig = null
                                showQrScanner = true
                            },
                            onRefresh = triggerRefresh,
                            onCopyText = copyToClipboard,
                            onNavigateToSpeedTest = { navigateToTab(1) },
                            onNavigateToTools = { navigateToTab(2) },
                            onOpenPrivacyPolicy = { showOfflinePrivacyPolicy = true }
                        )

                        1 -> SpeedTestScreen(
                            speedState = speedState,
                            history = speedHistory,
                            currentSsid = networkInfo.ssid,
                            ispName = publicIpInfo.isp,
                            onStartTest = { viewModel.startSpeedTest() },
                            onCancelTest = { viewModel.cancelSpeedTest() },
                            onClearHistory = { viewModel.clearSpeedHistory() }
                        )

                        2 -> ToolsScreen(
                            networkInfo = networkInfo,
                            lanDevices = lanDevices,
                            isScanningLan = isScanningLan,
                            lanScanStatus = lanScanStatus,
                            pingResult = pingResult,
                            scannedConfigs = scannedRouterConfigs,
                            onOpenQrScanner = {
                                selectedScannedConfig = null
                                showQrScanner = true
                            },
                            onSelectScannedConfig = { config ->
                                selectedScannedConfig = config
                                showQrScanner = true
                            },
                            onScanLan = { viewModel.scanLanDevices() },
                            onRunPing = { host -> viewModel.runPingTest(host) },
                            onCopyText = copyToClipboard
                        )
                    }
                }
            }

            // Anchored Banner Ad cleanly docked above bottom NavigationBar
            AdMobBanner(modifier = Modifier.fillMaxWidth())
        }
    }

    // Router Login Options Dialog
    if (showRouterLoginDialog) {
        RouterLoginDialog(
            gatewayIp = networkInfo.gatewayIp,
            onDismiss = { showRouterLoginDialog = false },
            onOpenBuiltInBrowser = { url ->
                showRouterLoginDialog = false
                inAppWebUrl = url
                interstitialController.showNonBlockingIfReady(activity)
            },
            onOpenExternalBrowser = { url ->
                showRouterLoginDialog = false
                openExternalBrowser(url)
                interstitialController.showNonBlockingIfReady(activity)
            },
            onCopyGateway = { url ->
                copyToClipboard("Router URL", url)
            }
        )
    }

    // Privacy Policy and Developer Dialog
    if (showPrivacyDialog) {
        PrivacyPolicyDialog(
            onDismiss = { showPrivacyDialog = false },
            onOpenOfflinePrivacyPolicy = { showOfflinePrivacyPolicy = true }
        )
    }
}
