package com.example.ui.screens

import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.BuildConfig
import com.example.data.ConsentPreferences
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanPrimary
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflinePrivacyPolicyScreen(
    onClose: () -> Unit,
    onOpenExternalLink: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val defaultChinese = remember {
        Locale.getDefault().language.equals("zh", ignoreCase = true)
    }
    var isChinese by remember { mutableStateOf(defaultChinese) }
    var webViewFailed by remember { mutableStateOf(false) }
    var webViewInstance by remember { mutableStateOf<WebView?>(null) }
    var loadedChineseState by remember { mutableStateOf<Boolean?>(null) }

    val surfaceColorInt = MaterialTheme.colorScheme.background.toArgb()

    val htmlContent = remember(isChinese, context) {
        readAssetHtml(
            context = context,
            assetName = if (isChinese) ConsentPreferences.ASSET_PRIVACY_ZH else ConsentPreferences.ASSET_PRIVACY_EN
        )
    }

    if (htmlContent == null) {
        webViewFailed = true
    }

    BackHandler {
        onClose()
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                webViewInstance?.destroy()
            } catch (_: Throwable) {
            }
            webViewInstance = null
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .testTag("offline_privacy_policy_screen"),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (isChinese) "隐私政策" else "Privacy Policy",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isChinese) {
                                    "离线可用 • v${BuildConfig.VERSION_NAME}"
                                } else {
                                    "Available Offline • v${BuildConfig.VERSION_NAME}"
                                },
                                fontSize = 11.sp,
                                color = CyanAccent
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("offline_privacy_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isChinese) "返回" else "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = { isChinese = !isChinese },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("offline_privacy_language_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Translate,
                            contentDescription = if (isChinese) "Switch to English" else "切换为中文",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isChinese) "English" else "简体中文",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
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
        ) {
            if (!webViewFailed && htmlContent != null) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("offline_privacy_webview"),
                    factory = { ctx ->
                        try {
                            WebView(ctx).apply {
                                setBackgroundColor(surfaceColorInt)
                                settings.apply {
                                    javaScriptEnabled = false
                                    allowFileAccess = true
                                    allowContentAccess = false
                                    cacheMode = WebSettings.LOAD_NO_CACHE
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    builtInZoomControls = false
                                    displayZoomControls = false
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val url = request?.url?.toString() ?: return false
                                        if (url.endsWith(ConsentPreferences.ASSET_PRIVACY_ZH)) {
                                            isChinese = true
                                            return true
                                        }
                                        if (url.endsWith(ConsentPreferences.ASSET_PRIVACY_EN)) {
                                            isChinese = false
                                            return true
                                        }
                                        if (url.startsWith("http://") || url.startsWith("https://")) {
                                            onOpenExternalLink(url)
                                            return true
                                        }
                                        return false
                                    }

                                    @Deprecated("Deprecated in Java")
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        url: String?
                                    ): Boolean {
                                        if (url != null && url.endsWith(ConsentPreferences.ASSET_PRIVACY_ZH)) {
                                            isChinese = true
                                            return true
                                        }
                                        if (url != null && url.endsWith(ConsentPreferences.ASSET_PRIVACY_EN)) {
                                            isChinese = false
                                            return true
                                        }
                                        if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                                            onOpenExternalLink(url)
                                            return true
                                        }
                                        return false
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            webViewFailed = true
                                        }
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?
                                    ): Boolean {
                                        webViewFailed = true
                                        return true
                                    }
                                }
                                loadDataWithBaseURL(
                                    "file:///android_asset/",
                                    htmlContent,
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                                loadedChineseState = isChinese
                                webViewInstance = this
                            }
                        } catch (_: Throwable) {
                            webViewFailed = true
                            android.view.View(ctx)
                        }
                    },
                    update = { view ->
                        val web = view as? WebView ?: return@AndroidView
                        if (loadedChineseState != isChinese) {
                            loadedChineseState = isChinese
                            web.loadDataWithBaseURL(
                                "file:///android_asset/",
                                htmlContent,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        }
                    }
                )
            } else {
                // Bulletproof native Compose offline viewer if WebView fails on any device
                OfflinePrivacyPolicyFallback(
                    isChinese = isChinese,
                    onOpenExternalLink = onOpenExternalLink
                )
            }
        }
    }
}

