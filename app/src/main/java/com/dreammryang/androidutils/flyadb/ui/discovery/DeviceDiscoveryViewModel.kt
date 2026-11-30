package com.dreammryang.androidutils.flyadb.ui.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.data.AppSettingsStore
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsDiscovery
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsEndpoint
import com.dreammryang.androidutils.flyadb.core.discovery.AdbScanResult
import com.dreammryang.androidutils.flyadb.core.discovery.LanAdbScanner
import com.dreammryang.androidutils.flyadb.core.discovery.LocalNetwork
import com.dreammryang.androidutils.flyadb.core.discovery.NetworkInfoProvider
import com.dreammryang.androidutils.flyadb.core.discovery.ScanRangeParser
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import com.dreammryang.androidutils.flyadb.core.validation.NetworkInputValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 局域网扫描与 mDNS 设备发现页面 UI 状态快照。 */
data class DeviceDiscoveryUiState(
    val networks: List<LocalNetwork> = emptyList(),
    val ports: List<Int> = listOf(5555),
    val defaultPort: String = "5555",
    val scanRanges: String = "",
    val scanning: Boolean = false,
    val scannedCount: Int = 0,
    val totalCount: Int = 0,
    val results: List<AdbScanResult> = emptyList(),
    val mdnsRunning: Boolean = false,
    val mdnsEndpoints: List<AdbMdnsEndpoint> = emptyList(),
    val mdnsError: String? = null,
    val status: OperationStatus = OperationStatus.Idle,
) {
    /** 当前首选本机网卡所在网段。 */
    val network: LocalNetwork? = networks.firstOrNull()
}

/**
 * 设备发现页面 ViewModel，协调 mDNS 实时监听与多子网并发端口扫描。
 */
