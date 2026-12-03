@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.skynav.core

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSDate
import platform.Foundation.NSRecursiveLock
import platform.Foundation.timeIntervalSince1970
import platform.posix.O_RDONLY
import platform.posix.fclose
import platform.posix.fflush
import platform.posix.fopen
import platform.posix.fputs
import platform.posix.fstat
import platform.posix.open
import platform.posix.pread
import platform.posix.stat
import platform.zlib.Z_DEFAULT_COMPRESSION
import platform.zlib.Z_FINISH
import platform.zlib.Z_NEED_DICT
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_STREAM_END
import platform.zlib.ZLIB_VERSION
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit_
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream

actual fun currentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

/** zlib from the iOS SDK, used the way java.util.zip uses it. */
actual object Compression {
    private const val MAX_WBITS = 15

    actual fun zlibInflate(data: ByteArray): ByteArray = inflateWith(data, MAX_WBITS)
    actual fun gunzip(data: ByteArray): ByteArray = inflateWith(data, 16 + MAX_WBITS)

    private fun inflateWith(data: ByteArray, windowBits: Int): ByteArray {
        if (data.isEmpty()) return ByteArray(0)
        val out = Growable()
        memScoped {
            val strm = alloc<z_stream>()
            strm.zalloc = null; strm.zfree = null; strm.opaque = null
            strm.next_in = null; strm.avail_in = 0u
            check(inflateInit2_(strm.ptr, windowBits, ZLIB_VERSION, sizeOf<z_stream>().toInt()) == Z_OK) { "inflateInit failed" }
            try {
                val chunk = ByteArray(16 * 1024)
                data.usePinned { inPin ->
                    chunk.usePinned { outPin ->
                        strm.next_in = inPin.addressOf(0).reinterpret<UByteVar>()
                        strm.avail_in = data.size.convert()
                        while (true) {
                            strm.next_out = outPin.addressOf(0).reinterpret<UByteVar>()
                            strm.avail_out = chunk.size.convert()
                            val r = inflate(strm.ptr, Z_NO_FLUSH)
                            val n = chunk.size - strm.avail_out.toInt()
                            out.append(chunk, n)
                            when (r) {
                                Z_STREAM_END -> break
                                Z_OK -> if (n == 0 && strm.avail_in.toInt() == 0) break   // truncated input: keep what we have
                                Z_BUF_ERROR, Z_NEED_DICT -> break
                                else -> throw IllegalStateException("Corrupt compressed data (zlib $r)")
                            }
                        }
                    }
                }
            } finally {
                inflateEnd(strm.ptr)
            }
        }
        return out.toByteArray()
    }

    actual fun zlibDeflate(data: ByteArray): ByteArray {
        val out = Growable()
        memScoped {
            val strm = alloc<z_stream>()
            strm.zalloc = null; strm.zfree = null; strm.opaque = null
            check(deflateInit_(strm.ptr, Z_DEFAULT_COMPRESSION, ZLIB_VERSION, sizeOf<z_stream>().toInt()) == Z_OK) { "deflateInit failed" }
            try {
                val input = if (data.isEmpty()) ByteArray(1) else data   // a valid address even for empty input
                val chunk = ByteArray(16 * 1024)
                input.usePinned { inPin ->
                    chunk.usePinned { outPin ->
                        strm.next_in = inPin.addressOf(0).reinterpret<UByteVar>()
                        strm.avail_in = data.size.convert()
                        while (true) {
                            strm.next_out = outPin.addressOf(0).reinterpret<UByteVar>()
                            strm.avail_out = chunk.size.convert()
                            val r = deflate(strm.ptr, Z_FINISH)
                            out.append(chunk, chunk.size - strm.avail_out.toInt())
                            if (r == Z_STREAM_END) break
                            check(r == Z_OK || r == Z_BUF_ERROR) { "deflate failed (zlib $r)" }
                        }
                    }
                }
            } finally {
                deflateEnd(strm.ptr)
            }
        }
        return out.toByteArray()
    }

    private class Growable {
        private var buf = ByteArray(16 * 1024); private var size = 0
        fun append(src: ByteArray, n: Int) {
            if (n <= 0) return
            if (size + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + n))
            src.copyInto(buf, size, 0, n); size += n
        }
        fun toByteArray() = buf.copyOf(size)
    }
}

/** pread() on a file descriptor: safe to call from several threads at once. */
private class PosixSource(path: String) : RandomAccessSource {
    private val fd: Int = open(path, O_RDONLY).also { require(it >= 0) { "Cannot open $path" } }

    override val length: Long
        get() = memScoped { val st = alloc<stat>(); if (fstat(fd, st.ptr) != 0) -1L else st.st_size }

    override fun readFully(offset: Long, out: ByteArray) {
        if (out.isEmpty()) return
        out.usePinned { pin ->
            var done = 0
            while (done < out.size) {
                val n = pread(fd, pin.addressOf(done), (out.size - done).convert(), (offset + done).convert())
                check(n > 0) { "Unexpected end of file at ${offset + done}" }
                done += n.toInt()
            }
        }
    }

    override fun close() { platform.posix.close(fd) }
}

actual fun openRandomAccess(path: String): RandomAccessSource = PosixSource(path)

actual class SimpleLock actual constructor() {
    private val lock = NSRecursiveLock()
    actual fun <T> withLock(block: () -> T): T {
        lock.lock()
        try { return block() } finally { lock.unlock() }
    }
}

/** A UTF-8 text file as the IGC writer's output (iOS side of `IgcWriter(writer, …)`). */
fun fileTextSink(path: String, append: Boolean = false): TextSink {
    val f = fopen(path, if (append) "a" else "w") ?: throw IllegalArgumentException("Cannot write $path")
    return object : TextSink {
        override fun write(s: String) { check(fputs(s, f) >= 0) { "Write failed: $path" } }
        override fun flush() { fflush(f) }
        override fun close() { fclose(f) }
    }
}

@Suppress("unused") private val keepByteVar: ByteVar? = null
