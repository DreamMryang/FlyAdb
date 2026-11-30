package io.github.rhythmcache.fastboot

/**
 * Fastboot 协议执行过程中可能抛出的异常基类。
 *
 * @param message 错误描述信息。
 * @param cause 底层异常原因（如果有）。
 */
sealed class FastbootException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** 底层传输读写异常或流意外结束。 */
    class Io(message: String, cause: Throwable? = null) : FastbootException(message, cause)

    /** 设备返回的数据帧不符合 Fastboot 协议规范。 */
    class Protocol(message: String) : FastbootException(message)

    /** 设备明确返回 `FAIL` 状态并附带错误信息。 */
    class DeviceFail(message: String) : FastbootException(message)

    /** 等待设备响应超时。 */
    class Timeout(message: String = "fastboot operation timed out") : FastbootException(message)

    /** 调用方传入的参数不合法（如空命令、非法大小或不可定位的数据流）。 */
    class BadArgument(message: String) : FastbootException(message)
}
