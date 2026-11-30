package com.dreammryang.androidutils.flyadb.core.validation

/**
 * 终端输入命令规范化与安全校验解析器。
 *
 * 在分发到底层 ADB Shell 或 Fastboot 通道前，统一剥离用户粘贴的 `adb` / `fastboot` 前缀、
 * 拦截不支持的桌面端宿主命令（如 `adb connect`、`fastboot flash` 等），并将常见 Fastboot CLI 语法
 * 转换为标准线协议命令（如 `getvar foo` -> `getvar:foo`）。
 */
object CommandInputParser {
    /** 命令解析拒绝原因枚举。 */
    enum class Error {
        Empty,
        WrongMode,
        Devices,
        HostCommand,
        ClientOptions,
        FastbootSyntax,
        FileTransfer,
    }

    /** 解析结果密封接口。 */
    sealed interface Result {
        /** 校验通过，返回规范化后的待执行命令。 */
        data class Ready(val command: String) : Result

        /** 校验被拒绝，返回对应错误枚举。 */
        data class Rejected(val error: Error) : Result
    }

    /**
     * 解析并校验用户输入的命令文本。
     *
     * @param input 原始输入字符串。
     * @param fastboot 当前是否处于 Fastboot 终端模式。
     */
    fun parse(input: String, fastboot: Boolean): Result {
        var command = input.trim()
        var prefixed = false
        val executable = command.substringBeforeWhitespace()
        val tool = executable.removeSuffix(".exe")
        if (tool == "adb" || tool == "fastboot") {
            if ((tool == "fastboot") != fastboot) return Result.Rejected(Error.WrongMode)
            command = command.drop(executable.length).trimStart()
            prefixed = true
        }
        if (command.isBlank()) return Result.Rejected(Error.Empty)
        val verb = command.substringBeforeWhitespace()
        val arguments = command.drop(verb.length).trim()
        if (prefixed && verb.startsWith('-')) return Result.Rejected(Error.ClientOptions)
        if ((prefixed || fastboot) && verb == "devices") return Result.Rejected(Error.Devices)
        if (!fastboot) {
            if (prefixed && verb == "shell") {
                if (arguments.isBlank()) return Result.Rejected(Error.Empty)
                if (arguments.startsWith('-')) return Result.Rejected(Error.ClientOptions)
                return Result.Ready(arguments)
            }
            if (prefixed && (verb in AdbHostCommands || verb.startsWith("wait-for-"))) {
                return Result.Rejected(Error.HostCommand)
            }
            return Result.Ready(command)
        }

        // Fastboot 仅支持单条协议指令，不允许换行控制符或桌面端文件传输命令
        if (command.any { it == '\n' || it == '\r' || it == '\u0000' }) {
            return Result.Rejected(Error.FastbootSyntax)
        }
        if (verb in FastbootHostCommands || verb.startsWith('-')) {
            return Result.Rejected(Error.HostCommand)
        }
        if (verb in FastbootFileCommands) return Result.Rejected(Error.FileTransfer)
        val normalized =
            when (verb) {
                "getvar",
                "erase",
                "set_active" -> {
                    if (!SingleArgument.matches(arguments)) {
                        return Result.Rejected(Error.FastbootSyntax)
                    }
                    "$verb:$arguments"
                }
                "reboot" ->
                    when (arguments) {
                        "" -> "reboot"
                        "bootloader" -> "reboot-bootloader"
                        "fastboot",
                        "recovery" -> "reboot-$arguments"
                        else -> return Result.Rejected(Error.FastbootSyntax)
                    }
                else -> command // 原样保留协议语法与 OEM 扩展指令
            }
        return Result.Ready(normalized)
    }

    private fun String.substringBeforeWhitespace(): String = takeWhile { !it.isWhitespace() }

    private val SingleArgument = Regex("[A-Za-z0-9_.:-]+")
    private val AdbHostCommands =
        setOf(
            "connect",
            "disconnect",
            "pair",
            "mdns",
            "start-server",
            "kill-server",
            "server",
            "version",
            "help",
            "get-state",
            "get-serialno",
            "get-devpath",
            "features",
            "host-features",
            "install",
            "install-multiple",
            "install-multi-package",
            "uninstall",
            "push",
            "pull",
            "sync",
            "forward",
            "reverse",
            "tcpip",
            "usb",
            "root",
            "unroot",
            "remount",
            "disable-verity",
            "enable-verity",
            "sideload",
            "bugreport",
            "keygen",
            "emu",
            "jdwp",
            "track-jdwp",
            "attach",
            "detach",
            "track-devices",
            "reconnect",
        )
    private val FastbootHostCommands = setOf("help", "version", "wait-for-device")
    private val FastbootFileCommands =
        setOf(
            "flash",
            "flash:raw",
            "flashall",
            "update",
            "boot",
            "fetch",
            "download",
            "upload",
            "stage",
            "get_staged",
        )
}
