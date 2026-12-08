package luzzr.muse.data.lyrics

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class VocalDspTest {

    @Test
    fun `extractEnvelopeFromPcm distinguishes vocal-band sine from silence`() {
        val sampleRate = 16_000
        val totalSamples = sampleRate * 2 // 2 seconds mono
        val pcm = ShortArray(totalSamples) { idx ->
            if (idx in (sampleRate / 2) until (sampleRate * 3 / 2)) {
                // 1kHz vocal-band tone in [0.5s, 1.5s]
                (sin(2.0 * PI * 1000.0 * idx / sampleRate) * 20_000).toInt().toShort()
            } else {
                0
            }
        }

        val envelope = VocalDsp.extractEnvelopeFromPcm(pcm, sampleRate, channelCount = 1)

        assertTrue("Expected ~100 frames for 2s at 20ms", envelope.energies.size in 98..102)
        assertTrue("Leading silence should be near zero", envelope.energyAt(200L) < 0.05f)
        assertTrue("Mid vocal tone should be high energy", envelope.energyAt(1_000L) > 0.8f)
        assertTrue("Trailing silence should drop low", envelope.energyAt(1_800L) < 0.05f)
    }

    @Test
    fun `stereo side suppression attenuates hard-panned accompaniment relative to center vocal`() {
        val sampleRate = 16_000
        val frames = sampleRate // 1 second stereo
        val pcm = ShortArray(frames * 2)
        for (i in 0 until frames) {
            val tone = (sin(2.0 * PI * 800.0 * i / sampleRate) * 20_000).toInt().toShort()
            if (i < frames / 2) {
                // First 0.5s: hard-panned left only (side energy)
                pcm[i * 2] = tone
                pcm[i * 2 + 1] = 0
            } else {
                // Second 0.5s: centered vocal (L == R)
                pcm[i * 2] = tone
                pcm[i * 2 + 1] = tone
            }
        }

        val envelope = VocalDsp.extractEnvelopeFromPcm(pcm, sampleRate, channelCount = 2)

        val pannedEnergy = envelope.energyAt(250L)
        val centerEnergy = envelope.energyAt(750L)
        assertTrue(
            "Center vocal ($centerEnergy) should exceed hard-panned accompaniment ($pannedEnergy)",
            centerEnergy > pannedEnergy * 1.5f
        )
    }
}
