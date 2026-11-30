package com.dreammryang.androidutils.flyadb.core

import android.content.Context
import com.dreammryang.androidutils.flyadb.core.adb.FastbootOtgManager
import com.dreammryang.androidutils.flyadb.core.adb.KadbManager
import com.dreammryang.androidutils.flyadb.core.data.AppSettingsStore
import com.dreammryang.androidutils.flyadb.core.data.RecentDeviceStore
import com.dreammryang.androidutils.flyadb.core.data.ShellCommandStore
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsDiscovery
import com.dreammryang.androidutils.flyadb.core.discovery.AndroidAdbMdnsDiscovery
import com.dreammryang.androidutils.flyadb.core.discovery.LanAdbScanner
import com.dreammryang.androidutils.flyadb.core.discovery.NetworkInfoProvider
import com.dreammryang.androidutils.flyadb.core.download.NetworkDownloadManager
import com.dreammryang.androidutils.flyadb.core.files.LocalFileManager
import com.dreammryang.androidutils.flyadb.core.localapps.LocalAppExporter
import com.dreammryang.androidutils.flyadb.core.repository.DefaultAdbRepository
import com.dreammryang.androidutils.flyadb.core.usb.UsbOtgActions
import com.dreammryang.androidutils.flyadb.core.usb.UsbOtgHost

/**
 * 全局懒加载核心服务定位器。
 *
 * 集中管理跨模块共享的 ADB / Fastboot 会话、设备发现、本地文件、数据持久化及仓库单例。
 * 必须在 `Application.onCreate` 中调用 [initialize] 完成上下文注入。
 */
object CoreServices {
    private var appContext: Context? = null

    /** 全局 Application 上下文；未初始化时抛出异常。 */
    val context: Context
        get() = requireNotNull(appContext) { "CoreServices 尚未初始化 Context" }

    val kadbManager: KadbManager by lazy { KadbManager() }
    val fastbootOtgManager: FastbootOtgManager by lazy { FastbootOtgManager() }
    val usbOtgHost: UsbOtgHost by lazy { UsbOtgHost(context) }
    val usbOtgActions: UsbOtgActions by lazy { UsbOtgActions(usbOtgHost) }
    val downloadManager: NetworkDownloadManager by lazy { NetworkDownloadManager(appContext) }
    val localFileManager: LocalFileManager by lazy { LocalFileManager(context) }
    val localAppExporter: LocalAppExporter by lazy { LocalAppExporter(context) }
    val settingsStore: AppSettingsStore by lazy { AppSettingsStore(context) }
    val recentDeviceStore: RecentDeviceStore by lazy { RecentDeviceStore(context) }
    val shellCommandStore: ShellCommandStore by lazy { ShellCommandStore(context) }
    val networkInfoProvider: NetworkInfoProvider by lazy { NetworkInfoProvider(context) }
    val lanAdbScanner: LanAdbScanner by lazy { LanAdbScanner() }
    val adbMdnsDiscovery: AdbMdnsDiscovery by lazy { AndroidAdbMdnsDiscovery(context) }
    val adbRepository: DefaultAdbRepository by lazy {
        DefaultAdbRepository(kadbManager, fastbootOtgManager, usbOtgHost, recentDeviceStore, settingsStore)
    }

    /**
     * 绑定应用级 [Context]，供所有懒加载核心服务使用。
     *
     * @param context 任意 Android 上下文，内部自动转为 `applicationContext`。
     */
    fun initialize(context: Context) {
        appContext = context.applicationContext
    }
}
