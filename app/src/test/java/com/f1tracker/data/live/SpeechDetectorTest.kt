package com.f1tracker.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SpeechDetectorTest {

    private val rate = 16_000

    /** Gaussian noise with a low-frequency engine-like hum, standing in for engine noise. */
    private fun engineNoise(seconds: Double, seed: Long = 7L): FloatArray {
        val random = Random(seed)
        val size = (seconds * rate).toInt()
        return FloatArray(size) { i ->
            val t = i.toDouble() / rate
            (0.01 * random.nextGaussian() + 0.02 * sin(2 * PI * 180 * t) + 0.01 * sin(2 * PI * 540 * t)).toFloat()
        }
    }

    /**
     * Adds a voiced, syllable-modulated harmonic signal between [startS] and [endS]: harmonics of
     * 150 Hz up to 4.2 kHz with a raised-cosine envelope at 4 Hz.
     */
    private fun addSpeechLike(samples: FloatArray, startS: Double, endS: Double) {
        val from = (startS * rate).toInt()
        val to = (endS * rate).toInt()
        for (i in from until to) {
            val t = (i - from).toDouble() / rate
            val envelope = 0.5 * (1 - cos(2 * PI * 4.0 * t))
            var value = 0.0
            var harmonic = 150.0
            while (harmonic <= 4200.0) {
                value += 0.02 * sin(2 * PI * harmonic * t)
                harmonic += 150.0
            }
            samples[i] += (envelope * value).toFloat()
        }
    }

    @Test
    fun steadyNoiseHasNoSpeech() {
        val result = SpeechDetector.detect(engineNoise(8.0), rate)
        assertFalse(result.hasSpeech)
        assertEquals(8_000L, result.durationMs)
        assertEquals(0L, result.speechStartMs)
        assertEquals(8_000L, result.speechEndMs)
        assertEquals(0f, result.speechRatio)
    }

    @Test
    fun steadyToneOverNoiseHasNoSpeech() {
        val samples = engineNoise(4.0)
        for (i in (1.2 * rate).toInt() until (3.2 * rate).toInt()) {
            samples[i] += (0.1 * sin(2 * PI * 450 * i / rate)).toFloat()
        }
        assertFalse(SpeechDetector.detect(samples, rate).hasSpeech)
    }

    @Test
    fun silenceHasNoSpeech() {
        assertFalse(SpeechDetector.detect(FloatArray(rate * 3), rate).hasSpeech)
    }

    @Test
    fun shortInputHasNoSpeech() {
        assertFalse(SpeechDetector.detect(FloatArray(100), rate).hasSpeech)
    }

    @Test
    fun modulatedHarmonicsOverNoiseAreSpeechWithBounds() {
        val samples = engineNoise(8.0)
        addSpeechLike(samples, 3.0, 5.0)
        val result = SpeechDetector.detect(samples, rate)
        assertTrue(result.hasSpeech)
        // Speech starts at 3.0 s and ends at 5.0 s; the result is padded by 250 ms and 400 ms.
        assertTrue("start ${result.speechStartMs}", result.speechStartMs in 2_550L..2_900L)
        assertTrue("end ${result.speechEndMs}", result.speechEndMs in 5_150L..5_600L)
        assertTrue("ratio ${result.speechRatio}", result.speechRatio in 0.2f..0.3f)
    }

    @Test
    fun boundsAreClampedToTheClip() {
        val samples = engineNoise(3.0)
        addSpeechLike(samples, 0.0, 3.0)
        val result = SpeechDetector.detect(samples, rate)
        assertTrue(result.hasSpeech)
        assertEquals(0L, result.speechStartMs)
        assertEquals(3_000L, result.speechEndMs)
    }

    @Test
    fun resamplingKeepsDurationAndDetection() {
        val rate48k = 48_000
        val random = Random(3L)
        val samples = FloatArray(rate48k * 6) { (0.01 * random.nextGaussian()).toFloat() }
        val from = 2 * rate48k
        for (i in from until 4 * rate48k) {
            val t = (i - from).toDouble() / rate48k
            var value = 0.0
            var harmonic = 150.0
            while (harmonic <= 4200.0) {
                value += 0.02 * sin(2 * PI * harmonic * t)
                harmonic += 150.0
            }
            samples[i] += (0.5 * (1 - cos(2 * PI * 4.0 * t)) * value).toFloat()
        }
        val (resampled, resampledRate) = TeamRadioAnalyzer.resampleTo16k(samples, rate48k)
        assertEquals(16_000, resampledRate)
        assertEquals(rate * 6, resampled.size)
        val result = SpeechDetector.detect(resampled, resampledRate)
        assertTrue(result.hasSpeech)
        assertTrue("start ${result.speechStartMs}", result.speechStartMs in 1_550L..1_900L)
        assertTrue("end ${result.speechEndMs}", result.speechEndMs in 4_150L..4_600L)
    }
}
