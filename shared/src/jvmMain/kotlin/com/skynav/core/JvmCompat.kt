package com.skynav.core

import java.io.File
import java.io.Writer

/*
 * Android-side conveniences with the same call shapes core/ had before it moved into the shared module,
 * so the app's existing code (FlightService, PackStore, tests) compiles unchanged.
 */

/** A java.io.Writer as the IGC writer's output. */
fun Writer.asTextSink(): TextSink = object : TextSink {
    override fun write(s: String) = this@asTextSink.write(s)
    override fun flush() = this@asTextSink.flush()
    override fun close() = this@asTextSink.close()
}

/** `IgcWriter(writer, header, signer)` as before: writes to a java.io.Writer. */
fun IgcWriter(out: Writer, header: IgcHeader, signer: IgcSigner? = null): IgcWriter = IgcWriter(out.asTextSink(), header, signer)

/** `PmTiles(file)` as before. */
fun PmTiles(file: File): PmTiles = PmTiles(file.path)
