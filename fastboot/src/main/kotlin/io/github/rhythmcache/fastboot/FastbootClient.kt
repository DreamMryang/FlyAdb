package io.github.rhythmcache.fastboot

import io.github.rhythmcache.fastboot.sparse.ByteArraySource
import io.github.rhythmcache.fastboot.sparse.FileChannelSource
import io.github.rhythmcache.fastboot.sparse.ImageAnalyzer
import io.github.rhythmcache.fastboot.sparse.RandomAccessSource
import io.github.rhythmcache.fastboot.sparse.SparseFormatException
import io.github.rhythmcache.fastboot.sparse.SparsePlanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.channels.FileChannel

/**
 * Fastboot 高层业务客户端。
 *
 * 封装了设备变量查询、A/B 槽位自动解析、超限镜像自动 Sparse 稀疏分片刷写、
 * 镜像临时启动（boot）、暂存（stage）以及分区数据回读（upload / fetch）等能力。
 *
 * @property connection 底层 Fastboot 串行会话连接。
 */
class FastbootClient(
    private val connection: FastbootConnection,
) {
    /** 使用指定的底层传输通道创建客户端实例。 */
    constructor(transport: FastbootTransport) : this(FastbootConnection(transport))

    companion object {
        /** 单次下载允许的最大分片大小（1 GiB），与 AOSP fastboot 的 RESPARSE_LIMIT 一致。 */
        const val MAX_CHUNK_SIZE: Long = 1L shl 30

        /** 设备未上报有效 `max-download-size` 时使用的默认分片大小（256 MiB）。 */
        const val DEFAULT_CHUNK_SIZE: Long = 256L shl 20
    }

    /**
     * 查询设备变量值。
     *
     * @param key 变量名。
     * @return 设备返回的变量字符串。
     */
    suspend fun getVar(key: String): String = connection.rawCommand(Commands.getVar(key)).response

    /**
     * 获取设备的 `max-download-size` 容量上限。
     *
     * @return 解析后的字节数；若设备未返回、格式无效或返回 `FAIL`，则返回 `null`。
     */
    suspend fun getMaxDownloadSize(): Long? =
        try {
            parseDeviceSize(getVar("max-download-size"))
        } catch (_: FastbootException.DeviceFail) {
            null
        }

    /**
     * 将内存中的镜像字节数组刷入指定分区。若超出设备下载上限则自动切分为 Sparse 分片逐片刷写。
     *
     * @param partition 目标分区名（支持自动追加当前 A/B 槽位后缀）。
     * @param image 镜像字节数组。
     * @param onInfo 设备或分片过程的文本信息回调。
     * @param onProgress 刷写传输进度回调。
     * @param maxChunkSize 可选的分片大小上限覆盖值（字节）。
     */
    suspend fun flash(
        partition: String,
        image: ByteArray,
        onInfo: ((String) -> Unit)? = null,
        onProgress: ((Progress) -> Unit)? = null,
        maxChunkSize: Long? = null,
    ): FastbootResult =
        flashInternal(
            partition = partition,
            size = image.size.toLong(),
            onInfo = onInfo,
            onProgress = onProgress,
            maxChunkSize = maxChunkSize,
            directSource = { byteArraySource(image) },
            splitSource = { ByteArraySource(image) },
        )

    /**
     * 将文件流中的镜像刷入指定分区。调用方负责关闭 [stream]；若超出下载上限则要求底层通道支持随机定位。
     *
     * @param partition 目标分区名（支持自动追加当前 A/B 槽位后缀）。
     * @param stream 镜像输入流。
     * @param size 镜像总字节数。
     * @param onInfo 设备或分片过程的文本信息回调。
     * @param onProgress 刷写传输进度回调。
     * @param maxChunkSize 可选的分片大小上限覆盖值（字节）。
     */
    suspend fun flash(
        partition: String,
        stream: FileInputStream,
        size: Long,
        onInfo: ((String) -> Unit)? = null,
        onProgress: ((Progress) -> Unit)? = null,
        maxChunkSize: Long? = null,
    ): FastbootResult =
        flashInternal(
            partition = partition,
            size = size,
            onInfo = onInfo,
            onProgress = onProgress,
            maxChunkSize = maxChunkSize,
            directSource = { streamSource(stream) },
            splitSource = { seekableSource(stream.channel, size) },
        )

    /**
     * 统一处理直刷与超限自动分片刷写的公共流程。
     */
    private suspend inline fun flashInternal(
        partition: String,
        size: Long,
        noinline onInfo: ((String) -> Unit)?,
        noinline onProgress: ((Progress) -> Unit)?,
        maxChunkSize: Long?,
        directSource: () -> (Long, ByteArray, Int, Int) -> Int,
        splitSource: () -> RandomAccessSource,
    ): FastbootResult {
        val target = resolvePartition(partition)
        val limit = resolveChunkLimit(maxChunkSize)
        if (size > limit) {
            return flashSplit(target, splitSource(), limit, onInfo, onProgress)
        }
        download(size, directSource(), onProgress, onInfo)
        return connection.rawCommand(Commands.flash(target), onInfo = onInfo)
    }

    /**
     * 若目标分区支持 A/B 槽位且未显式指定后缀，则自动解析并附加当前活动槽位（`_a` / `_b`）。
     */
    private suspend fun resolvePartition(partition: String): String {
        if (partition.endsWith("_a") || partition.endsWith("_b")) return partition
        val hasSlot = try { getVar("has-slot:$partition") } catch (_: FastbootException.DeviceFail) { return partition }
        if (hasSlot.trim() != "yes") return partition
        val slot = getVar("current-slot").trim().removePrefix("_")
        if (slot != "a" && slot != "b") throw FastbootException.Protocol("Device did not report a valid current slot")
        return "${partition}_$slot"
    }

    /**
     * 下载镜像到设备内存并直接执行 `boot` 引导启动。
     *
     * @param stream 镜像输入流。
     * @param size 镜像字节数。
     * @param onProgress 下载进度回调。
     * @param onInfo 设备信息回调。
     */
    suspend fun boot(
        stream: FileInputStream,
        size: Long,
        onProgress: ((Progress) -> Unit)? = null,
        onInfo: ((String) -> Unit)? = null,
    ): FastbootResult {
        download(size, streamSource(stream), onProgress, onInfo)
        return connection.rawCommand(Commands.BOOT, onInfo = onInfo)
    }

    /**
     * 仅将镜像下载暂存到设备内存，不执行刷写或启动。
     *
     * @param stream 镜像输入流。
     * @param size 镜像字节数。
     * @param onProgress 下载进度回调。
     */
    suspend fun stage(
        stream: FileInputStream,
        size: Long,
        onProgress: ((Progress) -> Unit)? = null,
    ): FastbootResult = download(size, streamSource(stream), onProgress)

    /**
     * 构造基于内存字节数组的顺序读取数据源适配器。
     */
    private fun byteArraySource(image: ByteArray): (Long, ByteArray, Int, Int) -> Int =
        { offset, dest, destOffset, length ->
            System.arraycopy(image, offset.toInt(), dest, destOffset, length)
            length
        }

    /**
     * 构造基于输入流的顺序读取数据源适配器。
     */
    private fun streamSource(stream: InputStream): (Long, ByteArray, Int, Int) -> Int =
        { _, dest, destOffset, length -> readFully(stream, dest, destOffset, length) }

    /**
     * 循环从 [stream] 读取恰好 [length] 字节到 [dest]，未读满前遇到 EOF 则抛出异常。
     */
    private fun readFully(
        stream: InputStream,
        dest: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        var total = 0
        while (total < length) {
            val n = stream.read(dest, offset + total, length - total)
            if (n < 0) {
                throw FastbootException.Io(
                    "Unexpected EOF while reading source data (got $total of $length bytes)",
                )
            }
            total += n
        }
        return total
    }

    /**
     * 计算单分片大小上限：优先使用调用方指定的 [override]，否则读取设备 `max-download-size`，并始终不超过 [MAX_CHUNK_SIZE]。
     */
    private suspend fun resolveChunkLimit(override: Long?): Long {
        if (override != null) {
            if (override <= 0) throw FastbootException.BadArgument("maxChunkSize must be greater than 0")
            return minOf(override, MAX_CHUNK_SIZE)
        }
        return minOf(getMaxDownloadSize() ?: DEFAULT_CHUNK_SIZE, MAX_CHUNK_SIZE)
    }

    /**
     * 校验文件通道支持随机定位后包装为 [RandomAccessSource]。
     */
    private fun seekableSource(
        channel: FileChannel,
        size: Long,
    ): RandomAccessSource {
        try {
            FileChannelSource.requireSeekable(channel)
        } catch (e: IOException) {
            throw FastbootException.BadArgument(
                "This image is larger than the device's download limit and has to be flashed in pieces, " +
                    "but the file is not seekable (${e.message}). Copy it to local storage and try again.",
            )
        }
        return FileChannelSource(channel, size)
    }

    /**
     * 将超出单次传输上限的镜像解析并重切分为多个自包含的 Sparse 分片，按顺序下载并刷入设备。
     */
    private suspend fun flashSplit(
        partition: String,
        src: RandomAccessSource,
        limit: Long,
        onInfo: ((String) -> Unit)?,
        onProgress: ((Progress) -> Unit)?,
    ): FastbootResult {
        onInfo?.invoke("Scanning image for chunked flash of '$partition' (max ${limit / 1024} KB per chunk)...")
        val context = currentCoroutineContext()
        val checkedSource =
            object : RandomAccessSource {
                override val size: Long get() = src.size

                override fun read(position: Long, dest: ByteArray, offset: Int, length: Int): Int {
                    context.ensureActive()
                    return src.read(position, dest, offset, length)
                }
            }
        val pieces =
            try {
                withContext(Dispatchers.IO) { SparsePlanner.plan(ImageAnalyzer.analyze(checkedSource), limit) }
            } catch (e: SparseFormatException) {
                throw FastbootException.BadArgument("Invalid sparse image: ${e.message}")
            } catch (e: IllegalArgumentException) {
                throw FastbootException.BadArgument(e.message ?: "Chunk limit too small")
            } catch (e: IOException) {
                throw FastbootException.Io("Failed to read image: ${e.message}", e)
            }

        val total = pieces.sumOf { it.size }
        var done = 0L
        var last = FastbootResult("", emptyList())
        for ((i, piece) in pieces.withIndex()) {
            val index = i + 1
            onInfo?.invoke("Sending sparse '$partition' $index/${pieces.size} (${piece.size / 1024} KB)")
            val base = done
            connection.executeDownload(
                size = piece.size,
                source = { offset, dest, destOffset, length ->
                    try {
                        piece.read(src, offset, dest, destOffset, length)
                    } catch (e: IOException) {
                        throw FastbootException.Io("Failed to read image data at $offset: ${e.message}", e)
                    }
                },
                onProgress = { p -> onProgress?.invoke(Progress(base + p.current, total)) },
                onInfo = onInfo,
            )
            done += piece.size
            onInfo?.invoke("Writing '$partition' $index/${pieces.size}")
            last = connection.rawCommand(Commands.flash(partition), onInfo = onInfo)
            onInfo?.invoke("Completed sparse '$partition' $index/${pieces.size}")
        }
        return last
    }

    /**
     * 校验大小后执行底层 DATA 下载阶段（供 `flash`、`boot`、`stage` 复用）。
     */
    private suspend fun download(
        size: Long,
        source: (offset: Long, dest: ByteArray, destOffset: Int, length: Int) -> Int,
        onProgress: ((Progress) -> Unit)?,
        onInfo: ((String) -> Unit)? = null,
    ): FastbootResult {
        if (size <= 0) throw FastbootException.BadArgument("Image size must be greater than 0 bytes")
        return connection.executeDownload(size, source, onProgress = onProgress, onInfo = onInfo)
    }

    /**
     * 从设备回读最近一次暂存或生成的数据（`upload`）。
     *
     * @param sink 接收回读数据块的回调。
     * @param onProgress 回读进度回调。
     */
    suspend fun upload(
        sink: (data: ByteArray, length: Int) -> Unit,
        onProgress: ((Progress) -> Unit)? = null,
    ) {
        connection.executeUpload(Commands.UPLOAD, sink, onProgress = onProgress)
    }

    /**
     * 从设备指定分区读取数据（`fetch`）。
     *
     * 若未指定 [offset] 与 [size]，则自动查询 `max-fetch-size` 与 `partition-size`，分块拉取整块分区内容。
     *
     * @param partition 目标分区名。
     * @param sink 接收读取数据块的回调。
     * @param offset 可选的起始偏移量（字节）。
     * @param size 可选的读取长度（字节），提供 [size] 时必须同时提供 [offset]。
     * @param onProgress 读取进度回调。
     */
    suspend fun fetch(
        partition: String,
        sink: (data: ByteArray, length: Int) -> Unit,
        offset: Long? = null,
        size: Long? = null,
        onProgress: ((Progress) -> Unit)? = null,
    ) {
        if (offset != null || size != null) {
            if (offset == null) throw FastbootException.BadArgument("Fetch size requires an offset")
            connection.executeUpload(Commands.fetch(partition, offset, size), sink, onProgress = onProgress)
            return
        }
        val target = resolvePartition(partition)
        val limit =
            parseDeviceSize(getVar("max-fetch-size"))
                ?: throw FastbootException.Protocol("Device did not report a valid max-fetch-size")
        val total =
            parseDeviceSize(getVar("partition-size:$target"))
                ?: throw FastbootException.Protocol("Device did not report a valid partition size for $target")
        var position = 0L
        while (position < total) {
            val expected = minOf(limit, total - position, FastbootConst.MAX_DOWNLOAD_SIZE)
            var received = 0L
            connection.executeUpload(
                cmd = Commands.fetch(target, position, expected),
                sink = { data, length ->
                    received += length
                    sink(data, length)
                },
                onProgress = { onProgress?.invoke(Progress(position + it.current, total)) },
            )
            if (received != expected) throw FastbootException.Protocol("Fetch returned $received bytes, expected $expected")
            position += received
        }
    }
}
