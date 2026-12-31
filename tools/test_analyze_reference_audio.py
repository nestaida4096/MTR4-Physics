import math
import unittest
from analyze_reference_audio import FFT_SIZE, decode_pcm, spectral_features

class AudioAnalysisTests(unittest.TestCase):
    def test_decode_signed_16_bit_pcm(self):
        self.assertEqual(decode_pcm(bytes([0, 128, 255, 127]), 2), [-32768, 32767])
    def test_decode_signed_24_bit_pcm(self):
        self.assertEqual(decode_pcm(bytes([0, 0, 128, 255, 255, 127]), 3), [-8388608, 8388607])
    def test_fft_detects_known_tone(self):
        rate, frequency = 48000, 1500
        samples = [0.5*math.sin(2*math.pi*frequency*i/rate) for i in range(FFT_SIZE*3)]
        result = spectral_features(samples, rate)
        self.assertGreater(result["fft_windows"], 0)
        self.assertAlmostEqual(result["dominant_frequency_hz"], frequency, delta=rate/FFT_SIZE)
        self.assertGreater(result["band_power_percent"]["mid_1k_4k_hz"], 90.0)
    def test_short_audio_skips_fft(self):
        result = spectral_features([0.0]*128, 48000)
        self.assertEqual(result["fft_windows"], 0)
        self.assertIsNone(result["dominant_frequency_hz"])

if __name__ == "__main__":
    unittest.main()
