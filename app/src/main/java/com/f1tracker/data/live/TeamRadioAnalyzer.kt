package com.f1tracker.data.live

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Downloads team radio clips, decodes them on the device and reports where the speech is.
 *
 * Results are cached by URL in memory and as small text files in `cacheDir/team_radio/`, next to
 * the downloaded MP3 bytes, so a clip is downloaded and decoded at most once; repeated calls for
 * the same URL return immediately. Concurrent calls for the same URL share one analysis. At most
 * [MAX_CONCURRENT] clips are downloaded and decoded at the same time. A clip of 10–15 seconds
 * takes well under a second to analyse, so checking 5–10 clips in a row is inexpensive.
 *
 * All work runs on [Dispatchers.IO] (download and decoding) and [Dispatchers.Default] (detection);
 * [analyze] may be called from the main thread.
 */
class TeamRadioAnalyzer(context: Context, private val httpClient: OkHttpClient) {

    private val cacheDir = File(context.cacheDir, CACHE_DIR_NAME)
    private val results = ConcurrentHashMap<String, RadioSpeech>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<RadioSpeech?>>()
    private val permits = Semaphore(MAX_CONCURRENT)

    /** Returns the cached result for [url] without any I/O, or null when it is not in memory. */
    fun cached(url: String): RadioSpeech? = results[url]

    /**
     * Returns the speech analysis of the MP3 clip at [url], or null when the clip cannot be
     * downloaded or decoded. Failures are not cached, so a later call retries.
     */
    suspend fun analyze(url: String): RadioSpeech? {
        results[url]?.let { return it }
        val pending = CompletableDeferred<RadioSpeech?>()
        val existing = inFlight.putIfAbsent(url, pending)
        if (existing != null) return existing.await()
        return try {
            val result = withContext(Dispatchers.IO) { readCachedResult(url) }
                ?: permits.withPermit { compute(url) }
            if (result != null) results[url] = result
            pending.complete(result)
            result
        } catch (e: CancellationException) {
            pending.complete(null)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Team radio analysis failed for $url", e)
            pending.complete(null)
            null
        } finally {
            inFlight.remove(url, pending)
        }
    }

    /** Downloads (or reads from disk), decodes and analyses one clip, then stores the result. */
    private suspend fun compute(url: String): RadioSpeech? {
        val audio = withContext(Dispatchers.IO) {
            val file = audioFile(url)
            if (!file.exists() && !download(url, file)) return@withContext null
            decodeToMono(file) ?: run {
                file.delete()
                null
            }
        } ?: return null
        val result = withContext(Dispatchers.Default) {
            val (samples, rate) = resampleTo16k(audio.samples, audio.sampleRate)
            SpeechDetector.detect(samples, rate)
        }
        withContext(Dispatchers.IO) { writeCachedResult(url, result) }
        return result
    }

