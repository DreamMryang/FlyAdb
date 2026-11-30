package com.dreammryang.androidutils.flyadb

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R as CoreR
import com.dreammryang.androidutils.flyadb.core.data.AppSettings
import com.dreammryang.androidutils.flyadb.core.data.StorageReadErrors
import com.dreammryang.androidutils.flyadb.core.data.ThemeMode
import com.dreammryang.androidutils.flyadb.ui.AdbManagerApp
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme

/**
 * FlyAdb 单 Activity 宿主入口。
 *
 * 负责沉浸式系统栏配置、USB OTG 权限与热插拔广播监听、本地网络权限申请、
 * 主题/动态取色订阅以及 DataStore 读取异常恢复弹窗。
 */
class MainActivity : AppCompatActivity() {
    private val usbPermissionAction = "${BuildConfig.APPLICATION_ID}.USB_PERMISSION"

    private val usbReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    usbPermissionAction -> {
                        val device = intent.deviceExtra() ?: return
                        if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                            CoreServices.usbOtgActions.onPermissionGranted(device.deviceName)
                        } else {
                            CoreServices.usbOtgActions.onPermissionDenied(device.deviceName)
                        }
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> CoreServices.usbOtgActions.refresh()
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                        intent.deviceExtra()?.let { device ->
                            CoreServices.usbOtgActions.onDeviceDetached(device.deviceName)
                        }
                    }
                }
            }
        }

    /**
     * 初始化沉浸式布局、绑定 USB 事件并挂载 Compose 根界面。
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        super.onCreate(savedInstanceState)
        bindUsbOtgActions()
        registerUsbReceiver()
        setContent {
            val settings by CoreServices.settingsStore.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings(),
            )
            val systemInDarkTheme = isSystemInDarkTheme()
            val darkTheme =
                when (settings.themeMode) {
                    ThemeMode.System -> systemInDarkTheme
                    ThemeMode.Light -> false
                    ThemeMode.Dark -> true
                }

            LocalNetworkPermissionRequester()

            AdbManagerTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
            ) {
                AdbManagerApp()
                val storageErrors by StorageReadErrors.state.collectAsStateWithLifecycle()
                if (storageErrors.isNotEmpty()) {
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text(stringResource(CoreR.string.storage_read_failed)) },
                        text = { Text(stringResource(CoreR.string.storage_read_retry_hint)) },
                        confirmButton = {
                            Button(onClick = StorageReadErrors::retry) {
                                Text(stringResource(CoreR.string.action_retry))
                            }
                        },
                    )
                }
            }
        }
        handleUsbIntent(intent)
    }

    /** 注销 USB 广播接收器并解绑权限请求回调。 */
    override fun onDestroy() {
        unregisterReceiver(usbReceiver)
        CoreServices.usbOtgActions.requestPermission = {}
        super.onDestroy()
    }

    /** 处理单任务模式下新传入的 USB 设备连接 Intent。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUsbIntent(intent)
    }

    private fun bindUsbOtgActions() {
        CoreServices.usbOtgActions.requestPermission = ::requestUsbPermission
        CoreServices.usbOtgActions.refresh()
    }

    private fun registerUsbReceiver() {
        val filter =
            IntentFilter().apply {
                addAction(usbPermissionAction)
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(usbReceiver, filter)
        }
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            CoreServices.usbOtgActions.refresh()
        }
    }

    private fun requestUsbPermission(deviceName: String) {
        val device = CoreServices.usbOtgHost.getDevice(deviceName) ?: return
        val flags =
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE
                } else {
                    0
                }
        val intent = Intent(usbPermissionAction).setPackage(packageName)
        val pendingIntent = PendingIntent.getBroadcast(this, device.deviceId, intent, flags)
        CoreServices.usbOtgHost.requestPermission(device, pendingIntent)
    }

    private fun Intent.deviceExtra(): UsbDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
}

/**
 * Android 16+ 局域网访问权限自动申请组件。
 */
@Composable
private fun LocalNetworkPermissionRequester() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return
    val context = LocalContext.current
    val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            launcher.launch(permission)
        }
    }
}
