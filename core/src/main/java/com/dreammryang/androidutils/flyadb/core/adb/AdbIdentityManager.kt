package com.dreammryang.androidutils.flyadb.core.adb

import android.content.Context
import com.flyfishxu.kadb.cert.KadbCert
import com.flyfishxu.kadb.cert.OkioFilePrivateKeyStore
import java.io.File
import okio.Path.Companion.toPath

/**
 * Kadb 宿主机 ADB RSA 密钥持久化配置管理器。
 */
object AdbIdentityManager {
    /**
     * 初始化并加载持久化在应用私有目录下的 `adbkey.pem` 密钥对。
     *
     * @param context Android 上下文。
     */
    fun initialize(context: Context) {
        val keyFile = File(context.filesDir, "adb_identity/adbkey.pem")
        KadbCert.configure(
            store = OkioFilePrivateKeyStore(keyFile.absolutePath.toPath()),
        )
    }
}
