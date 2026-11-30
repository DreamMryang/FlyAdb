package io.github.rhythmcache.fastboot

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable

/**
 * Fastboot 半双工连接会话管理器。
 *
 * 通过内部互斥锁 [mutex] 将所有命令与数据传输串行化，确保指令帧与数据帧在底层通道上不会交错。
 *
 * @property transport 底层字节传输通道。
 */
class FastbootConnection(
    private val transport: FastbootTransport,
) : Closeable {
    private val mutex = Mutex()

    /**
     * 发送一条不含 DATA 阶段的原始 Fastboot 命令并等待终端状态响应。
     *
     * @param cmd 要发送的 ASCII 命令字符串。
     * @param onInfo 收到设备 `INFO` 帧时的回调。
     * @param onText 收到设备 `TEXT` 帧时的回调。
     * @return 设备返回的终端结果与过程 INFO 列表。
     */
    suspend fun rawCommand(
        cmd: String,
        onInfo: ((String) -> Unit)? = null,
        onText: ((String) -> Unit)? = null,
    ): FastbootResult =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                writeCommand(cmd)
                readTerminalLocked(
                    buf = ByteArray(FastbootConst.RESPONSE_MAX_SIZE),
                    onInfo = onInfo,
                    onText = onText,
                    unexpectedDataMessage = "Unexpected DATA response in rawCommand (no data phase handler)",
                )
            }
        }

    /**
     * 在单次互斥锁内执行完整的 DATA 发送周期：发送 `download` 命令 -> 等待 `DATA` 确认 -> 分块发送字节 -> 等待终端响应。
     *
     * @param size 要发送的数据总字节数。
     * @param source 按偏移量读取待发送数据的回调。
     * @param chunkSize 单次写入底层传输通道的块大小（字节）。
     * @param onProgress 发送进度回调。
     * @param onInfo 收到设备 `INFO` 帧时的回调。
     * @return 设备最终返回的 [FastbootResult]。
     */
    internal suspend fun executeDownload(
        size: Long,
        source: (offset: Long, dest: ByteArray, destOffset: Int, length: Int) -> Int,
        chunkSize: Int = FastbootConst.DEFAULT_DATA_CHUNK_SIZE,
        onProgress: ((Progress) -> Unit)? = null,
        onInfo: ((String) -> Unit)? = null,
    ): FastbootResult {
        if (size <= 0 || size.toULong() > FastbootConst.MAX_DOWNLOAD_SIZE.toULong()) {
            throw FastbootException.BadArgument(
                "Download size out of range (got $size, max ${FastbootConst.MAX_DOWNLOAD_SIZE})",
            )
        }
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val cmd = Commands.download(size)
                writeCommand(cmd)
                val buf = ByteArray(FastbootConst.RESPONSE_MAX_SIZE)
                val ackSize = awaitDataPhase(buf, cmd, onInfo)
                if (ackSize != size) {
                    throw FastbootException.Protocol("DATA size mismatch: requested $size, received $ackSize")
                }
                sendChunked(size, source, chunkSize, onProgress)
                readTerminalLocked(buf, onInfo)
            }
        }
    }

    /**
     * 在单次互斥锁内执行完整的 DATA 接收周期：发送命令 -> 等待 `DATA` 长度确认 -> 分块接收字节 -> 等待终端响应。
     *
     * @param cmd 触发设备回传数据的命令（如 `upload` 或 `fetch:...`）。
     * @param sink 接收每块数据的回调。
     * @param chunkSize 单次从底层传输通道读取的块大小（字节）。
     * @param onProgress 接收进度回调。
     * @return 设备最终返回的 [FastbootResult]。
     */
    internal suspend fun executeUpload(
        cmd: String,
        sink: (data: ByteArray, length: Int) -> Unit,
        chunkSize: Int = FastbootConst.DEFAULT_DATA_CHUNK_SIZE,
        onProgress: ((Progress) -> Unit)? = null,
    ): FastbootResult =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                writeCommand(cmd)
                val buf = ByteArray(FastbootConst.RESPONSE_MAX_SIZE)
                val size = awaitDataPhase(buf, cmd, onInfo = null)
                if (size <= 0) {
                    throw FastbootException.Protocol("$cmd request failed, device reports $size bytes available")
                }
                recvChunked(size, chunkSize, sink, onProgress)
                readTerminalLocked(buf)
            }
        }

    /**
     * 循环读取设备响应直至收到 `DATA` 确认帧，期间透传 `INFO` 并忽略 `TEXT`。
     */
    private suspend fun awaitDataPhase(
        buf: ByteArray,
        cmd: String,
        onInfo: ((String) -> Unit)?,
    ): Long {
        while (true) {
            when (val resp = readOneResponse(buf)) {
                is RawResponse.Data -> return resp.size
                is RawResponse.Info -> onInfo?.invoke(resp.message)
                is RawResponse.Text -> Unit
                is RawResponse.Fail -> throw FastbootException.DeviceFail("remote: '${resp.message}'")
                is RawResponse.Okay -> throw FastbootException.Protocol("Expected DATA response to $cmd")
            }
        }
    }

    /**
     * 使用单个可复用缓冲区从设备分块读取共计 [size] 字节的数据并写入 [sink]。
     */
    private suspend fun recvChunked(
        size: Long,
        chunkSize: Int,
        sink: (data: ByteArray, length: Int) -> Unit,
        onProgress: ((Progress) -> Unit)?,
    ) {
        val chunk = ByteArray(chunkSize)
        var received = 0L
        while (received < size) {
            currentCoroutineContext().ensureActive()
            val want = minOf(chunkSize.toLong(), size - received).toInt()
            val n =
                try {
                    transport.read(chunk, 0, want)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw FastbootException.Io("Read from device failed in recvChunked()", e)
                }
            if (n <= 0) throw FastbootException.Io("Unexpected EOF while reading data phase")
            sink(chunk, n)
            received += n
            onProgress?.invoke(Progress(received, size))
        }
    }

    /**
     * 校验命令格式为可打印 ASCII 且长度合法后，通过底层通道发送命令字节。
     */
    private fun writeCommand(cmd: String) {
        if (cmd.isEmpty() || cmd.any { it.code !in 32..126 }) {
            throw FastbootException.BadArgument("Command must be printable ASCII")
        }
        val bytes = cmd.toByteArray(Charsets.UTF_8)
        if (bytes.size > FastbootConst.MAX_COMMAND_SIZE) {
            throw FastbootException.BadArgument("Command exceeds max size (${FastbootConst.MAX_COMMAND_SIZE} bytes)")
        }
        try {
            transport.write(bytes, 0, bytes.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw FastbootException.Io("Write to device failed", e)
        }
    }

    /**
     * 持续读取设备状态帧直到收到终端状态（`OKAY` 或 `FAIL`），并收集受限长度内的 `INFO` 日志。
     */
    private suspend fun readTerminalLocked(
        buf: ByteArray,
        onInfo: ((String) -> Unit)? = null,
        onText: ((String) -> Unit)? = null,
        unexpectedDataMessage: String = "Unexpected DATA while awaiting terminal status",
    ): FastbootResult {
        val infoLines = mutableListOf<String>()
        var infoLength = 0
        while (true) {
            when (val resp = readOneResponse(buf)) {
                is RawResponse.Info -> {
                    onInfo?.invoke(resp.message)
                    if (infoLength < FastbootConst.MAX_INFO_TOTAL_CHARS && infoLines.size < FastbootConst.MAX_INFO_LINES) {
                        infoLines += resp.message.take(FastbootConst.MAX_INFO_TOTAL_CHARS - infoLength)
                        infoLength += maxOf(1, resp.message.length)
                    }
                }
                is RawResponse.Text -> onText?.invoke(resp.message)
                is RawResponse.Okay -> return FastbootResult(resp.message, infoLines)
                is RawResponse.Fail -> throw FastbootException.DeviceFail("remote: '${resp.message}'")
                is RawResponse.Data -> throw FastbootException.Protocol(unexpectedDataMessage)
            }
        }
    }

    /**
     * 带超时控制地从底层通道读取一帧状态响应并解析为 [RawResponse]。
     */
    private suspend fun readOneResponse(buf: ByteArray): RawResponse {
        val n =
            try {
                withTimeoutOrNull(FastbootConst.RESPONSE_TIMEOUT_MS) {
                    transport.read(buf, 0, FastbootConst.RESPONSE_MAX_SIZE)
                } ?: throw FastbootException.Timeout()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FastbootException) {
                throw e
            } catch (e: Exception) {
                throw FastbootException.Io("Status read failed", e)
            }
        if (n <= 0) throw FastbootException.Io("Status read failed: EOF")

        val text = buf.decodeToString(0, n).substringBefore('\u0000')
        val payload = if (text.length >= FastbootConst.STATUS_PREFIX_LENGTH) text.substring(FastbootConst.STATUS_PREFIX_LENGTH) else ""

        return when {
            text.startsWith("INFO") -> RawResponse.Info(payload)
            text.startsWith("OKAY") -> RawResponse.Okay(payload)
            text.startsWith("FAIL") -> RawResponse.Fail(payload)
            text.startsWith("TEXT") -> RawResponse.Text(payload)
            text.startsWith("DATA") -> {
                val hex = payload.trim()
                if (hex.length != 8) throw FastbootException.Protocol("Invalid DATA size field: '$hex'")
                val size =
                    hex.toLongOrNull(16)
                        ?: throw FastbootException.Protocol("Invalid DATA size field: '$hex'")
                if (size > FastbootConst.MAX_DOWNLOAD_SIZE) throw FastbootException.Protocol("Data size too large ($size)")
                RawResponse.Data(size)
            }
            else -> throw FastbootException.Protocol("Device sent unknown status code: $text")
        }
    }

    /**
     * 使用单个可复用缓冲区从 [source] 分块拉取共计 [total] 字节并写入设备。
     */
    private suspend fun sendChunked(
        total: Long,
        source: (offset: Long, dest: ByteArray, destOffset: Int, length: Int) -> Int,
        chunkSize: Int,
        onProgress: ((Progress) -> Unit)?,
    ) {
        val chunk = ByteArray(chunkSize)
        var sent = 0L
        while (sent < total) {
            currentCoroutineContext().ensureActive()
            val want = minOf(chunkSize.toLong(), total - sent).toInt()
            val n = source(sent, chunk, 0, want)
            if (n <= 0 || n > want) throw FastbootException.Io("Invalid source length $n at offset $sent")
            try {
                transport.write(chunk, 0, n)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw FastbootException.Io("Write to device failed in sendChunked()", e)
            }
            sent += n
            onProgress?.invoke(Progress(sent, total))
        }
    }

    /**
     * 关闭底层传输通道。
     */
    override fun close() {
        transport.close()
    }
}
