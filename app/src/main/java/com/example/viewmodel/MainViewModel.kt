package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.NetworkRepository
import com.example.data.SpeedTestManager
import com.example.model.LanDevice
import com.example.model.NetworkInfo
import com.example.model.PublicIpInfo
import com.example.model.ScannedRouterConfig
import com.example.model.SpeedHistoryItem
import com.example.model.SpeedPhase
import com.example.model.SpeedTestState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = NetworkRepository(application)
    private val speedTestManager = SpeedTestManager()

    private val _networkInfo = MutableStateFlow(NetworkInfo())
    val networkInfo: StateFlow<NetworkInfo> = _networkInfo.asStateFlow()

    private val _publicIpInfo = MutableStateFlow(PublicIpInfo())
    val publicIpInfo: StateFlow<PublicIpInfo> = _publicIpInfo.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _speedTestState = MutableStateFlow(SpeedTestState())
    val speedTestState: StateFlow<SpeedTestState> = _speedTestState.asStateFlow()

    private val _speedHistory = MutableStateFlow<List<SpeedHistoryItem>>(emptyList())
    val speedHistory: StateFlow<List<SpeedHistoryItem>> = _speedHistory.asStateFlow()

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _lanDevices = MutableStateFlow<List<LanDevice>>(emptyList())
    val lanDevices: StateFlow<List<LanDevice>> = _lanDevices.asStateFlow()

    private val _isScanningLan = MutableStateFlow(false)
    val isScanningLan: StateFlow<Boolean> = _isScanningLan.asStateFlow()

    private val _lanScanStatus = MutableStateFlow<String?>(null)
    val lanScanStatus: StateFlow<String?> = _lanScanStatus.asStateFlow()

    private val _pingResult = MutableStateFlow<String?>(null)
    val pingResult: StateFlow<String?> = _pingResult.asStateFlow()

    private val _scannedRouterConfigs = MutableStateFlow<List<ScannedRouterConfig>>(emptyList())
    val scannedRouterConfigs: StateFlow<List<ScannedRouterConfig>> = _scannedRouterConfigs.asStateFlow()

    private var speedTestJob: Job? = null

    init {
        refreshNetworkDetails()
    }

    fun setSelectedTab(index: Int) {
        _selectedTab.value = index
    }

    fun refreshNetworkDetails() {
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val details = withContext(Dispatchers.IO) {
                    repository.getNetworkDetails()
                }
                _networkInfo.value = details

                val publicInfo = repository.fetchPublicIpAndIsp()
                _publicIpInfo.value = publicInfo
            } catch (_: Exception) {
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun startSpeedTest() {
        if (_speedTestState.value.phase in listOf(SpeedPhase.PINGING, SpeedPhase.DOWNLOADING, SpeedPhase.UPLOADING)) {
            return
        }

        speedTestJob?.cancel()
        speedTestJob = viewModelScope.launch {
            speedTestManager.runSpeedTest().collect { state ->
                _speedTestState.value = state
                if (state.phase == SpeedPhase.COMPLETED) {
                    val item = SpeedHistoryItem(
                        networkName = _networkInfo.value.ssid,
                        downloadMbps = state.downloadSpeedMbps,
                        uploadMbps = state.uploadSpeedMbps,
                        pingMs = state.pingMs,
                        jitterMs = state.jitterMs,
                        serverLabel = state.serverLabel
                    )
                    _speedHistory.value = listOf(item) + _speedHistory.value.take(14)
                }
            }
        }
    }

    fun cancelSpeedTest() {
        speedTestJob?.cancel()
        speedTestJob = null
        val prev = _speedTestState.value
        _speedTestState.value = prev.copy(
            phase = SpeedPhase.IDLE,
            currentSpeedMbps = 0f,
            progress = 0f,
            statusMessage = "Test stopped"
        )
    }

    fun clearSpeedHistory() {
        _speedHistory.value = emptyList()
    }

    fun scanLanDevices() {
        val currentInfo = _networkInfo.value
        if (!currentInfo.isConnected || currentInfo.gatewayIp == "0.0.0.0") {
            _lanDevices.value = emptyList()
            _lanScanStatus.value = "No active Wi-Fi or local network detected. Connect to Wi-Fi to scan connected devices."
            return
        }

        viewModelScope.launch {
            _isScanningLan.value = true
            _lanScanStatus.value = "Scanning local subnet ${currentInfo.gatewayIp.substringBeforeLast(".")}.1–30..."
            try {
                val devices = repository.scanLocalSubnet(
                    gatewayIp = currentInfo.gatewayIp,
                    currentDeviceIp = currentInfo.deviceIp
                )
                _lanDevices.value = devices
                _lanScanStatus.value = "Scan complete: ${devices.size} active device(s) found."
            } catch (_: Exception) {
                _lanScanStatus.value = "Scan failed. Please verify Wi-Fi connection."
            } finally {
                _isScanningLan.value = false
            }
        }
    }

    fun runPingTest(targetHost: String) {
        val cleanHost = targetHost.trim()
        if (cleanHost.isBlank() || cleanHost == "0.0.0.0") {
            _pingResult.value = "Please enter a valid IP address or domain (e.g. 8.8.8.8)."
            return
        }
        viewModelScope.launch {
            _pingResult.value = "Pinging $cleanHost..."
            val (reachable, latency) = repository.pingHost(cleanHost)
            _pingResult.value = if (reachable) {
                "Response from $cleanHost: time=${latency}ms"
            } else {
                "Host unreachable or timed out: $cleanHost"
            }
        }
    }

    fun addScannedRouterConfig(config: ScannedRouterConfig) {
        val current = _scannedRouterConfigs.value.filterNot { it.rawContent == config.rawContent }
        _scannedRouterConfigs.value = (listOf(config) + current).take(10)
    }

    fun clearScannedConfigs() {
        _scannedRouterConfigs.value = emptyList()
    }
}
