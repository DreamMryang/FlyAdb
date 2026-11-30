package com.dreammryang.androidutils.flyadb

import android.app.Application
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.adb.AdbIdentityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * FlyAdb 应用全局入口类。
 *
 * 负责初始化全局服务定位器、配置宿主机 ADB RSA 密钥路径及调试日志树。
 */
class FlyAdbApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 应用进程创建时初始化核心服务与调试日志。
     */
    override fun onCreate() {
        super.onCreate()

        CoreServices.initialize(this)
        // 仅配置密钥存储路径；实际密钥加载或生成将在首次连接时异步执行，避免阻塞主线程
        AdbIdentityManager.initialize(this)
        // 异步清理上次异常退出可能残留的临时安装包/下载缓存
        appScope.launch {
            CoreServices.localFileManager.cleanupStaleCache()
        }

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
    }
}
