package com.example.data

import com.example.model.ScannedRouterConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.net.URLDecoder

object RouterQrParser {

    private val IPV4_REGEX = Regex("""\b(?:25[0-5]|2[0-4]\d|[01]?\d\d?)(?:\.(?:25[0-5]|2[0-4]\d|[01]?\d\d?)){3}\b""")
    private val MAC_REGEX = Regex("""\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\b|\b[0-9A-Fa-f]{12}\b""")
    private val jsonMapAdapter by lazy {
        val moshi = Moshi.Builder().build()
        val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        moshi.adapter<Map<String, Any?>>(type)
    }

    fun parse(rawInput: String): ScannedRouterConfig {
        val raw = rawInput.trim()
        if (raw.isEmpty()) {
            return ScannedRouterConfig(rawContent = "", formatLabel = "Empty QR")
        }

        // 1. Standard Wi-Fi QR: WIFI:T:WPA;S:MyRouter;P:SecretPass;H:false;;
        if (raw.startsWith("WIFI:", ignoreCase = true)) {
            return parseWifiUri(raw)
        }

        // 2. JSON-formatted router sticker payload
        if (raw.startsWith("{") && raw.endsWith("}")) {
            parseJsonPayload(raw)?.let { return it }
        }

        // 3. Router Admin / Setup URL (e.g., http://192.168.1.1/?ssid=...&pass=...)
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return parseUrlPayload(raw)
        }

        // 4. Structured Key-Value router hardware label (multi-line, semicolon, or comma delimited)
        parseKeyValueLabel(raw)?.let { return it }

        // 5. Bare IP or router portal host (e.g., 192.168.1.1 or tplinkwifi.net)
        val trimmedSingle = raw.lines().firstOrNull()?.trim().orEmpty()
        if (IPV4_REGEX.matches(trimmedSingle) || looksLikeRouterHost(trimmedSingle)) {
            val normalizedUrl = "http://$trimmedSingle"
            return ScannedRouterConfig(
                rawContent = raw,
                formatLabel = "Router Admin Address",
                adminUrl = normalizedUrl
            )
        }

