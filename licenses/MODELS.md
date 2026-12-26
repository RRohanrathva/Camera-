# Model inventory

- [MediaPipe Face Landmarker](https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task) from Google, float16 version 1. Used locally for face landmarks. SHA-256 `64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff`.
- [MediaPipe Selfie Segmenter](https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_segmenter/float16/1/selfie_segmenter.tflite) from Google, float16 version 1. Used for on-device person masks. SHA-256 `191ac9529ae506ee0beefa6b2c945a172dab9d07d1e802a290a4e4038226658b`.
- [MiDaS v2.1 small](https://github.com/isl-org/MiDaS/releases/download/v2_1/model_opt.tflite) from Intel ISL. The original file is included as depth.tflite. SHA-256 `93d871071edff1218973ce25ee27ce95ccd20450c70a55e1b89efa3f5a772cdd`. See MiDaS.txt.

The MediaPipe project is available at [google-ai-edge/mediapipe](https://github.com/google-ai-edge/mediapipe). Apache 2.0 license text is included. The original Android libraries are resolved through Gradle. This project contains no OPPO or Google Camera vendor binaries.

- [MediaPipe Selfie Multiclass](https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/1/selfie_multiclass_256x256.tflite) from Google, float32 version 1. On-device foreground, hair and facial skin maps. SHA-256 `c6748b1253a99067ef71f7e26ca71096cd449baefa8f101900ea23016507e0e0`.
