package com.example

import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun adConstants_matchConfiguredIds() {
    assertEquals(
      "ca-app-pub-6058390172308737/1099959019",
      com.example.ads.AdConstants.BANNER_AD_UNIT_ID
    )
    assertEquals(
      "ca-app-pub-6058390172308737/3534550663",
      com.example.ads.AdConstants.INTERSTITIAL_AD_UNIT_ID
    )
  }

  @Test
  fun privacyPolicyUrl_isUpdated() {
    assertEquals(
      "https://ismailtgdeveloper.blogspot.com/p/privacy-policy-easy-wi-fi-configuration.html",
      com.example.data.ConsentPreferences.PRIVACY_POLICY_URL
    )
    assertEquals(
      "file:///android_asset/privacy_policy.html",
      com.example.data.ConsentPreferences.OFFLINE_PRIVACY_ASSET_URL
    )
    assertEquals(
      "file:///android_asset/privacy_policy_zh.html",
      com.example.data.ConsentPreferences.OFFLINE_PRIVACY_ZH_ASSET_URL
    )
    assertEquals(
      "https://policies.google.com/privacy",
      com.example.data.ConsentPreferences.GOOGLE_PRIVACY_POLICY_URL
    )
  }

  @Test
  fun offlinePrivacyHtmlAsset_containsExactPolicySections() {
    val candidates = listOf(
      java.io.File("app/src/main/assets/privacy_policy.html"),
      java.io.File("src/main/assets/privacy_policy.html")
    )
    val htmlFile = candidates.firstOrNull { it.exists() }
    assertNotNull("privacy_policy.html asset must exist", htmlFile)
    val content = htmlFile!!.readText()
    assertTrue(content.contains("Privacy Policy – Router Configuration"))
    assertTrue(content.contains("Effective Date: November 17, 2026."))
    assertTrue(content.contains("https://policies.google.com/privacy"))
    assertTrue(content.contains("https://ismailtgdeveloper.blogspot.com"))
    assertTrue(content.contains("https://ismailtgdeveloper.blogspot.com/p/privacy-policy-easy-wi-fi-configuration.html"))
    assertTrue(content.contains("Ismail TG Developer"))
  }

  @Test
  fun offlineChinesePrivacyHtmlAsset_containsExactPolicySections() {
    val candidates = listOf(
      java.io.File("app/src/main/assets/privacy_policy_zh.html"),
      java.io.File("src/main/assets/privacy_policy_zh.html")
    )
    val htmlFile = candidates.firstOrNull { it.exists() }
    assertNotNull("privacy_policy_zh.html asset must exist", htmlFile)
    val content = htmlFile!!.readText(Charsets.UTF_8)
    assertTrue(content.contains("隐私政策"))
    assertTrue(content.contains("2026年11月17日"))
    assertTrue(content.contains("https://policies.google.com/privacy"))
    assertTrue(content.contains("https://ismailtgdeveloper.blogspot.com"))
    assertTrue(content.contains("https://ismailtgdeveloper.blogspot.com/p/privacy-policy-easy-wi-fi-configuration.html"))
    assertTrue(content.contains("Ismail TG Developer"))
  }

  @Test
  fun parsePublicIpJson_extractsIspAcrossProviders() {
    // 1. ip-api.com where "org" is empty string "" and real ISP is in "isp"
    val ipApiJson = """{"status":"success","query":"103.10.20.30","org":"","isp":"Link3 Technologies Ltd","city":"Dhaka","country":"Bangladesh"}"""
    val ipApiParsed = com.example.data.NetworkRepository.parsePublicIpJson(ipApiJson)
    assertNotNull(ipApiParsed)
    assertEquals("103.10.20.30", ipApiParsed!!.ip)
    assertEquals("Link3 Technologies Ltd", ipApiParsed.isp)
    assertEquals("Dhaka", ipApiParsed.city)
    assertEquals("Bangladesh", ipApiParsed.country)

    // 2. ipwho.is nested connection.isp
    val ipWhoJson = """{"ip":"103.10.20.31","success":true,"city":"Chittagong","country":"Bangladesh","connection":{"asn":24389,"org":"GP","isp":"Grameenphone Ltd."}}"""
    val ipWhoParsed = com.example.data.NetworkRepository.parsePublicIpJson(ipWhoJson)
    assertNotNull(ipWhoParsed)
    assertEquals("Grameenphone Ltd.", ipWhoParsed!!.isp)

    // 3. ipinfo.io with AS prefix in org
    val ipInfoJson = """{"ip":"8.8.8.8","org":"AS15169 Google LLC","city":"Mountain View","country":"US"}"""
    val ipInfoParsed = com.example.data.NetworkRepository.parsePublicIpJson(ipInfoJson)
    assertNotNull(ipInfoParsed)
    assertEquals("Google LLC", ipInfoParsed!!.isp)

    // 4. api.ip.sb (Mainland China + global)
    val ipSbJson = """{"organization":"China Telecom","isp":"China Telecom","ip":"114.114.114.114","city":"Nanjing","country":"China"}"""
    val ipSbParsed = com.example.data.NetworkRepository.parsePublicIpJson(ipSbJson)
    assertNotNull(ipSbParsed)
    assertEquals("114.114.114.114", ipSbParsed!!.ip)
    assertEquals("China Telecom", ipSbParsed.isp)
    assertEquals("Nanjing", ipSbParsed.city)
    assertEquals("China", ipSbParsed.country)

    // 5. whois.pconline.com.cn fallback (Mainland China)
    val pconlineJson = """{"ip":"123.125.114.144","pro":"北京市","city":"北京市","addr":"北京市 联通"}"""
    val pconlineParsed = com.example.data.NetworkRepository.parsePublicIpJson(pconlineJson)
    assertNotNull(pconlineParsed)
    assertEquals("123.125.114.144", pconlineParsed!!.ip)
    assertEquals("联通", pconlineParsed.isp)
    assertEquals("北京市", pconlineParsed.city)
  }

  @Test
  fun speedTestManager_calculatesThroughputAccurately() {
    // 12,500,000 bytes in 1,000 ms == 100.0 Mbps
    assertEquals(
      100.0f,
      com.example.data.SpeedTestManager.calculateThroughputMbps(12_500_000L, 1_000L),
      0.01f
    )
    assertEquals(
      0f,
      com.example.data.SpeedTestManager.calculateThroughputMbps(0L, 1_000L),
      0.01f
    )
    assertEquals(
      0f,
      com.example.data.SpeedTestManager.calculateThroughputMbps(1_000_000L, 0L),
      0.01f
    )
  }

  @Test
  fun ooklaGaugeScale_mapsSpeedSmoothlyWithoutBackwardJumps() {
    val scale = com.example.ui.components.OoklaGaugeScale
    assertEquals(0f, scale.mapSpeedToRatio(0f), 0.001f)
    assertEquals(0.25f, scale.mapSpeedToRatio(10f), 0.001f)
    assertEquals(0.50f, scale.mapSpeedToRatio(35f), 0.001f)
    assertEquals(0.75f, scale.mapSpeedToRatio(100f), 0.001f)
    assertEquals(1.0f, scale.mapSpeedToRatio(1000f), 0.001f)
    // Verify strictly monotonic increase across high-speed range (no scale jump backward!)
    val r99 = scale.mapSpeedToRatio(99f)
    val r101 = scale.mapSpeedToRatio(101f)
    val r201 = scale.mapSpeedToRatio(201f)
    assertTrue(r101 > r99)
    assertTrue(r201 > r101)
  }

  @Test
  fun routerQrParser_parsesStandardWifiQrWithEscapes() {
    val parsed = com.example.data.RouterQrParser.parse(
      """WIFI:T:WPA;S:TP-Link_5G\;Home;P:Pass\;Word\\123;H:true;;"""
    )
    assertEquals("TP-Link_5G;Home", parsed.ssid)
    assertEquals("Pass;Word\\123", parsed.password)
    assertEquals("WPA/WPA2", parsed.securityType)
    assertTrue(parsed.isHidden)
    assertTrue(parsed.hasWifiCredentials)
  }

  @Test
  fun routerQrParser_parsesOpenWifiQr() {
    val parsed = com.example.data.RouterQrParser.parse("WIFI:T:nopass;S:GuestWiFi;;")
    assertEquals("GuestWiFi", parsed.ssid)
    assertNull(parsed.password)
    assertEquals("Open", parsed.securityType)
  }

  @Test
  fun routerQrParser_parsesMultiLineHardwareLabel() {
    val label = """
      Model: HG8245H
      SSID: Huawei-5G-A1B2
      Key: x9K2mP7q
      IP: 192.168.100.1
      User: root
      Admin Pass: adminHW
      MAC: AA:BB:CC:DD:EE:FF
      WPS PIN: 12345670
    """.trimIndent()
    val parsed = com.example.data.RouterQrParser.parse(label)
    assertEquals("HG8245H", parsed.routerModel)
    assertEquals("Huawei-5G-A1B2", parsed.ssid)
    assertEquals("x9K2mP7q", parsed.password)
    assertEquals("http://192.168.100.1", parsed.adminUrl)
    assertEquals("root", parsed.adminUsername)
    assertEquals("adminHW", parsed.adminPassword)
    assertEquals("AA:BB:CC:DD:EE:FF", parsed.macAddress)
    assertEquals("12345670", parsed.wpsPin)
  }

  @Test
  fun routerQrParser_parsesSetupUrlAndJsonLabel() {
    val urlParsed = com.example.data.RouterQrParser.parse(
      "http://192.168.1.1/?ssid=Tenda_8899&pass=87654321&user=admin"
    )
    assertEquals("Tenda_8899", urlParsed.ssid)
    assertEquals("87654321", urlParsed.password)
    assertEquals("admin", urlParsed.adminUsername)
    assertEquals("http://192.168.1.1/?ssid=Tenda_8899&pass=87654321&user=admin", urlParsed.adminUrl)

    val jsonParsed = com.example.data.RouterQrParser.parse(
      """{"ssid":"AsusRouter","password":"secret123","ip":"192.168.50.1","adminUser":"admin"}"""
    )
    assertEquals("AsusRouter", jsonParsed.ssid)
    assertEquals("secret123", jsonParsed.password)
    assertEquals("http://192.168.50.1", jsonParsed.adminUrl)
    assertEquals("admin", jsonParsed.adminUsername)
  }
}