private fun readAssetHtml(context: Context, assetName: String): String? {
    return try {
        context.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (_: Throwable) {
        null
    }
}

@Composable
private fun OfflinePrivacyPolicyFallback(
    isChinese: Boolean,
    onOpenExternalLink: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("offline_privacy_fallback")
    ) {
        if (isChinese) {
            Text(
                text = "隐私政策 – Router Configuration",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "生效日期：2026年11月17日",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = CyanAccent
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Router Configuration 致力于保护用户的隐私。本隐私政策说明本应用如何访问和使用网络信息及设备权限。\n\n" +
                    "1. 网络信息\n本应用会访问本地网络信息，包括 Wi-Fi 名称（SSID）、网关 IP、子网掩码、DNS 以及设备 IP 地址，以提供网络配置和诊断功能。\n\n" +
                    "2. 公网 IP、网络运营商（ISP）及 IP 位置\n当设备连接互联网时，本应用会显示您的公网 IP 地址、互联网服务提供商（ISP）以及基于 IP 的大致归属地信息，用于向用户展示网络详情。\n\n" +
                    "3. 权限、位置与相机信息\n根据 Android 系统版本要求，本应用可能会请求位置权限，仅用于检测和显示当前连接的 Wi-Fi 网络名称（SSID）。本应用不会使用 GPS 追踪用户的移动轨迹，也不会主动记录或存储您的实际地理位置。当您使用二维码扫描功能时，本应用仅在本地实时使用相机权限（CAMERA）读取路由器标签，不上传或保存图像。\n\n" +
                    "4. 互联网与网络权限\n本应用使用互联网和网络访问权限，以提供网络诊断、网速测试以及网络状态信息服务。\n\n" +
                    "5. 广告与第三方服务\n本应用通过 Google AdMob 展示横幅广告和插页广告。Google 的广告服务可能会处理部分设备信息、广告标识符、IP 地址及其他数据，用于广告投放、数据分析与欺诈防范。",
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { onOpenExternalLink(ConsentPreferences.GOOGLE_PRIVACY_POLICY_URL) }) {
                Text(
                    text = "Google 隐私政策：${ConsentPreferences.GOOGLE_PRIVACY_POLICY_URL}",
                    color = CyanPrimary
                )
            }
            Text(
                text = "6. 路由器管理\n本应用通过本地网关 IP 地址提供路由器管理页面的访问入口。用户需自行输入路由器登录凭据，这些凭据不会被发送至开发者的服务器。\n\n" +
                    "7. 用户控制权\n用户可以通过设备系统设置随时管理或撤回应用权限。如果拒绝授予所需权限，部分应用功能可能无法正常运行。\n\n" +
                    "8. 开发者信息\n应用名称：Router Configuration\n开发者名称：Ismail TG Developer",
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { onOpenExternalLink(ConsentPreferences.DEVELOPER_WEBSITE_URL) }) {
                Text(
                    text = "开发者网站：${ConsentPreferences.DEVELOPER_WEBSITE_URL}",
                    color = CyanPrimary
                )
            }
            TextButton(onClick = { onOpenExternalLink(ConsentPreferences.PRIVACY_POLICY_URL) }) {
                Text(
                    text = "在线隐私政策地址：${ConsentPreferences.PRIVACY_POLICY_URL}",
                    color = CyanPrimary
                )
            }
        } else {
            Text(
                text = "Privacy Policy – Router Configuration",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Effective Date: November 17, 2026.",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = CyanAccent
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Router Configuration is committed to protecting users' privacy. This Privacy Policy explains how the application accesses and uses network information and device permissions.\n\n" +
                    "1. Network Information.\nThe application accesses local network information, including Wi-Fi SSID, Gateway IP, Subnet Mask, DNS, and device IP address, to provide network configuration and diagnostic features.\n\n" +
                    "2. Public IP, ISP and IP Location.\nWhen an internet connection is available, the application displays the public IP address, Internet Service Provider (ISP), and approximate IP-based location. This information is used to provide network details to users.\n\n" +
                    "3. Permissions, Location & Camera Access.\nThe application may request location permission to detect and display the connected Wi-Fi network name (SSID), as required by supported Android versions. The application does not use GPS to track users' movements or intentionally record or store their physical location. Camera permission (CAMERA) is used only on-device when scanning router QR labels and never uploaded.\n\n" +
                    "4. Internet and Network Permissions.\nThe application uses internet and network access permissions to provide network diagnostics, internet speed measurement, and network information services.\n\n" +
                    "5. Advertising and Third-Party Services.\nThis application displays banner and interstitial advertisements through Google AdMob. Google's advertising services may process certain device information, advertising identifiers, IP addresses, and other data for advertising, analytics, and fraud prevention.",
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { onOpenExternalLink(ConsentPreferences.GOOGLE_PRIVACY_POLICY_URL) }) {
                Text(
                    text = "Google Privacy Policy: ${ConsentPreferences.GOOGLE_PRIVACY_POLICY_URL}",
                    color = CyanPrimary
                )
            }
            Text(
                text = "6. Router Administration.\nThe application provides access to the router administration page through the local Gateway IP address. Users enter their router login credentials themselves. These credentials are not intentionally sent to the developer’s server.\n\n" +
                    "7. User Control.\nUsers can manage or revoke application permissions through their device settings. Some application features may not work properly if required permissions are denied.\n\n" +
                    "8. Developer Information.\nApplication Name: Router Configuration\nDeveloper Name: Ismail TG Developer",
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { onOpenExternalLink(ConsentPreferences.DEVELOPER_WEBSITE_URL) }) {
                Text(
                    text = "Developer Website: ${ConsentPreferences.DEVELOPER_WEBSITE_URL}",
                    color = CyanPrimary
                )
            }
            TextButton(onClick = { onOpenExternalLink(ConsentPreferences.PRIVACY_POLICY_URL) }) {
                Text(
                    text = "Online Privacy Policy: ${ConsentPreferences.PRIVACY_POLICY_URL}",
                    color = CyanPrimary
                )
            }
        }
    }
}
