package app.tirgumlive

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** The end of a recording, copied without encoding it again: a letter takes only so many bytes. */
object SoundTail {
    /** Mail adds a third to a file, and most servers take 25 MB. */
    const val MAX = 18_000_000L

    /** Seconds of the end that go into [MAX]; null: the whole recording does. */
    fun seconds(bytes: Long, seconds: Long, most: Long = MAX): Long? = if (bytes <= most) null else seconds * most / bytes * 95 / 100

    fun cut(from: File, to: File, most: Long = MAX) {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(from.path)
            ex.selectTrack(0)
            val format = ex.getTrackFormat(0)
            val length = format.getLong(MediaFormat.KEY_DURATION)
            val start = length - length / from.length() * most * 95 / 100
            ex.seekTo(start.coerceAtLeast(0), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            to.parentFile!!.mkdirs()
            val mux = MediaMuxer(to.path, if (from.extension == "m4a") MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4 else MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
            try {
                val track = mux.addTrack(format)
                mux.start()
                val buffer = ByteBuffer.allocate(1 shl 18)
                val info = MediaCodec.BufferInfo()
                var first = -1L
                while (true) {
                    val n = ex.readSampleData(buffer, 0)
                    if (n < 0) break
                    if (first < 0) first = ex.sampleTime
                    info.set(0, n, ex.sampleTime - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    mux.writeSampleData(track, buffer, info)
                    ex.advance()
                }
                mux.stop()
            } finally { mux.release() }
        } finally { ex.release() }
    }
}
