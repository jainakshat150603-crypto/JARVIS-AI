Copy the downloaded `hey_jarvis.onnx` file into this directory.

The model expects mono PCM audio features shaped `[batch, 16, 96]` and returns
a single wake-word score. Keep inference on-device; never put Groq or Sarvam
keys in the APK. The Android wake-word service should start recording only
after the score crosses a calibrated threshold.
