package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.ConsentPreferences
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanPrimary
import java.util.Locale

@Composable
fun PrivacyPolicyDialog(
    onDismiss: () -> Unit,
    onOpenOfflinePrivacyPolicy: () -> Unit
) {
    val scrollState = rememberScrollState()
    val isChinese = remember {
        Locale.getDefault().language.equals("zh", ignoreCase = true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = CyanPrimary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (isChinese) "隐私政策与开发者信息" else "Privacy Policy & Developer",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.router_main_banner),
                        contentDescription = "App Logo",
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Router Configuration",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isChinese) {
                                "当前版本：v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
                            } else {
                                "Installed Version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = CyanAccent
                        )
                        Text(
                            text = if (isChinese) "支持中英文离线隐私政策" else "Offline Privacy Policy (EN / 中文)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = CyanPrimary,
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier
                                .testTag("dialog_read_offline_privacy_link")
                                .clickable {
                                    onDismiss()
                                    onOpenOfflinePrivacyPolicy()
                                }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = {
                        onDismiss()
                        onOpenOfflinePrivacyPolicy()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_open_offline_privacy_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary)
                ) {
                    Icon(
                        imageVector = Icons.Default.Policy,
                        contentDescription = null,
                        tint = Color(0xFF003644),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isChinese) "查看完整隐私政策（离线可用）" else "Open Full Privacy Policy (Offline)",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF003644)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = if (isChinese) {
                        "1. 数据收集与隐私\n本应用仅在本地设备处理局域网信息（Wi-Fi SSID、网关 IP、子网掩码、DNS），不会向外部服务器收集、传输或出售您的路由器密码或登录凭据。\n\n" +
                            "2. 权限透明说明\n• 网络权限：用于连接诊断与测速功能。\n• 位置权限：Android 系统要求授予位置权限以读取已连接的 Wi-Fi 名称（SSID），本应用不会追踪或记录您的地理位置。\n• 相机权限：仅在主动扫描路由器标签二维码时于本地实时识别，不拍照留存或上传。\n\n" +
                            "3. 开发者信息\n开发者：Ismail TG Developer\n网站：${ConsentPreferences.PRIVACY_POLICY_DOMAIN}\n隐私政策链接：${ConsentPreferences.PRIVACY_POLICY_URL}"
                    } else {
                        "1. Data Collection & Privacy\nThis application processes local network details (Wi-Fi SSID, Gateway IP, Subnet, DNS) entirely on your device. We do NOT collect, transmit, or sell your Wi-Fi passwords, router credentials, or network logs to any external server.\n\n" +
                            "2. Permissions & Transparent Usage\n• INTERNET & Network State: Used strictly for connection diagnostics and internet speed measurement.\n• ACCESS_FINE_LOCATION: Mandated by Android to read the connected Wi-Fi Network Name (SSID). Location coordinates are never recorded, tracked, or stored.\n• CAMERA: Used solely on-device when scanning router label QR codes; frames are never saved or uploaded.\n\n" +
                            "3. Offline Privacy Policy\nTap 'Open Full Privacy Policy (Offline)' above to read the complete policy in English or Chinese anytime without internet.\n\n" +
                            "4. Developer Information\nDeveloper: Ismail TG Developer\nWebsite: ${ConsentPreferences.PRIVACY_POLICY_DOMAIN}"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onOpenOfflinePrivacyPolicy()
                }
            ) {
                Text(if (isChinese) "隐私政策" else "Privacy Policy")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isChinese) "关闭" else "Close")
            }
        }
    )
}
