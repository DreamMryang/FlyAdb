package com.dreammryang.androidutils.flyadb.core.discovery

import android.content.Context
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.flyfishxu.kadb.mdns.KadbMdnsAndroid
import com.flyfishxu.kadb.mdns.MdnsConfig
import com.flyfishxu.kadb.mdns.MdnsServiceType
import com.flyfishxu.kadb.mdns.MdnsStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 基于 `kadb-mdns` 的 Android NSD mDNS 无线调试服务发现适配器。
 *
 * 仅负责将 Kadb mDNS 状态映射为 UI 可观测的 [AdbMdnsDiscoveryState]；底层 NSD 生命周期由 Kadb 管理。
 */
class AndroidAdbMdnsDiscovery(context: Context) : AdbMdnsDiscovery {
    private val context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableState = MutableStateFlow(AdbMdnsDiscoveryState())
    override val state = mutableState.asStateFlow()
    private var client: KadbMdnsAndroid? = null
    private var collector: Job? = null

    /**
     * 启动指定服务类型集合的 mDNS 监听（若已在运行或集合为空则忽略）。
     */
    override fun start(types: Set<AdbMdnsServiceType>) {
        if (client != null || types.isEmpty()) return
        val discovery =
            runCatching { createClient(types) }.getOrElse {
                mutableState.value = AdbMdnsDiscoveryState(error = appString(R.string.discovery_unavailable))
                return
            }
        client = discovery
        collector =
            scope.launch {
                discovery.state.collect { current ->
                    mutableState.value =
                        AdbMdnsDiscoveryState(
                            running =
                                current.status == MdnsStatus.STARTING ||
                                    current.status == MdnsStatus.STARTED,
                            endpoints =
                                current.allDevices
                                    .map { endpoint ->
                                        AdbMdnsEndpoint(
                                            endpoint.name,
                                            endpoint.host,
                                            endpoint.port,
                                            endpoint.serviceType.toUiType(),
                                        )
                                    }
                                    .distinctBy { it.id },
                            error =
                                if (current.status == MdnsStatus.FAILED) {
                                    appString(R.string.discovery_unavailable)
                                } else {
                                    null
                                },
                        )
                }
            }
        runCatching { discovery.start() }.onFailure {
            collector?.cancel()
            collector = null
            runCatching { discovery.close() }
            client = null
            mutableState.value = AdbMdnsDiscoveryState(error = appString(R.string.discovery_unavailable))
        }
    }

    /**
     * 停止 mDNS 监听并释放 NSD 资源。
     */
    override fun stop() {
        collector?.cancel()
        collector = null
        runCatching { client?.close() }
        client = null
        mutableState.value = AdbMdnsDiscoveryState()
    }

    /**
     * 在指定超时时间内通过 mDNS 查找特定主机 [host] 当前广播的无线连接端口（用于配对后自动连接）。
     */
    override suspend fun findConnectPort(host: String, timeoutMs: Long): Int? {
        if (host.isBlank() || timeoutMs <= 0) return null
        val discovery = runCatching { createClient(setOf(AdbMdnsServiceType.Connect)) }.getOrNull() ?: return null
        return try {
            discovery.start()
            withTimeoutOrNull(timeoutMs) {
                discovery.state
                    .first { current -> current.connectDevices.any { it.host == host } }
                    .connectDevices
                    .first { it.host == host }
                    .port
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { discovery.close() }
        }
    }

    private fun createClient(types: Set<AdbMdnsServiceType>) =
        KadbMdnsAndroid(
            context,
            MdnsConfig(
                serviceTypes =
                    types
                        .map { type ->
                            when (type) {
                                AdbMdnsServiceType.Pairing -> MdnsServiceType.TLS_PAIRING
                                AdbMdnsServiceType.Connect -> MdnsServiceType.TLS_CONNECT
                                AdbMdnsServiceType.Legacy -> MdnsServiceType.ADB
                            }
                        }
                        .toSet(),
            ),
        )

    private fun MdnsServiceType.toUiType() =
        when (this) {
            MdnsServiceType.ADB -> AdbMdnsServiceType.Legacy
            MdnsServiceType.TLS_CONNECT -> AdbMdnsServiceType.Connect
            MdnsServiceType.TLS_PAIRING -> AdbMdnsServiceType.Pairing
        }
}