        // 6. Generic fallback with heuristic extraction (IP / MAC if present)
        val detectedIp = IPV4_REGEX.find(raw)?.value?.let { "http://$it" }
        val detectedMac = MAC_REGEX.find(raw)?.value
        return ScannedRouterConfig(
            rawContent = raw,
            formatLabel = "Router Label Text",
            adminUrl = detectedIp,
            macAddress = detectedMac
        )
    }

    private fun parseWifiUri(raw: String): ScannedRouterConfig {
        val body = raw.substring(5)
        val tokens = splitEscaped(body, ';')
        var ssid: String? = null
        var password: String? = null
        var security: String? = null
        var hidden = false
        val extras = linkedMapOf<String, String>()

        for (token in tokens) {
            if (token.isBlank()) continue
            val colonIdx = token.indexOf(':')
            if (colonIdx <= 0) continue
            val key = token.substring(0, colonIdx).trim().uppercase()
            val value = unescapeWifiValue(token.substring(colonIdx + 1))
            when (key) {
                "S" -> ssid = value.takeIf { it.isNotEmpty() }
                "P" -> password = value.takeIf { it.isNotEmpty() }
                "T" -> security = normalizeSecurity(value)
                "H" -> hidden = value.equals("true", ignoreCase = true)
                else -> if (value.isNotBlank()) extras[key] = value
            }
        }

        if (security == null) {
            security = if (password.isNullOrBlank()) "Open" else "WPA/WPA2"
        }

        return ScannedRouterConfig(
            rawContent = raw,
            formatLabel = "Wi-Fi QR Code",
            ssid = ssid,
            password = password,
            securityType = security,
            isHidden = hidden,
            extraFields = extras
        )
    }

    private fun parseJsonPayload(raw: String): ScannedRouterConfig? {
        return try {
            val map = jsonMapAdapter.fromJson(raw) ?: return null
            var ssid: String? = null
            var password: String? = null
            var security: String? = null
            var adminUrl: String? = null
            var adminUser: String? = null
            var adminPass: String? = null
            var model: String? = null
            var mac: String? = null
            var wpsPin: String? = null
            val extras = linkedMapOf<String, String>()

            for ((k, rawVal) in map) {
                val v = when (rawVal) {
                    null -> ""
                    is Double -> if (rawVal % 1.0 == 0.0) rawVal.toLong().toString() else rawVal.toString()
                    else -> rawVal.toString()
                }.trim()
                if (v.isEmpty()) continue
                when (canonicalKey(k)) {
                    FieldRole.SSID -> if (ssid == null) ssid = v
                    FieldRole.WIFI_PASS -> if (password == null) password = v
                    FieldRole.SECURITY -> if (security == null) security = normalizeSecurity(v)
                    FieldRole.ADMIN_URL -> if (adminUrl == null) adminUrl = normalizeAdminUrl(v)
                    FieldRole.ADMIN_USER -> if (adminUser == null) adminUser = v
                    FieldRole.ADMIN_PASS -> if (adminPass == null) adminPass = v
                    FieldRole.MODEL -> if (model == null) model = v
                    FieldRole.MAC -> if (mac == null) mac = v
                    FieldRole.WPS_PIN -> if (wpsPin == null) wpsPin = v
                    FieldRole.OTHER -> extras[k] = v
                }
            }

            ScannedRouterConfig(
                rawContent = raw,
                formatLabel = "Router Configuration Label",
                ssid = ssid,
                password = password,
                securityType = security,
                adminUrl = adminUrl,
                adminUsername = adminUser,
                adminPassword = adminPass,
                routerModel = model,
                macAddress = mac,
                wpsPin = wpsPin,
                extraFields = extras
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseUrlPayload(raw: String): ScannedRouterConfig {
        val cleanUrl = raw.trim()
        val queryIndex = cleanUrl.indexOf('?')
        var ssid: String? = null
        var password: String? = null
        var adminUser: String? = null
        var adminPass: String? = null
        var model: String? = null
        var mac: String? = null
        var wpsPin: String? = null
        val extras = linkedMapOf<String, String>()

        if (queryIndex != -1 && queryIndex + 1 < cleanUrl.length) {
            val query = cleanUrl.substring(queryIndex + 1).substringBefore('#')
            for (pair in query.split('&')) {
                val eqIdx = pair.indexOf('=')
                if (eqIdx <= 0) continue
                val k = decodeUrlPart(pair.substring(0, eqIdx)).trim()
                val v = decodeUrlPart(pair.substring(eqIdx + 1)).trim()
                if (k.isEmpty() || v.isEmpty()) continue
                when (canonicalKey(k)) {
                    FieldRole.SSID -> if (ssid == null) ssid = v
                    FieldRole.WIFI_PASS -> if (password == null) password = v
                    FieldRole.ADMIN_USER -> if (adminUser == null) adminUser = v
                    FieldRole.ADMIN_PASS -> if (adminPass == null) adminPass = v
                    FieldRole.MODEL -> if (model == null) model = v
                    FieldRole.MAC -> if (mac == null) mac = v
                    FieldRole.WPS_PIN -> if (wpsPin == null) wpsPin = v
                    FieldRole.ADMIN_URL, FieldRole.SECURITY, FieldRole.OTHER -> extras[k] = v
                }
            }
        }

        val hasWifiData = !ssid.isNullOrBlank() || !password.isNullOrBlank()
        return ScannedRouterConfig(
            rawContent = raw,
            formatLabel = if (hasWifiData) "Router Setup & Wi-Fi QR" else "Router Admin URL",
            ssid = ssid,
            password = password,
            securityType = if (hasWifiData && !password.isNullOrBlank()) "WPA/WPA2" else null,
            adminUrl = cleanUrl,
            adminUsername = adminUser,
            adminPassword = adminPass,
            routerModel = model,
            macAddress = mac,
            wpsPin = wpsPin,
            extraFields = extras
        )
    }

    private fun parseKeyValueLabel(raw: String): ScannedRouterConfig? {
        val rawSegments = if (raw.contains('\n')) {
            raw.lines()
        } else if (raw.contains(';')) {
            raw.split(';')
        } else {
            raw.split(',')
        }

        var ssid: String? = null
        var password: String? = null
        var security: String? = null
        var adminUrl: String? = null
        var adminUser: String? = null
        var adminPass: String? = null
        var model: String? = null
        var mac: String? = null
        var wpsPin: String? = null
        val extras = linkedMapOf<String, String>()
        var matchedPairs = 0

        for (segment in rawSegments) {
            val line = segment.trim()
            if (line.isEmpty()) continue
            val sepIdx = findKeySeparator(line)
            if (sepIdx <= 0) continue

            val key = line.substring(0, sepIdx).trim()
            val value = line.substring(sepIdx + 1).trim().trim('"')
            if (key.isEmpty() || value.isEmpty()) continue

            // Avoid misclassifying standalone URLs like http://192.168.1.1 or MAC addresses as key:value
            if (key.equals("http", ignoreCase = true) || key.equals("https", ignoreCase = true)) continue
            if (key.length == 2 && MAC_REGEX.matches(line)) continue

            matchedPairs++
            when (canonicalKey(key)) {
                FieldRole.SSID -> if (ssid == null) ssid = value
                FieldRole.WIFI_PASS -> if (password == null) password = value
                FieldRole.SECURITY -> if (security == null) security = normalizeSecurity(value)
                FieldRole.ADMIN_URL -> if (adminUrl == null) adminUrl = normalizeAdminUrl(value)
                FieldRole.ADMIN_USER -> if (adminUser == null) adminUser = value
                FieldRole.ADMIN_PASS -> if (adminPass == null) adminPass = value
                FieldRole.MODEL -> if (model == null) model = value
                FieldRole.MAC -> if (mac == null) mac = value
                FieldRole.WPS_PIN -> if (wpsPin == null) wpsPin = value
                FieldRole.OTHER -> extras[key] = value
            }
        }

        val hasRouterField = ssid != null || password != null || adminUrl != null ||
            adminUser != null || adminPass != null || model != null || mac != null || wpsPin != null

        if (matchedPairs == 0 || !hasRouterField) return null

        return ScannedRouterConfig(
            rawContent = raw,
            formatLabel = "Router Hardware Label",
            ssid = ssid,
            password = password,
            securityType = security ?: if (!ssid.isNullOrBlank() && !password.isNullOrBlank()) "WPA/WPA2" else null,
            adminUrl = adminUrl,
            adminUsername = adminUser,
            adminPassword = adminPass,
            routerModel = model,
            macAddress = mac,
            wpsPin = wpsPin,
            extraFields = extras
        )
    }

    private fun findKeySeparator(line: String): Int {
        val colonIdx = line.indexOf(':')
        val eqIdx = line.indexOf('=')
        return when {
            colonIdx > 0 && eqIdx > 0 -> minOf(colonIdx, eqIdx)
            colonIdx > 0 -> colonIdx
            eqIdx > 0 -> eqIdx
            else -> -1
        }
    }

    private enum class FieldRole {
        SSID, WIFI_PASS, SECURITY, ADMIN_URL, ADMIN_USER, ADMIN_PASS, MODEL, MAC, WPS_PIN, OTHER
    }

    private fun canonicalKey(rawKey: String): FieldRole {
        val k = rawKey.lowercase().replace(Regex("""[\s_-]+"""), "")
        return when {
            k in setOf("ssid", "ssid1", "ssid2", "ssid24g", "ssid5g", "wifi", "wifiname", "wlan", "network", "networkname", "wirelessname", "defaultssid") ->
                FieldRole.SSID
            k in setOf("adminpassword", "adminpass", "adminpwd", "webpassword", "webpass", "loginpassword", "loginpass", "devicepassword", "routerpassword", "routerpass") ->
                FieldRole.ADMIN_PASS
            k in setOf("password", "pass", "pwd", "wifikey", "wifipass", "wifipassword", "wlankey", "wlanpass", "wpakey", "wpa2key", "psk", "presharedkey", "key", "securitykey", "wirelesskey", "wirelesspassword", "networkkey", "defaultpassword", "defaultkey") ->
                FieldRole.WIFI_PASS
            k in setOf("security", "encryption", "auth", "authtype", "sectype") ->
                FieldRole.SECURITY
            k in setOf("ip", "gateway", "gatewayip", "routerip", "adminip", "url", "web", "weburl", "adminurl", "loginurl", "manageurl", "defaultaccess", "loginaddress", "ipaddress") ->
                FieldRole.ADMIN_URL
            k in setOf("user", "username", "adminuser", "loginuser", "account", "defaultuser", "defaultusername") ->
                FieldRole.ADMIN_USER
            k in setOf("model", "modelno", "devicemodel", "router", "brand", "vendor", "product") ->
                FieldRole.MODEL
            k in setOf("mac", "macaddress", "bssid", "wanmac", "wlanmac") ->
                FieldRole.MAC
            k in setOf("wps", "wpspin", "pin", "pincode") ->
                FieldRole.WPS_PIN
            else -> FieldRole.OTHER
        }
    }

    private fun normalizeSecurity(raw: String): String {
        val upper = raw.trim().uppercase()
        return when {
            upper.contains("SAE") || upper.contains("WPA3") -> "WPA3"
            upper.contains("WPA") -> "WPA/WPA2"
            upper.contains("WEP") -> "WEP"
            upper == "NOPASS" || upper == "NONE" || upper == "OPEN" -> "Open"
            upper.isEmpty() -> "WPA/WPA2"
            else -> raw.trim()
        }
    }

    private fun normalizeAdminUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    private fun looksLikeRouterHost(text: String): Boolean {
        if (text.contains(' ') || text.length > 80 || !text.contains('.')) return false
        val lower = text.lowercase()
        return lower.endsWith(".net") || lower.endsWith(".local") ||
            lower.endsWith(".com") || lower.contains("router") ||
            lower.contains("tplink") || lower.contains("tenda") ||
            lower.contains("asus") || lower.contains("miwifi") ||
            lower.contains("huawei") || lower.contains("dlink")
    }

    private fun splitEscaped(input: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var escaped = false
        for (ch in input) {
            if (escaped) {
                current.append('\\').append(ch)
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == delimiter) {
                result.add(current.toString())
                current.clear()
            } else {
                current.append(ch)
            }
        }
        if (escaped) current.append('\\')
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }

    private fun unescapeWifiValue(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length) {
                sb.append(input[i + 1])
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun decodeUrlPart(value: String): String {
        return try {
            URLDecoder.decode(value, "UTF-8")
        } catch (_: Exception) {
            value
        }
    }
}
