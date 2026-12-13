package com.quadrant.app.assist

import com.quadrant.ui.*

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.quadrant.core.Log
import org.json.JSONObject
import org.vosk.Recognizer
import java.io.File
import java.nio.ByteOrder

/**
 * A recording brought in from elsewhere, heard by Quado's own ears (7.0.7, the user: "have the
 * ability to import and export audios"). Anything this phone can play goes in: the file is decoded
 * with the phone's own decoders, folded to one channel, brought to 16 kHz and fed to the same
 * on device recogniser a voice note uses, so nothing leaves the phone. The words then go through
 * [com.quadrant.core.assist.Listen] exactly as if they had been spoken into the app.
 */
object AudioImport {

    /** What was heard: the words, how long the recording runs, and whether it could be listened to at all. */
    class Heard(val words: String, val seconds: Int, val listened: Boolean)

    /**
     * Decodes and hears [file]. Call off the main thread; [progress] runs 0 to 1 as it goes and
     * [cancelled] is checked between buffers. A recording that can't be decoded throws.
     */
    fun hear(context: Context, file: File, progress: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }): Heard {
        val ex = MediaExtractor()
        ex.setDataSource(file.path)
        try {
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: error("There is no sound in that file.")
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val seconds = (durationUs / 1_000_000L).toInt()
            // English only, like a voice note: the recogniser's model is the small English one.
            val model = if (OwnEars.usable(context)) OwnEars.model(context) else null
            if (model == null) return Heard("", seconds, false)

            val rec = Recognizer(model, OwnEars.RATE.toFloat())
            val codec = MediaCodec.createDecoderByType(mime)
            val words = StringBuilder()
            fun take(json: String, key: String) {
                val t = JSONObject(json).optString(key).trim()
                if (t.isNotEmpty()) { if (words.isNotEmpty()) words.append(' '); words.append(t) }
            }
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var floats = false
                val resample = Resampler(rate)
                val out = ByteArray(OwnEars.RATE / 5 * 2) // 200 ms at a time, as the microphone feeds it
                var filled = 0
                fun emit(sample: Short) {
                    out[filled++] = (sample.toInt() and 0xff).toByte()
                    out[filled++] = (sample.toInt() shr 8 and 0xff).toByte()
                    if (filled == out.size) {
                        if (rec.acceptWaveForm(out, filled)) take(rec.result, "text")
                        filled = 0
                    }
                }
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                var mono = ShortArray(0)
                while (!outputDone) {
                    if (cancelled()) error("Cancelled")
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val buf = codec.getInputBuffer(i)!!
                            val n = ex.readSampleData(buf, 0)
                            if (n < 0) {
                                codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                                ex.advance()
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    when {
                        o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val f = codec.outputFormat
                            rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            floats = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                            resample.from = rate
                        }
                        o >= 0 -> {
                            val buf = codec.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN)
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            val frames = if (floats) info.size / 4 / channels else info.size / 2 / channels
                            if (mono.size < frames) mono = ShortArray(frames)
                            if (floats) {
                                val fb = buf.asFloatBuffer()
                                for (k in 0 until frames) {
                                    var sum = 0f
                                    for (c in 0 until channels) sum += fb.get(k * channels + c)
                                    mono[k] = (sum / channels * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                                }
                            } else {
                                val sb = buf.asShortBuffer()
                                for (k in 0 until frames) {
                                    var sum = 0
                                    for (c in 0 until channels) sum += sb.get(k * channels + c)
                                    mono[k] = (sum / channels).toShort()
                                }
                            }
                            resample.push(mono, frames, ::emit)
                            codec.releaseOutputBuffer(o, false)
                            if (durationUs > 0) progress((info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f))
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        }
                    }
                }
                if (filled > 0 && rec.acceptWaveForm(out, filled)) take(rec.result, "text")
                take(rec.finalResult, "text")
                progress(1f)
            } finally {
                runCatching { codec.stop() }
                codec.release()
                rec.close()
            }
            Log.w("AudioImport", "heard ${words.length} characters from a ${seconds}s recording")
            return Heard(words.toString(), seconds, true)
        } finally {
            ex.release()
        }
    }

    /** How long a recording runs, in seconds, read from the file itself; null when it can't be read. */
    fun seconds(file: File): Int? = runCatching {
        val r = android.media.MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { (it / 1000).toInt() }
        } finally { r.release() }
    }.getOrNull()

    /**
     * One channel of samples at any rate in, 16 kHz out, by straight lines between neighbouring
     * samples. Kept across buffers, so a recording decoded in pieces comes out as one.
     */
    private class Resampler(var from: Int) {
        private var at = 0.0      // where the next output sample falls, counted in input samples
        private var base = 0L     // the input index of the current buffer's first sample
        private var previous: Short = 0

        fun push(x: ShortArray, n: Int, emit: (Short) -> Unit) {
            if (n <= 0) return
            val step = from.toDouble() / OwnEars.RATE
            while (true) {
                val local = at - base
                val k = kotlin.math.floor(local).toInt()
                if (k + 1 >= n) break
                val a = if (k < 0) previous.toInt() else x[k].toInt()
                val b = x[k + 1].toInt()
                emit((a + (b - a) * (local - k)).toInt().toShort())
                at += step
            }
            previous = x[n - 1]
            base += n
        }
    }
}
