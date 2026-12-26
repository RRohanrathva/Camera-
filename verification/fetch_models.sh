#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
assets=app/src/main/assets
mkdir -p "$assets"
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT

fetch_camera_model() {
  local filename="$1" digest="$2" url="$3"
  if [[ -f "$assets/$filename" ]] && printf '%s  %s\n' "$digest" "$assets/$filename" | sha256sum --check --status; then
    printf 'Verified %s\n' "$filename"
    return
  fi
  curl -fLsS --retry 3 --max-time 300 --proto '=https' --proto-redir '=https' "$url" -o "$temp/$filename"
  printf '%s  %s\n' "$digest" "$temp/$filename" | sha256sum --check
  mv "$temp/$filename" "$assets/$filename"
}

fetch_camera_model face_landmarker.task 64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task
fetch_camera_model selfie.tflite 191ac9529ae506ee0beefa6b2c945a172dab9d07d1e802a290a4e4038226658b https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_segmenter/float16/1/selfie_segmenter.tflite
fetch_camera_model depth.tflite 93d871071edff1218973ce25ee27ce95ccd20450c70a55e1b89efa3f5a772cdd https://github.com/isl-org/MiDaS/releases/download/v2_1/model_opt.tflite
fetch_camera_model portrait.tflite c6748b1253a99067ef71f7e26ca71096cd449baefa8f101900ea23016507e0e0 https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/1/selfie_multiclass_256x256.tflite