    private fun download(url: String, target: File): Boolean {
        cacheDir.mkdirs()
        // The bytes are kept in this analyzer's own cache, so the shared HTTP cache does not store them.
        val request = Request.Builder().url(url).cacheControl(CacheControl.Builder().noStore().build()).get().build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "Team radio download returned ${response.code} for $url")
                return false
            }
            val body = response.body ?: return false
            val temp = File(cacheDir, target.name + ".part")
            body.byteStream().use { input -> temp.outputStream().use { input.copyTo(it) } }
            return temp.renameTo(target)
        }
    }

    /** Mono PCM samples in the range -1..1 and their sample rate. */
    private class DecodedAudio(val samples: FloatArray, val sampleRate: Int)

    /**
     * Decodes the first audio track of [file] with [MediaCodec] and mixes all channels down to
     * mono. Returns null when the file has no decodable audio track.
     */
    private fun decodeToMono(file: File): DecodedAudio? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val inputFormat = extractor.getTrackFormat(trackIndex)
            extractor.selectTrack(trackIndex)
            val decoder = MediaCodec.createDecoderByType(inputFormat.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var floatPcm = false
            val maxSamples = sampleRate.toLong() * MAX_CLIP_SECONDS
            var output = FloatArray(sampleRate * 16)
            var count = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = decoder.outputFormat
                        sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIndex >= 0 -> {
                        if (info.size > 0 && count < maxSamples) {
                            val buffer = decoder.getOutputBuffer(outIndex)!!.order(ByteOrder.nativeOrder())
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val frames = if (floatPcm) info.size / 4 / channels else info.size / 2 / channels
                            if (count + frames > output.size) {
                                output = output.copyOf(max(output.size * 2, count + frames))
                            }
                            if (floatPcm) {
                                val view = buffer.asFloatBuffer()
                                for (f in 0 until frames) {
                                    var sum = 0f
                                    repeat(channels) { sum += view.get() }
                                    output[count++] = sum / channels
                                }
                            } else {
                                val view = buffer.asShortBuffer()
                                for (f in 0 until frames) {
                                    var sum = 0f
                                    repeat(channels) { sum += view.get() / 32768f }
                                    output[count++] = sum / channels
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            if (count == 0) return null
            return DecodedAudio(output.copyOf(count), sampleRate)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun audioFile(url: String) = File(cacheDir, key(url) + ".mp3")

    private fun resultFile(url: String) = File(cacheDir, key(url) + ".speech")

    /** Reads a stored result written by [writeCachedResult], or null when none is usable. */
    private fun readCachedResult(url: String): RadioSpeech? {
        val file = resultFile(url)
        if (!file.exists()) return null
        val parts = runCatching { file.readText().trim().split(',') }.getOrNull() ?: return null
        if (parts.size != 6 || parts[0] != RESULT_FORMAT_VERSION) return null
        return runCatching {
            RadioSpeech(
                hasSpeech = parts[1].toBooleanStrict(),
                speechStartMs = parts[2].toLong(),
                speechEndMs = parts[3].toLong(),
                durationMs = parts[4].toLong(),
                speechRatio = parts[5].toFloat()
            )
        }.getOrNull()
    }

    private fun writeCachedResult(url: String, result: RadioSpeech) {
        cacheDir.mkdirs()
        runCatching {
            resultFile(url).writeText(
                listOf(
                    RESULT_FORMAT_VERSION, result.hasSpeech, result.speechStartMs,
                    result.speechEndMs, result.durationMs, result.speechRatio
                ).joinToString(",")
            )
        }
    }

    private fun key(url: String): String =
        MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val TAG = "TeamRadioAnalyzer"
        private const val CACHE_DIR_NAME = "team_radio"

        /** Maximum number of clips downloaded and decoded at the same time. */
        const val MAX_CONCURRENT = 2

        /** Audio beyond this length is ignored; team radio clips are well below it. */
        private const val MAX_CLIP_SECONDS = 180

        private const val CODEC_TIMEOUT_US = 10_000L

        /** Version of the detector stored with cached results; change it when thresholds change. */
        private const val RESULT_FORMAT_VERSION = "v1"

        /** Sample rate at which the detector thresholds were tuned. */
        const val ANALYSIS_SAMPLE_RATE = 16_000

        /**
         * Converts [samples] at [sampleRate] to [ANALYSIS_SAMPLE_RATE] with a fourth-order
         * Butterworth low-pass at 7 kHz followed by linear interpolation. Rates at or below the
         * analysis rate are returned unchanged.
         */
        internal fun resampleTo16k(samples: FloatArray, sampleRate: Int): Pair<FloatArray, Int> {
            if (sampleRate <= ANALYSIS_SAMPLE_RATE) return samples to sampleRate
            val first = SpeechDetector.Biquad.lowPass(7000.0, 0.5412, sampleRate)
            val second = SpeechDetector.Biquad.lowPass(7000.0, 1.3066, sampleRate)
            val filtered = FloatArray(samples.size) { i ->
                second.process(first.process(samples[i].toDouble())).toFloat()
            }
            val step = sampleRate.toDouble() / ANALYSIS_SAMPLE_RATE
            val outSize = (samples.size / step).toInt()
            val out = FloatArray(outSize) { i ->
                val position = i * step
                val index = position.toInt()
                val fraction = (position - index).toFloat()
                val next = if (index + 1 < filtered.size) filtered[index + 1] else filtered[index]
                filtered[index] + (next - filtered[index]) * fraction
            }
            return out to ANALYSIS_SAMPLE_RATE
        }
    }
}


/**
 * Speech analysis result for one team radio clip.
 *
 * @property hasSpeech true when the clip contains at least [SpeechDetector.MIN_SPEECH_MS] of speech.
 * @property speechStartMs start of the spoken part, padded and clamped to the clip; 0 when
 *   [hasSpeech] is false.
 * @property speechEndMs end of the spoken part, padded and clamped to the clip; equal to
 *   [durationMs] when [hasSpeech] is false.
 * @property durationMs duration of the decoded clip.
 * @property speechRatio fraction of the clip's frames classified as speech after smoothing.
 */
data class RadioSpeech(
    val hasSpeech: Boolean,
    val speechStartMs: Long,
    val speechEndMs: Long,
    val durationMs: Long,
    val speechRatio: Float
)

/**
 * Detects speech in F1 team radio audio and locates its first and last spoken frames.
 *
 * Team radio clips carry steady engine noise whose energy lies mostly below about 2.2 kHz, while
 * speech adds bursts of energy in the 2.6–4.2 kHz presence band (consonants and upper formants)
 * and strong voiced bursts across the 300–3400 Hz speech band. The detector works on 20 ms frames
 * and measures, per frame, the energy in three band-pass bands relative to each band's noise
 * floor, taken as the 20th percentile of that band's frame energies over the clip:
 *
 * - speech band 300–3400 Hz (one biquad section),
 * - presence band 2600–4200 Hz (two cascaded biquad sections),
 * - mid band 1000–2300 Hz (two cascaded biquad sections).
 *
 * A frame is a speech frame when its speech band is at least [SPEECH_BAND_DB] above the floor and
 * either its presence band is at least [PRESENCE_DB] above the floor (consonants, bright vowels),
 * or its speech band is at least [VOICED_SPEECH_DB] and its mid band at least [VOICED_MID_DB]
 * above the floor and the speech band envelope varies by at least [VOICED_MODULATION_DB]
 * (standard deviation over ±[MODULATION_HALF_WINDOW_MS]) around the frame (voiced vowels, which
 * rise and fall with the 3–6 Hz syllable rate). The mid band and modulation requirements reject
 * steady tones such as pit limiter beeps, which raise the speech band without raising the mid
 * band and keep a constant level.
 *
 * Speech frames separated by gaps of up to [HANGOVER_MS] are joined into segments; segments with
 * fewer than [MIN_SEGMENT_FRAMES] speech frames are discarded as clicks. The outer boundaries are
 * then extended by up to [EXTEND_MS] while the speech band stays [EXTEND_DB] above the floor, to
 * include quiet word onsets and endings. The clip has speech when the segments total at least
 * [MIN_SPEECH_MS]; the reported range is padded by [PAD_START_MS] and [PAD_END_MS].
 *
 * Thresholds were tuned on fifteen 2026 Abu Dhabi race and qualifying team radio clips: all
 * twelve clips with speech were accepted and all three engine-only clips were rejected, with a
 * mean absolute boundary error of 52 ms at the start and 133 ms at the end before padding, and
 * no speech outside the padded range.
 *
 * The detector is pure Kotlin, holds no state and is safe to call from any thread.
 */
object SpeechDetector {

    /** Frame length used for all frame energies. */
    const val FRAME_MS = 20

    /** Minimum speech band level above its noise floor for any speech frame, in dB. */
    const val SPEECH_BAND_DB = 4.0

    /** Minimum presence band level above its noise floor for a consonant or bright frame, in dB. */
    const val PRESENCE_DB = 8.0

    /** Minimum speech band level above its noise floor for a voiced frame, in dB. */
    const val VOICED_SPEECH_DB = 8.0

    /** Minimum mid band level above its noise floor for a voiced frame, in dB. */
    const val VOICED_MID_DB = 4.0

    /** Minimum standard deviation of the speech band level around a voiced frame, in dB. */
    const val VOICED_MODULATION_DB = 2.0

    /** Half width of the window over which the speech band modulation is measured. */
    const val MODULATION_HALF_WINDOW_MS = 100

    /** Speech band level above the floor that keeps extending the outer boundaries, in dB. */
    const val EXTEND_DB = 4.0

    /** Longest gap between speech frames that is still joined into one segment. */
    const val HANGOVER_MS = 200

    /** Longest extension of the first and last segment by [EXTEND_DB]. */
    const val EXTEND_MS = 300

    /** Minimum number of speech frames for a segment to be kept. */
    const val MIN_SEGMENT_FRAMES = 3

    /** Minimum total segment duration for a clip to count as containing speech. */
    const val MIN_SPEECH_MS = 600

    /** Padding added before the first speech frame. */
    const val PAD_START_MS = 250L

    /** Padding added after the last speech frame. */
    const val PAD_END_MS = 400L

    /** Percentile of the frame energies used as a band's noise floor. */
    private const val FLOOR_PERCENTILE = 0.2

    /** Absolute speech band level, in dBFS, below which a frame is never speech. */
    private const val ABSOLUTE_MIN_DB = -65.0

    /** Energy added before taking logarithms so that digital silence stays finite. */
    private const val ENERGY_EPSILON = 1e-10

    /**
     * Analyses mono [samples] in the range -1..1 recorded at [sampleRate] Hz.
     *
     * The bands are defined in hertz, so any rate of at least 10 kHz is supported; the thresholds
     * were tuned at 16 kHz.
     */
    fun detect(samples: FloatArray, sampleRate: Int): RadioSpeech {
        require(sampleRate > 0) { "sampleRate must be positive" }
        val durationMs = samples.size * 1000L / sampleRate
        val frameSize = sampleRate * FRAME_MS / 1000
        val frameCount = if (frameSize > 0) samples.size / frameSize else 0
        if (frameCount < MIN_SEGMENT_FRAMES) return noSpeech(durationMs)

        val speechBand = frameLevels(samples, frameSize, frameCount, Biquad.bandPass(300.0, 3400.0, sampleRate))
        val presenceBand = frameLevels(
            samples, frameSize, frameCount,
            Biquad.bandPass(2600.0, 4200.0, sampleRate), Biquad.bandPass(2600.0, 4200.0, sampleRate)
        )
        val midBand = frameLevels(
            samples, frameSize, frameCount,
            Biquad.bandPass(1000.0, 2300.0, sampleRate), Biquad.bandPass(1000.0, 2300.0, sampleRate)
        )

        val speechAbove = aboveFloor(speechBand)
        val presenceAbove = aboveFloor(presenceBand)
        val midAbove = aboveFloor(midBand)
        val modulation = localDeviation(speechBand, MODULATION_HALF_WINDOW_MS / FRAME_MS)

        val raw = BooleanArray(frameCount) { i ->
            speechBand[i] >= ABSOLUTE_MIN_DB &&
                speechAbove[i] >= SPEECH_BAND_DB &&
                (presenceAbove[i] >= PRESENCE_DB ||
                    (speechAbove[i] >= VOICED_SPEECH_DB && midAbove[i] >= VOICED_MID_DB &&
                        modulation[i] >= VOICED_MODULATION_DB))
        }

        val segments = segments(raw, HANGOVER_MS / FRAME_MS)
            .filter { (start, end) -> (start until end).count { raw[it] } >= MIN_SEGMENT_FRAMES }
            .toMutableList()
        if (segments.isEmpty()) return noSpeech(durationMs)

        val maxExtension = EXTEND_MS / FRAME_MS
        var first = segments.first().first
        val firstLimit = max(0, first - maxExtension)
        while (first > firstLimit && speechAbove[first - 1] >= EXTEND_DB) first--
        var last = segments.last().second
        val lastLimit = min(frameCount, last + maxExtension)
        while (last < lastLimit && speechAbove[last] >= EXTEND_DB) last++
        segments[0] = first to segments[0].second
        segments[segments.lastIndex] = segments.last().first to last

        val speechFrames = segments.sumOf { (start, end) -> end - start }
        if (speechFrames * FRAME_MS < MIN_SPEECH_MS) return noSpeech(durationMs)

        val startMs = max(0L, first.toLong() * FRAME_MS - PAD_START_MS)
        val endMs = min(durationMs, last.toLong() * FRAME_MS + PAD_END_MS)
        return RadioSpeech(
            hasSpeech = true,
            speechStartMs = startMs,
            speechEndMs = endMs,
            durationMs = durationMs,
            speechRatio = speechFrames.toFloat() / frameCount
        )
    }

    private fun noSpeech(durationMs: Long) = RadioSpeech(
        hasSpeech = false,
        speechStartMs = 0L,
        speechEndMs = durationMs,
        durationMs = durationMs,
        speechRatio = 0f
    )

    /** Filters [samples] through [filters] in series and returns each frame's mean power in dB. */
    private fun frameLevels(
        samples: FloatArray,
        frameSize: Int,
        frameCount: Int,
        vararg filters: Biquad
    ): DoubleArray {
        val levels = DoubleArray(frameCount)
        var index = 0
        for (frame in 0 until frameCount) {
            var energy = 0.0
            repeat(frameSize) {
                var value = samples[index++].toDouble()
                for (filter in filters) value = filter.process(value)
                energy += value * value
            }
            levels[frame] = 10.0 * log10(energy / frameSize + ENERGY_EPSILON)
        }
        return levels
    }

    /** Returns each level minus the [FLOOR_PERCENTILE] percentile of [levels]. */
    private fun aboveFloor(levels: DoubleArray): DoubleArray {
        val sorted = levels.sortedArray()
        val floor = sorted[min(sorted.lastIndex, (FLOOR_PERCENTILE * sorted.size).toInt())]
        return DoubleArray(levels.size) { levels[it] - floor }
    }

    /** Returns, for each frame, the standard deviation of [levels] within [halfWidth] frames. */
    private fun localDeviation(levels: DoubleArray, halfWidth: Int): DoubleArray =
        DoubleArray(levels.size) { i ->
            val from = max(0, i - halfWidth)
            val to = min(levels.lastIndex, i + halfWidth)
            val count = to - from + 1
            var mean = 0.0
            for (j in from..to) mean += levels[j]
            mean /= count
            var variance = 0.0
            for (j in from..to) variance += (levels[j] - mean) * (levels[j] - mean)
            sqrt(variance / count)
        }

    /**
     * Joins speech frames separated by at most [maxGap] non-speech frames and returns the
     * resulting segments as half-open frame ranges.
     */
    private fun segments(raw: BooleanArray, maxGap: Int): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        var start = -1
        var lastSpeech = -1
        for (i in raw.indices) {
            if (!raw[i]) continue
            if (start >= 0 && i - lastSpeech - 1 > maxGap) {
                result += start to lastSpeech + 1
                start = -1
            }
            if (start < 0) start = i
            lastSpeech = i
        }
        if (start >= 0) result += start to lastSpeech + 1
        return result
    }

    /** Second-order IIR section in direct form I with normalised coefficients. */
    internal class Biquad(
        private val b0: Double,
        private val b1: Double,
        private val b2: Double,
        private val a1: Double,
        private val a2: Double
    ) {
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }

        companion object {
            /** Band-pass section with 0 dB peak gain between [lowHz] and [highHz] (RBJ cookbook). */
            fun bandPass(lowHz: Double, highHz: Double, sampleRate: Int): Biquad {
                val centre = sqrt(lowHz * highHz)
                val q = centre / (highHz - lowHz)
                val w = 2.0 * PI * centre / sampleRate
                val alpha = sin(w) / (2.0 * q)
                val a0 = 1.0 + alpha
                return Biquad(alpha / a0, 0.0, -alpha / a0, -2.0 * cos(w) / a0, (1.0 - alpha) / a0)
            }

            /** Low-pass section at [cutoffHz] with quality factor [q] (RBJ cookbook). */
            fun lowPass(cutoffHz: Double, q: Double, sampleRate: Int): Biquad {
                val w = 2.0 * PI * cutoffHz / sampleRate
                val alpha = sin(w) / (2.0 * q)
                val cosW = cos(w)
                val a0 = 1.0 + alpha
                val b = (1.0 - cosW) / 2.0 / a0
                return Biquad(b, 2.0 * b, b, -2.0 * cosW / a0, (1.0 - alpha) / a0)
            }
        }
    }
}
