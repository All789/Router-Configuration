package com.example.data

import android.content.Context

class ConsentPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isPrivacyConsentAccepted(): Boolean {
        return prefs.getBoolean(KEY_PRIVACY_CONSENT_ACCEPTED, false)
    }

    fun setPrivacyConsentAccepted(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_PRIVACY_CONSENT_ACCEPTED, accepted).apply()
    }

    companion object {
        private const val PREFS_NAME = "easy_router_consent_prefs"
        private const val KEY_PRIVACY_CONSENT_ACCEPTED = "privacy_policy_accepted"
        const val ASSET_PRIVACY_EN = "privacy_policy.html"
        const val ASSET_PRIVACY_ZH = "privacy_policy_zh.html"
        const val OFFLINE_PRIVACY_ASSET_URL = "file:///android_asset/privacy_policy.html"
        const val OFFLINE_PRIVACY_ZH_ASSET_URL = "file:///android_asset/privacy_policy_zh.html"
        const val GOOGLE_PRIVACY_POLICY_URL = "https://policies.google.com/privacy"
        const val DEVELOPER_WEBSITE_URL = "https://ismailtgdeveloper.blogspot.com"
        const val PRIVACY_POLICY_URL =
            "https://ismailtgdeveloper.blogspot.com/p/privacy-policy-easy-wi-fi-configuration.html"
        const val PRIVACY_POLICY_DOMAIN = "ismailtgdeveloper.blogspot.com"
    }
}
