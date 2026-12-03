package com.app.hihlo.upload

import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer

/**
 * OkHttp [RequestBody] wrapper that reports upload progress via [onProgress].
 */
class ProgressRequestBody(
    private val delegate: RequestBody,
    private val totalBytes: Long,
    private val onProgress: (bytesWritten: Long, contentLength: Long) -> Unit,
) : RequestBody() {

    override fun contentType(): MediaType? = delegate.contentType()
    override fun contentLength(): Long = totalBytes

    override fun writeTo(sink: BufferedSink) {
        var bytesWritten = 0L
        val progressSink = object : ForwardingSink(sink) {
            override fun write(source: okio.Buffer, byteCount: Long) {
                super.write(source, byteCount)
                bytesWritten += byteCount
                onProgress(bytesWritten, totalBytes)
            }
        }.buffer()
        delegate.writeTo(progressSink)
        progressSink.flush()
    }
}
