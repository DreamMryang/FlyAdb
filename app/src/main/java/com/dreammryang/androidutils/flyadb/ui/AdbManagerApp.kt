package com.dreammryang.androidutils.flyadb.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.ui.apps.AppsScreen
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.device.DeviceScreen
import com.dreammryang.androidutils.flyadb.ui.diagnostics.DiagnosticLogScreen
import com.dreammryang.androidutils.flyadb.ui.discovery.DeviceDiscoveryScreen
import com.dreammryang.androidutils.flyadb.ui.download.OnlineDownloadScreen
import com.dreammryang.androidutils.flyadb.ui.files.FileTransferScreen
import com.dreammryang.androidutils.flyadb.ui.home.HomeScreen
import com.dreammryang.androidutils.flyadb.ui.localapps.LocalAppsScreen
import com.dreammryang.androidutils.flyadb.ui.logs.SystemLogScreen
import com.dreammryang.androidutils.flyadb.ui.mirror.MirrorScreen
import com.dreammryang.androidutils.flyadb.ui.pairing.PairingScreen
import com.dreammryang.androidutils.flyadb.ui.remote.RemoteControlScreen
import com.dreammryang.androidutils.flyadb.ui.screenshot.ScreenshotScreen
import com.dreammryang.androidutils.flyadb.ui.settings.SettingsScreen
import com.dreammryang.androidutils.flyadb.ui.shell.ShellScreen
import kotlinx.serialization.Serializable

/**
 * 应用内 Navigation 3 路由定义。
 */
@Serializable
private sealed interface AppRoute : NavKey {
    @Serializable data object Root : AppRoute
    @Serializable data class Pairing(val host: String = "", val port: String = "") : AppRoute
    @Serializable data object Discovery : AppRoute
    @Serializable data object Shell : AppRoute
    @Serializable data object Apps : AppRoute
    @Serializable data object LocalApps : AppRoute
    @Serializable data object Download : AppRoute
    @Serializable data object Files : AppRoute
    @Serializable data object Screenshot : AppRoute
    @Serializable data object Remote : AppRoute
    @Serializable data object Mirror : AppRoute
    @Serializable data object Logs : AppRoute
    @Serializable data object Diagnostics : AppRoute
}

/**
 * 根导航栏三大一级页签定义。
 */
private enum class MainTab(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    Connect(R.string.nav_connect, AppIcons.Connect),
    Workbench(R.string.nav_workbench, AppIcons.Workbench),
    Settings(R.string.nav_settings, AppIcons.Settings),
}

/**
 * 应用根级 Compose 导航框架。
 *
 * 管理一级页签切换（连接 / 工作台 / 设置）、二级功能页面栈导航、
 * 系统栏前景色自适应（投屏全黑沉浸）以及页面切换时的焦点/软键盘自动收起。
 */
