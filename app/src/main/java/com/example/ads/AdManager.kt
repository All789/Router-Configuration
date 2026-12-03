package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object AdConstants {
    const val BANNER_AD_UNIT_ID = "ca-app-pub-6058390172308737/1099959019"
    const val INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-6058390172308737/3534550663"
    private const val TAG = "EasyRouterAds"
    private const val INTERSTITIAL_COOLDOWN_MS = 45_000L

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initStarted = AtomicBoolean(false)

    var isReady by mutableStateOf(false)
        private set

    fun isPlayServicesAvailable(context: Context): Boolean {
        return try {
            val status = GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(context.applicationContext)
            status == ConnectionResult.SUCCESS
        } catch (_: Throwable) {
            false
        }
    }

    fun initialize(context: Context, onReady: () -> Unit = {}) {
        val appContext = context.applicationContext
        if (isReady) {
            onReady()
            return
        }
        if (!initStarted.compareAndSet(false, true)) {
            return
        }
        bgScope.launch {
            if (!isPlayServicesAvailable(appContext)) {
                return@launch
            }
            try {
                MobileAds.initialize(appContext) {
                    isReady = true
                    CoroutineScope(Dispatchers.Main).launch {
                        onReady()
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "AdMob init skipped or failed: ${t.message}")
            }
        }
    }

    fun cooldownMs(): Long = INTERSTITIAL_COOLDOWN_MS
}

class InterstitialAdController {
    private var interstitialAd: InterstitialAd? = null
    private var isLoading = false
    private var lastShownTimestamp = 0L

    fun load(context: Context) {
        if (!AdConstants.isReady) return
        if (isLoading || interstitialAd != null) return
        isLoading = true
        val appContext = context.applicationContext
        val adRequest = AdRequest.Builder().build()

        try {
            InterstitialAd.load(
                appContext,
                AdConstants.INTERSTITIAL_AD_UNIT_ID,
                adRequest,
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        isLoading = false
                        interstitialAd = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoading = false
                        interstitialAd = null
                        Log.d("EasyRouterAds", "Interstitial load failed: ${error.message}")
                    }
                }
            )
        } catch (t: Throwable) {
            isLoading = false
            interstitialAd = null
            Log.w("EasyRouterAds", "Interstitial load error: ${t.message}")
        }
    }

    fun showNonBlockingIfReady(activity: Activity?) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return
        if (!AdConstants.isReady) return

        val currentTime = System.currentTimeMillis()
        val ad = interstitialAd
        if (ad == null) {
            load(activity)
            return
        }

        if (currentTime - lastShownTimestamp < AdConstants.cooldownMs()) {
            return
        }

        try {
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    interstitialAd = null
                    lastShownTimestamp = System.currentTimeMillis()
                    load(activity)
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    interstitialAd = null
                    load(activity)
                }

                override fun onAdShowedFullScreenContent() {
                    interstitialAd = null
                    lastShownTimestamp = System.currentTimeMillis()
                }
            }
            ad.show(activity)
        } catch (_: Throwable) {
            interstitialAd = null
        }
    }
}

@Composable
fun AdMobBanner(
    modifier: Modifier = Modifier
) {
    if (!AdConstants.isReady) {
        Spacer(modifier = modifier.height(0.dp))
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val adWidthDp = configuration.screenWidthDp.coerceAtLeast(320)
    var isLoaded by remember { mutableStateOf(false) }

    val adView = remember(adWidthDp) {
        try {
            AdView(context).apply {
                adUnitId = AdConstants.BANNER_AD_UNIT_ID
                @Suppress("DEPRECATION")
                setAdSize(
                    AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, adWidthDp)
                )
                visibility = View.GONE
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        isLoaded = true
                        visibility = View.VISIBLE
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoaded = false
                        visibility = View.GONE
                    }
                }
                loadAd(AdRequest.Builder().build())
            }
        } catch (_: Throwable) {
            null
        }
    }

    if (adView == null) {
        Spacer(modifier = modifier.height(0.dp))
        return
    }

    DisposableEffect(lifecycleOwner, adView) {
        val observer = LifecycleEventObserver { _, event ->
            try {
                when (event) {
                    Lifecycle.Event.ON_RESUME -> adView.resume()
                    Lifecycle.Event.ON_PAUSE -> adView.pause()
                    else -> Unit
                }
            } catch (_: Throwable) {
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try {
                adView.destroy()
            } catch (_: Throwable) {
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .background(
                if (isLoaded) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background
            )
            .testTag("admob_banner_container"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { adView },
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
        )
    }
}
