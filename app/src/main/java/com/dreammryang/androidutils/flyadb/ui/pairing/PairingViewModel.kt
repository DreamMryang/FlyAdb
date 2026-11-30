package com.dreammryang.androidutils.flyadb.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsDiscovery
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsEndpoint
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsServiceType
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import com.dreammryang.androidutils.flyadb.core.validation.NetworkInputValidator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 无线调试配对页面 UI 状态快照。 */
data class PairingUiState(
    val ip: String = "",
    val pairingPort: String = "",
    val pairingCode: String = "",
    val ipError: String? = null,
    val portError: String? = null,
    val codeError: String? = null,
    val pairEnabled: Boolean = false,
    val readyToConnect: Boolean = false,
    val pairedAndConnected: Boolean = false,
    val connectPort: Int? = null,
    val mdnsListening: Boolean = false,
    val discoveredEndpoints: List<AdbMdnsEndpoint> = emptyList(),
    val operationStatus: OperationStatus = OperationStatus.Idle,
)

/**
 * Android 11+ 无线调试配对码配对页面 ViewModel，支持 mDNS 自动发现配对服务并在配对后自动连接设备。
 */
class PairingViewModel(
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
    private val mdnsDiscovery: AdbMdnsDiscovery = CoreServices.adbMdnsDiscovery,
) : ViewModel() {
    private val state = MutableStateFlow(PairingUiState())
    val uiState: StateFlow<PairingUiState> = state.asStateFlow()
    private var pairJob: Job? = null
    private var manualEditedAddress: Boolean = false
    private var lastAutoFilledEndpointId: String? = null

    init {
        viewModelScope.launch {
            mdnsDiscovery.state.collect { mdns ->
                val pairingServices = mdns.endpoints.filter { it.type == AdbMdnsServiceType.Pairing }
                state.update { current ->
                    val shouldAutoFill = !manualEditedAddress &&
                        pairJob?.isActive != true &&
                        pairingServices.isNotEmpty() &&
                        (current.ip.isBlank() || current.pairingPort.isBlank() || lastAutoFilledEndpointId != pairingServices.first().id)

                    if (shouldAutoFill) {
                        val first = pairingServices.first()
                        lastAutoFilledEndpointId = first.id
                        val validation = validateForm(first.host, first.port.toString(), current.pairingCode)
                        current.copy(
                            ip = first.host,
                            pairingPort = first.port.toString(),
                            ipError = validation.ipError,
                            portError = validation.portError,
                            codeError = validation.codeError,
                            pairEnabled = validation.isValid,
                            mdnsListening = mdns.running,
                            discoveredEndpoints = pairingServices,
                            operationStatus = if (current.operationStatus is OperationStatus.Idle) {
                                OperationStatus.Success(appString(R.string.pairing_auto_found_apply, first.host, first.port))
                            } else {
                                current.operationStatus
                            },
                        )
                    } else {
                        current.copy(
                            mdnsListening = mdns.running,
                            discoveredEndpoints = pairingServices,
                        )
                    }
                }
            }
        }
    }

    fun startAutoDiscovery() {
        mdnsDiscovery.start()
    }

    fun stopAutoDiscovery() {
        if (pairJob?.isActive != true) {
            mdnsDiscovery.stop()
        }
    }

    fun consumePairedAndConnected() {
        state.update {
            it.copy(
                pairedAndConnected = false,
                readyToConnect = false,
                connectPort = null,
                pairingCode = "",
                codeError = null,
                pairEnabled = false,
                operationStatus = OperationStatus.Idle,
            )
        }
    }

    fun onIpChanged(value: String) {
        manualEditedAddress = true
        updateForm(ip = value.trim(), pairingPort = state.value.pairingPort, pairingCode = state.value.pairingCode)
    }

    fun onPairingPortChanged(value: String) {
        manualEditedAddress = true
        updateForm(
            ip = state.value.ip,
            pairingPort = value.filter { it.isDigit() }.take(5),
            pairingCode = state.value.pairingCode,
        )
    }

    fun onPairingCodeChanged(value: String) {
        updateForm(
            ip = state.value.ip,
            pairingPort = state.value.pairingPort,
            pairingCode = value.filter { it.isDigit() }.take(6),
        )
    }

    fun onDiscoveredEndpointSelected(host: String, port: Int) {
        pairJob?.cancel()
        pairJob = null
        manualEditedAddress = true
        val currentCode = state.value.pairingCode
        val validation = validateForm(host, port.toString(), currentCode)
        state.update {
            it.copy(
                ip = host,
                pairingPort = port.toString(),
                ipError = validation.ipError,
                portError = validation.portError,
                codeError = validation.codeError,
                pairEnabled = validation.isValid,
                readyToConnect = false,
                pairedAndConnected = false,
                connectPort = null,
                operationStatus = OperationStatus.Success(appString(R.string.pairing_autofill_hint)),
            )
        }
    }

    /** 校验表单并执行无线配对，配对成功后自动通过 mDNS 查找连接端口并尝试连接。 */
    fun onPairClicked() {
        val current = state.value
        val validation = validateForm(current.ip, current.pairingPort, current.pairingCode)
        if (!validation.isValid) {
            state.update {
                it.copy(
                    ipError = validation.ipError,
                    portError = validation.portError,
                    codeError = validation.codeError,
                    pairEnabled = false,
                    readyToConnect = false,
                    pairedAndConnected = false,
                    connectPort = null,
                    operationStatus = OperationStatus.Failed(
                        text = appString(R.string.pairing_cannot_start),
                        suggestion = appString(R.string.pairing_check_fields),
                    ),
                )
            }
            return
        }

        pairJob?.cancel()
        state.update {
            it.copy(
                ipError = validation.ipError,
                portError = validation.portError,
                codeError = validation.codeError,
                pairEnabled = false,
                readyToConnect = false,
                pairedAndConnected = false,
                connectPort = null,
                operationStatus = OperationStatus.Running(
                    appString(R.string.pairing_pairing_with, current.ip, current.pairingPort),
                ),
            )
        }

        pairJob = viewModelScope.launch {
            when (
                val result = adbRepository.pair(
                    host = current.ip,
                    port = current.pairingPort.toInt(),
                    pairingCode = current.pairingCode,
                )
            ) {
                is AdbOperationResult.Success -> {
                    state.update {
                        it.copy(
                            operationStatus = OperationStatus.Running(appString(R.string.pairing_finding_port)),
                        )
                    }
                    val discoveredConnectPort = mdnsDiscovery.findConnectPort(current.ip)
                    val targetConnectPort = discoveredConnectPort
                        ?: CoreServices.settingsStore.settings.first().defaultPort

                    state.update {
                        it.copy(
                            connectPort = discoveredConnectPort,
                            operationStatus = OperationStatus.Running(
                                appString(R.string.pairing_auto_connecting, current.ip, targetConnectPort),
                            ),
                        )
                    }

                    when (val connectResult = adbRepository.connect(current.ip, targetConnectPort)) {
                        is AdbOperationResult.Success -> {
                            state.update {
                                it.copy(
                                    pairEnabled = true,
                                    readyToConnect = true,
                                    pairedAndConnected = true,
                                    connectPort = targetConnectPort,
                                    operationStatus = OperationStatus.Success(
                                        appString(R.string.pairing_auto_connected, connectResult.data),
                                    ),
                                )
                            }
                        }
                        is AdbOperationResult.Failure -> {
                            state.update {
                                it.copy(
                                    pairEnabled = true,
                                    readyToConnect = true,
                                    pairedAndConnected = false,
                                    connectPort = discoveredConnectPort,
                                    operationStatus = if (discoveredConnectPort != null) {
                                        OperationStatus.Success(appString(R.string.pairing_success_port_found, discoveredConnectPort))
                                    } else {
                                        OperationStatus.Success(appString(R.string.pairing_success_no_port))
                                    },
                                )
                            }
                        }
                    }
                }
                is AdbOperationResult.Failure -> {
                    state.update {
                        it.copy(
                            pairEnabled = true,
                            readyToConnect = false,
                            pairedAndConnected = false,
                            connectPort = null,
                            operationStatus = OperationStatus.Failed(result.message, result.suggestion),
                        )
                    }
                }
            }
        }
    }

    private fun updateForm(ip: String, pairingPort: String, pairingCode: String) {
        pairJob?.cancel()
        pairJob = null
        val validation = validateForm(ip, pairingPort, pairingCode)
        state.update {
            it.copy(
                ip = ip,
                pairingPort = pairingPort,
                pairingCode = pairingCode,
                ipError = validation.ipError,
                portError = validation.portError,
                codeError = validation.codeError,
                pairEnabled = validation.isValid,
                readyToConnect = false,
                pairedAndConnected = false,
                connectPort = null,
                operationStatus = OperationStatus.Idle,
            )
        }
    }

    override fun onCleared() {
        pairJob?.cancel()
        mdnsDiscovery.stop()
        super.onCleared()
    }

    private fun validateForm(ip: String, pairingPort: String, pairingCode: String): PairingValidationResult {
        val ipError = NetworkInputValidator.ipv4Error(ip)?.let(::appString)
        val portError = NetworkInputValidator.portError(pairingPort, labelRes = R.string.pairing_port_label)
            ?.resolve(CoreServices.context)

        val codeError = when {
            pairingCode.isBlank() -> null
            pairingCode.length != 6 -> appString(R.string.pairing_code_length_hint)
            else -> null
        }

        return PairingValidationResult(
            ipError = ipError,
            portError = portError,
            codeError = codeError,
            isValid = ip.isNotBlank() &&
                pairingPort.isNotBlank() &&
                pairingCode.isNotBlank() &&
                ipError == null &&
                portError == null &&
                codeError == null,
        )
    }
}

private data class PairingValidationResult(
    val ipError: String?,
    val portError: String?,
    val codeError: String?,
    val isValid: Boolean,
)
