package com.skynav.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual object Compression {
    actual fun zlibInflate(data: ByteArray): ByteArray {
        val inf = Inflater()
        inf.setInput(data)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            out.write(buf, 0, n)
        }
        inf.end()
        return out.toByteArray()
    }

    actual fun zlibDeflate(data: ByteArray): ByteArray {
        val d = Deflater(); d.setInput(data); d.finish()
        val out = ByteArrayOutputStream(); val buf = ByteArray(4096)
        while (!d.finished()) { val n = d.deflate(buf); out.write(buf, 0, n) }
        d.end()
        return out.toByteArray()
    }

    actual fun gunzip(data: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
}

private class FileSource(file: File) : RandomAccessSource {
    private val raf = RandomAccessFile(file, "r")
    override val length: Long get() = raf.length()
    @Synchronized override fun readFully(offset: Long, out: ByteArray) { raf.seek(offset); raf.readFully(out) }
    override fun close() = raf.close()
}

actual fun openRandomAccess(path: String): RandomAccessSource = FileSource(File(path))

actual class SimpleLock actual constructor() {
    actual fun <T> withLock(block: () -> T): T = synchronized(this) { block() }
}
