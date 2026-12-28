Copy the downloaded `hey_jarvis.onnx` file into this directory.

The model expects mono PCM audio features shaped `[batch, 16, 96]` and returns
a single wake-word score. Keep inference on-device; never put Groq or Sarvam
keys in the APK. The current voice service recognizes the wake phrase with Android SpeechRecognizer. The ONNX model is not used by the active service until its training-time feature extraction for `[1, 16, 96]` is available and validated on-device. The tensor shape alone is not enough to infer that preprocessing.