class DeviceDiscoveryViewModel(
    private val networkInfoProvider: NetworkInfoProvider = CoreServices.networkInfoProvider,
    private val scanner: LanAdbScanner = CoreServices.lanAdbScanner,
    private val mdnsDiscovery: AdbMdnsDiscovery = CoreServices.adbMdnsDiscovery,
    private val settingsStore: AppSettingsStore = CoreServices.settingsStore,
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
) : ViewModel() {
    private val state = MutableStateFlow(DeviceDiscoveryUiState())
    val uiState: StateFlow<DeviceDiscoveryUiState> = state.asStateFlow()
    private var scanJob: Job? = null
    private var recentDevices: List<AdbDevice> = emptyList()
    private var configuredScanRanges: String = ""
    private var discoveryActive = false
    private var defaultScanRangeSaved = false
    private var lastPersistedPort: Int? = null
    private var lastPersistedScanRanges: String? = null

    init {
        viewModelScope.launch {
            mdnsDiscovery.state.collect { mdns ->
                state.value = state.value.copy(
                    mdnsRunning = mdns.running,
                    mdnsEndpoints = mdns.endpoints,
                    mdnsError = mdns.error,
                )
            }
        }
        viewModelScope.launch {
            settingsStore.settings.collect { settings ->
                val resolvedScanRanges = settings.scanRanges.ifBlank { currentDefaultScanRange() }
                val shouldUpdatePort = lastPersistedPort == null || settings.defaultPort != lastPersistedPort
                val shouldUpdateRanges = lastPersistedScanRanges == null || settings.scanRanges != lastPersistedScanRanges
                lastPersistedPort = settings.defaultPort
                lastPersistedScanRanges = settings.scanRanges

                if (shouldUpdateRanges) {
                    configuredScanRanges = resolvedScanRanges
                }
                state.value = state.value.copy(
                    ports = if (shouldUpdatePort) listOf(settings.defaultPort) else state.value.ports,
                    defaultPort = if (shouldUpdatePort) settings.defaultPort.toString() else state.value.defaultPort,
                    scanRanges = if (shouldUpdateRanges) resolvedScanRanges else state.value.scanRanges,
                )
                if (!defaultScanRangeSaved && settings.scanRanges.isBlank() && resolvedScanRanges.isNotBlank()) {
                    defaultScanRangeSaved = true
                    lastPersistedScanRanges = resolvedScanRanges
                    settingsStore.updateScanRanges(resolvedScanRanges)
                }
                if (shouldUpdateRanges && !state.value.scanning) refreshNetworkInfoOnly()
            }
        }
        viewModelScope.launch {
            adbRepository.recentDevices.collect { devices ->
                recentDevices = devices
                if (!state.value.scanning) refreshNetworkInfoOnly()
            }
        }
    }

    fun startDiscovery() {
        discoveryActive = true
        refreshNetwork()
    }

    fun stopDiscovery() {
        discoveryActive = false
        stopScan()
        mdnsDiscovery.stop()
    }

    fun refreshNetwork() {
        if (discoveryActive) {
            mdnsDiscovery.stop()
            mdnsDiscovery.start()
        }
        refreshNetworkInfoOnly()
    }

    private fun refreshNetworkInfoOnly() {
        val networks = buildScanNetworks()
        state.value = state.value.copy(
            networks = networks,
            status = if (networks.isEmpty()) {
                OperationStatus.Failed(
                    appString(R.string.discovery_cannot_scan_lan),
                    appString(R.string.discovery_connect_wifi_hint),
                )
            } else {
                OperationStatus.Idle
            },
        )
    }

    /** 在所有目标子网上启动并发 ADB 端口扫描。 */
    fun startScan() {
        val networks = state.value.networks.ifEmpty {
            refreshNetworkInfoOnly()
            return
        }
        scanJob?.cancel()
        state.value = state.value.copy(
            scanning = true,
            scannedCount = 0,
            totalCount = 0,
            results = emptyList(),
            status = OperationStatus.Running(appString(R.string.discovery_preparing_scan, networks.size)),
        )
        scanJob = viewModelScope.launch {
            try {
                val hosts = withContext(Dispatchers.Default) {
                    networks.flatMap { it.expandHosts() }.distinct()
                }
                if (!state.value.scanning) return@launch
                state.value = state.value.copy(
                    totalCount = hosts.size * state.value.ports.size,
                    status = OperationStatus.Running(appString(R.string.discovery_scanning, networks.size)),
                )
                scanner.scan(
                    hosts = hosts,
                    ports = state.value.ports,
                    onProgress = { progress ->
                        state.value = state.value.copy(
                            scannedCount = progress.scanned,
                            totalCount = progress.total,
                        )
                    },
                    onResult = { result ->
                        state.value = state.value.copy(
                            results = (state.value.results + result)
                                .distinctBy { it.endpoint }
                                .sortedWith(compareBy<AdbScanResult> { it.host }.thenBy { it.port }),
                        )
                    },
                )
                if (!state.value.scanning) return@launch
                val found = state.value.results.size
                state.value = state.value.copy(
                    scanning = false,
                    status = OperationStatus.Success(appString(R.string.discovery_scan_complete, found)),
                )
                scanJob = null
            } catch (_: CancellationException) {
                // 用户主动取消时由 stopScan 负责更新界面。
            } catch (error: Throwable) {
                state.value = state.value.copy(
                    scanning = false,
                    status = OperationStatus.Failed(
                        appString(R.string.discovery_scan_stopped),
                        error.message ?: appString(R.string.discovery_retry_later_hint),
                    ),
                )
                scanJob = null
            }
        }
    }

    /** 停止正在进行的局域网扫描任务。 */
    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        state.value = state.value.copy(
            scanning = false,
            status = OperationStatus.Success(appString(R.string.discovery_scan_canceled)),
        )
    }

    fun onDefaultPortChanged(value: String) {
        val filtered = value.filter { it.isDigit() }.take(5)
        val error = if (filtered.isBlank()) {
            appString(R.string.discovery_port_required)
        } else {
            NetworkInputValidator.portError(filtered)?.resolve(CoreServices.context)
        }
        val port = filtered.toIntOrNull()
        val valid = port != null && error == null
        state.value = state.value.copy(
            defaultPort = filtered,
            ports = if (port != null && error == null) listOf(port) else emptyList(),
        )
        if (port != null && error == null) {
            lastPersistedPort = port
            viewModelScope.launch {
                settingsStore.updateDefaultPort(port)
            }
        }
    }

    fun onScanRangesChanged(value: String) {
        val normalized = value
            .lineSequence()
            .joinToString("\n") { line -> line.trim().take(32) }
        val error = ScanRangeParser.validationError(normalized)?.resolve(CoreServices.context)
        state.value = state.value.copy(scanRanges = normalized)
        if (error == null) {
            configuredScanRanges = normalized
            lastPersistedScanRanges = normalized
            if (!state.value.scanning) refreshNetworkInfoOnly()
            viewModelScope.launch {
                settingsStore.updateScanRanges(normalized)
            }
        }
    }

    private fun currentDefaultScanRange(): String {
        return networkInfoProvider.currentLocalNetworks()
            .firstOrNull()
            ?.subnetLabel
            .orEmpty()
    }

    override fun onCleared() {
        scanJob?.cancel()
        mdnsDiscovery.stop()
        super.onCleared()
    }

    private fun buildScanNetworks(): List<LocalNetwork> {
        val configured = ScanRangeParser.parseConfiguredRanges(configuredScanRanges)
        val current = networkInfoProvider.currentLocalNetworks()
        val recent = recentDevices.mapNotNull { device ->
            networkInfoProvider.subnetForHost(device.host, sourceLabelRes = R.string.discovery_source_recent_device)
        }
        return (configured + recent + current)
            .distinctBy { it.subnetLabel }
            .take(MaxScanRanges)
    }

    private companion object {
        const val MaxScanRanges = 6
    }
}
