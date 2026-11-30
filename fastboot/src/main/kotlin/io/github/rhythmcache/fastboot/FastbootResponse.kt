package io.github.rhythmcache.fastboot

/**
 * Fastboot 线协议单帧原始响应模型。
 */
internal sealed class RawResponse {
    /** 设备返回操作成功（`OKAY`）。 */
    data class Okay(val message: String) : RawResponse()

    /** 设备返回操作失败（`FAIL`）。 */
    data class Fail(val message: String) : RawResponse()

    /** 设备输出过程提示信息（`INFO`）。 */
    data class Info(val message: String) : RawResponse()

    /** 设备输出纯文本信息（`TEXT`）。 */
    data class Text(val message: String) : RawResponse()

    /** 设备进入数据阶段确认（`DATA`），携带预期传输字节数 [size]。 */
    data class Data(val size: Long) : RawResponse()
}

/**
 * 单次 Fastboot 命令执行完成后的汇总结果。
 *
 * @property response 设备最终在 `OKAY` 帧中返回的响应文本。
 * @property info 命令执行期间设备发出的 `INFO` 日志列表。
 */
data class FastbootResult(
    val response: String,
    val info: List<String>,
)

/**
 * 数据传输进度模型。
 *
 * @property current 已完成传输的字节数。
 * @property total 本次传输的总字节数。
 */
data class Progress(
    val current: Long,
    val total: Long,
)
