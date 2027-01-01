package app.tirgumlive

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** The sound files of the talks, in the app's private folder: one file per session, named by its id. */
class Recordings(val dir: File) {
    fun file(id: String): File? = EXTENSIONS.map { File(dir, "$id.$it") }.firstOrNull { it.length() > 0 }
    fun fresh(id: String, extension: String): File { dir.mkdirs(); return File(dir, "$id.$extension") }
    fun delete(id: String) { EXTENSIONS.forEach { File(dir, "$id.$it").delete() } }
    /** Every talk's sound and its bytes. */
    fun all(): Map<String, Long> = dir.listFiles().orEmpty().filter { it.extension in EXTENSIONS && it.length() > 0 }
        .associate { it.nameWithoutExtension to it.length() }

    companion object {
        private val EXTENSIONS = listOf("ogg", "m4a")
        /** Above this the app says that the recordings take much room; it deletes nothing itself. */
        const val MUCH = 2_000_000_000L
        /** The room a recording leaves free on the phone. */
        const val SPARE = 300_000_000L
        fun mime(f: File) = if (f.extension == "m4a") "audio/mp4" else "audio/ogg"
    }
}

/**
 * Two sides that come from their own readers, put side by side: the other side on the left sets the pace, mine on the
 * right follows it by sample count (a gap is silence, more than two seconds ahead is dropped).
 */
class TwoSides(limit: Int = AudioInput.RATE * 2) {
    private val mine = ShortArray(limit)
    private var len = 0

    @Synchronized fun right(samples: ShortArray, n: Int) {
        val drop = (len + n - mine.size).coerceAtLeast(0).coerceAtMost(len)
        System.arraycopy(mine, drop, mine, 0, len - drop)
        len -= drop
        System.arraycopy(samples, 0, mine, len, n)
        len += n
    }

    @Synchronized fun left(samples: ShortArray, n: Int): ShortArray {
        val take = minOf(n, len)
        val out = ShortArray(n * 2) { i -> if (i % 2 == 0) samples[i / 2] else if (i / 2 < take) mine[i / 2] else 0 }
        System.arraycopy(mine, take, mine, 0, len - take)
        len -= take
        return out
    }
}

/**
 * One session's sound: 16 kHz, Opus in Ogg (AAC in .m4a where the phone has no Opus encoder). A microphone session is
 * mono; a call is stereo, the other side on the left and the user on the right. [failed] is called once, from the
 * recorder's own thread, when the recording ends before the session does; the translation never depends on it.
 */
class Recorder(private val files: Recordings, private val id: String, private val stereo: Boolean, private val failed: (noRoom: Boolean) -> Unit) {
    private val rate = AudioInput.RATE
    private val channels = if (stereo) 2 else 1
    /** A minute of 100 ms blocks: an encoder that is further behind has stopped. */
    private val blocks = ArrayBlockingQueue<ShortArray>(600)
    private val sides = TwoSides()
    @Volatile private var closing = false
    @Volatile private var broken = false
    private var written = 0L
    private val thread = Thread({ run() }, "recorder").apply { start() }

    /** The session's own audio (the microphone, or the other side of a call). */
    fun left(samples: ShortArray, n: Int) {
        if (closing || broken || n <= 0) return
        if (!blocks.offer(if (stereo) sides.left(samples, n) else samples.copyOf(n))) broken = true
    }

    /** The user's own side of a call. */
    fun right(samples: ShortArray, n: Int) { if (!closing && !broken && n > 0) sides.right(samples, n) }

    /** Ends the file and waits for it. */
    fun finish() {
        closing = true
        thread.join(15_000)
    }

    private fun run() {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxing = false
        var error: Throwable? = null
        try {
            val opus = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { i ->
                i.isEncoder && i.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, true) } }
            val file = files.fresh(id, if (opus) "ogg" else "m4a")
            if (file.parentFile!!.usableSpace < Recordings.SPARE) throw NoRoom()
            muxer = MediaMuxer(file.path, if (opus) MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val mime = if (opus) MediaFormat.MIMETYPE_AUDIO_OPUS else MediaFormat.MIMETYPE_AUDIO_AAC
            codec = MediaCodec.createEncoderByType(mime).apply {
                configure(MediaFormat.createAudioFormat(mime, rate, channels).apply {
                    setInteger(MediaFormat.KEY_BIT_RATE, SIDE_BIT_RATE * channels)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, rate * 2 * channels)
                    if (!opus) setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            Trace.event("recorder", "state" to "start", "mime" to mime, "channels" to channels)
            val info = MediaCodec.BufferInfo()
            var track = -1
            var block: ShortArray? = null
            var offset = 0
            var ended = false
            var checked = 0L
            while (true) {
                if (broken) throw IllegalStateException("the encoder is a minute behind")
                if (!ended) {
                    if (block == null) { block = blocks.poll(20, TimeUnit.MILLISECONDS); offset = 0 }
                    val last = block == null && closing && blocks.isEmpty()
                    if (block != null || last) codec.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { i ->
                        val at = written * 1_000_000L / rate
                        if (last) { codec.queueInputBuffer(i, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM); ended = true }
                        else {
                            val pcm = block!!
                            val into = codec.getInputBuffer(i)!!.apply { clear() }
                            val n = minOf(into.remaining() / 2 / channels * channels, pcm.size - offset)
                            into.put(ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN).also { b -> for (k in 0 until n) b.putShort(pcm[offset + k]) }.array())
                            codec.queueInputBuffer(i, 0, n * 2, at, 0)
                            written += n / channels
                            offset += n
                            if (offset >= pcm.size) block = null
                        }
                    }
                }
                while (true) {
                    val o = codec.dequeueOutputBuffer(info, if (ended) 10_000 else 0)
                    if (o == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer.addTrack(codec.outputFormat); muxer.start(); muxing = true }
                    if (o < 0) continue
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0 && muxing) muxer.writeSampleData(track, codec.getOutputBuffer(o)!!, info)
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                if (written - checked > rate * 30L) { checked = written; if (file.parentFile!!.usableSpace < Recordings.SPARE) throw NoRoom() }
            }
        } catch (e: Throwable) {
            error = e
            broken = true
            blocks.clear()
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }
            // what was written before a failure stays: a part of a talk is better than none
            runCatching { if (muxing) muxer?.stop() }; runCatching { muxer?.release() }
            if (written == 0L || !muxing) files.delete(id)
            if (error != null) Trace.error("recorder", error, "seconds" to written.toDouble() / rate)
            else Trace.event("recorder", "state" to "stop", "seconds" to written.toDouble() / rate)
            if (error != null) failed(error is NoRoom)
        }
    }

    class NoRoom : Exception("less than ${Recordings.SPARE / 1_000_000} MB free")

    companion object {
        /**
         * For each side, so that a quiet talk can be recognized again from its file. A quiet meeting, words wrong: 29.7 % in the
         * sound itself, 29.8 % at 64 kbit/s, 30.5 % at 48, 33.1 % at 32, 35.2 % at 24. Two sides at 16 each: 53.5 %, at 64: 29.5 %.
         * An hour is about 35 MB, with two sides 70 MB.
         */
        const val SIDE_BIT_RATE = 64_000
    }
}