@Composable
fun AdbManagerApp() {
    val backStack = rememberNavBackStack(AppRoute.Root)
    var selectedTabName by rememberSaveable { mutableStateOf(MainTab.Connect.name) }
    val selectedTab = MainTab.entries.firstOrNull { it.name == selectedTabName } ?: MainTab.Connect
    val currentRoute = backStack.lastOrNull() ?: AppRoute.Root

    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val activity = LocalActivity.current

    val isMirror = currentRoute == AppRoute.Mirror
    val bgColor = if (isMirror) Color.Black else MaterialTheme.colorScheme.background
    val lightSystemBarIcons = !isMirror && MaterialTheme.colorScheme.background.luminance() > 0.5f

    LaunchedEffect(bgColor, lightSystemBarIcons, activity) {
        activity?.window?.let { window ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
            window.decorView.setBackgroundColor(bgColor.toArgb())
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = lightSystemBarIcons
                isAppearanceLightNavigationBars = lightSystemBarIcons
            }
        }
    }

    var homeHost by rememberSaveable { mutableStateOf("") }
    var homePort by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(currentRoute, selectedTab) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }

    fun selectTab(tab: MainTab) {
        selectedTabName = tab.name
    }

    fun returnToConnectTab() {
        selectTab(MainTab.Connect)
        while (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun navigate(route: AppRoute) {
        val existingIndex = backStack.indexOfFirst { it::class == route::class }
        if (existingIndex >= 0) {
            while (backStack.lastIndex >= existingIndex) {
                backStack.removeAt(backStack.lastIndex)
            }
        }
        backStack.add(route)
    }

    fun popBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        } else if (selectedTab != MainTab.Connect) {
            selectTab(MainTab.Connect)
        } else {
            activity?.finish()
        }
    }

    val navEntryProvider =
        entryProvider<NavKey> {
            entry<AppRoute.Root> {
                BackHandler(enabled = selectedTab != MainTab.Connect) {
                    selectTab(MainTab.Connect)
                }

                NavigationSuiteScaffold(
                    navigationSuiteItems = {
                        MainTab.entries.forEach { tab ->
                            item(
                                selected = selectedTab == tab,
                                onClick = { selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                            )
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.background,
                ) {
                    Crossfade(
                        targetState = selectedTab,
                        animationSpec = tween(200),
                        modifier = Modifier.fillMaxSize(),
                        label = "main-tab-crossfade",
                    ) { tab ->
                        when (tab) {
                            MainTab.Connect ->
                                HomeScreen(
                                    onPairingClick = { navigate(AppRoute.Pairing()) },
                                    onDiscoveryClick = { navigate(AppRoute.Discovery) },
                                    onOpenWorkbenchClick = { selectTab(MainTab.Workbench) },
                                    onShellClick = { navigate(AppRoute.Shell) },
                                    discoveredHost = homeHost,
                                    discoveredPort = homePort,
                                    onDiscoveredEndpointConsumed = {
                                        homeHost = ""
                                        homePort = ""
                                    },
                                )
                            MainTab.Workbench ->
                                DeviceScreen(
                                    onGoConnectClick = { selectTab(MainTab.Connect) },
                                    onAppsClick = { navigate(AppRoute.Apps) },
                                    onLocalAppsClick = { navigate(AppRoute.LocalApps) },
                                    onDownloadClick = { navigate(AppRoute.Download) },
                                    onFilesClick = { navigate(AppRoute.Files) },
                                    onScreenshotClick = { navigate(AppRoute.Screenshot) },
                                    onShellClick = { navigate(AppRoute.Shell) },
                                    onRemoteClick = { navigate(AppRoute.Remote) },
                                    onMirrorClick = { navigate(AppRoute.Mirror) },
                                    onLogsClick = { navigate(AppRoute.Logs) },
                                )
                            MainTab.Settings ->
                                SettingsScreen(
                                    onDiagnosticsClick = { navigate(AppRoute.Diagnostics) },
                                )
                        }
                    }
                }
            }

            entry<AppRoute.Pairing> { route ->
                SubPageContainer {
                    PairingScreen(
                        onBackClick = ::popBack,
                        onPairedAndConnected = ::returnToConnectTab,
                        onContinueToConnect = { host, port ->
                            homeHost = host
                            homePort = port?.toString().orEmpty()
                            returnToConnectTab()
                        },
                        discoveredHost = route.host,
                        discoveredPort = route.port,
                    )
                }
            }

            entry<AppRoute.Discovery> {
                SubPageContainer {
                    DeviceDiscoveryScreen(
                        onBackClick = ::popBack,
                        onUseEndpoint = { host, port ->
                            homeHost = host
                            homePort = port.toString()
                            returnToConnectTab()
                        },
                        onPairEndpoint = { host, port ->
                            navigate(AppRoute.Pairing(host = host, port = port.toString()))
                        },
                    )
                }
            }

            entry<AppRoute.Shell> { SubPageContainer { ShellScreen(onBackClick = ::popBack) } }

            entry<AppRoute.Apps> {
                SubPageContainer {
                    AppsScreen(
                        onBackClick = ::popBack,
                        onGoConnectClick = ::returnToConnectTab,
                        onLocalAppsClick = { navigate(AppRoute.LocalApps) },
                        onOnlineDownloadClick = { navigate(AppRoute.Download) },
                    )
                }
            }

            entry<AppRoute.LocalApps> { SubPageContainer { LocalAppsScreen(onBackClick = ::popBack) } }
            entry<AppRoute.Download> { SubPageContainer { OnlineDownloadScreen(onBackClick = ::popBack) } }
            entry<AppRoute.Files> { SubPageContainer { FileTransferScreen(onBackClick = ::popBack) } }
            entry<AppRoute.Screenshot> { SubPageContainer { ScreenshotScreen(onBackClick = ::popBack) } }
            entry<AppRoute.Remote> { SubPageContainer { RemoteControlScreen(onBackClick = ::popBack) } }

            entry<AppRoute.Mirror> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                ) {
                    MirrorScreen(onBackClick = ::popBack)
                }
            }

            entry<AppRoute.Logs> { SubPageContainer { SystemLogScreen(onBackClick = ::popBack) } }
            entry<AppRoute.Diagnostics> { SubPageContainer { DiagnosticLogScreen(onBackClick = ::popBack) } }
        }

    NavDisplay(
        backStack = backStack,
        onBack = ::popBack,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 12 }) togetherWith
                fadeOut(tween(150, easing = FastOutSlowInEasing))
        },
        popTransitionSpec = {
            fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                (fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                    slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { it / 12 })
        },
        predictivePopTransitionSpec = {
            fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                (fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                    slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { it / 12 })
        },
        entryProvider = navEntryProvider,
    )
}

/**
 * 二级功能页通用容器，提供统一背景色与底部导航栏安全区边距。
 */
@Composable
private fun SubPageContainer(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding(),
    ) {
        content()
    }
}
