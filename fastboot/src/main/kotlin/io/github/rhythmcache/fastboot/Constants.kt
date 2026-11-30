package io.github.rhythmcache.fastboot

/**
 * Fastboot 协议传输与缓冲区常量定义。
 */
internal object FastbootConst {
    /** 单条 Fastboot 命令的最大字节长度。 */
    const val MAX_COMMAND_SIZE = 4096

    /** 单条 Fastboot 状态响应的最大字节长度。 */
    const val RESPONSE_MAX_SIZE = 256

    /** 等待设备单次响应的超时时间（毫秒）。 */
    const val RESPONSE_TIMEOUT_MS = 300_000L

    /** 协议允许的单次最大下载数据长度（4 GiB - 1）。 */
    const val MAX_DOWNLOAD_SIZE = 0xFFFFFFFFL

    /** DATA 阶段默认的读写分块大小（1 MiB）。 */
    const val DEFAULT_DATA_CHUNK_SIZE = 1024 * 1024

    /** 终端状态响应前缀长度（INFO / OKAY / FAIL / TEXT / DATA 均为 4 字节）。 */
    const val STATUS_PREFIX_LENGTH = 4

    /** 单次命令最多保留的 INFO 文本总字符数。 */
    const val MAX_INFO_TOTAL_CHARS = 64 * 1024

    /** 单次命令最多保留的 INFO 行数。 */
    const val MAX_INFO_LINES = 4096
}

/**
 * Fastboot 线协议命令构造器。
 */
internal object Commands {
    /** 启动镜像到内存并直接引导的命令。 */
    const val BOOT = "boot"

    /** 从设备回读数据的命令。 */
    const val UPLOAD = "upload"

    /**
     * 构造读取设备变量的命令。
     *
     * @param key 变量名（如 `max-download-size`、`current-slot`）。
     */
    fun getVar(key: String) = "getvar:$key"

    /**
     * 构造发起数据下载（主机 -> 设备）的命令。
     *
     * @param size 即将发送的数据总字节数，按 8 位小写十六进制编码。
     */
    fun download(size: Long) = "download:%08x".format(size)

    /**
     * 构造将已下载数据刷入指定分区的命令。
     *
     * @param partition 目标分区名称。
     */
    fun flash(partition: String) = "flash:$partition"

    /**
     * 构造从指定分区读取数据的命令。
     *
     * @param partition 目标分区名称。
     * @param offset 可选的起始读取偏移量（字节）。
     * @param size 可选的读取长度（字节），仅在指定 [offset] 时生效。
     */
    fun fetch(
        partition: String,
        offset: Long?,
        size: Long?,
    ): String {
        if (offset == null) return "fetch:$partition"
        return buildString {
            append("fetch:")
            append(partition)
            append(":0x%08x".format(offset))
            if (size != null) {
                append(":0x%08x".format(size))
            }
        }
    }
}
