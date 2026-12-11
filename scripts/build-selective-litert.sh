#!/usr/bin/env bash
set -euo pipefail

# For the read-only GitHub CI spike; never make the ordinary build depend on this output.
repo=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
ref=4352e261d3f1b3cda00345db5dbd75859d3bf0d3 # Google AI Edge LiteRT v2.3.0
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
bazel_url=https://releases.bazel.build/7.7.0/release/bazel-7.7.0-linux-x86_64
curl --fail --location --silent --show-error "$bazel_url" --output "$work/bazel"
printf 'fe7e799cbc9140f986b063e06800a3d4c790525075c877d00a7112669824acbf  %s\n' "$work/bazel" | sha256sum --check
chmod +x "$work/bazel"
git init --quiet "$work/source"
git -C "$work/source" fetch --depth=1 https://github.com/google-ai-edge/LiteRT.git "$ref"
git -C "$work/source" checkout --quiet --detach FETCH_HEAD
test "$(git -C "$work/source" rev-parse HEAD)" = "$ref"

export ANDROID_SDK_HOME="${ANDROID_HOME:?}"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
export ANDROID_BAZEL_SDK_API_LEVEL=35
export ANDROID_BAZEL_SDK_BUILD_TOOLS_VERSION=35.0.1
cd "$work/source"
mkdir -p blink_selective
model_dir="$repo/feature/launcher/src/main/assets/command_nlu"
model=$(jq -er '.beta_policy.model' "$model_dir/config.json")
[[ "$model" =~ ^command-v[0-9]+\.tflite$ ]]
cp "$model_dir/$model" blink_selective/command.tflite
cat > blink_selective/BUILD <<'STAR'
load("//tflite:build_def.bzl", "tflite_custom_android_library")

tflite_custom_android_library(
    name = "blink_voice",
    models = ["command.tflite"],
    include_nnapi_delegate = False,
    include_xnnpack_delegate = True,
)
STAR
for pair in android_arm64:arm64-v8a android_arm:armeabi-v7a android_x86_64:x86_64; do
  config=${pair%%:*}
  abi=${pair#*:}
  "$work/bazel" build -c opt --config="$config" \
    --incompatible_enable_cc_toolchain_resolution --incompatible_enable_android_toolchain_resolution \
    --fat_apk_cpu="$abi" --cxxopt=--std=c++17 --repo_env=HERMETIC_PYTHON_VERSION=3.11 \
    --define=android_dexmerger_tool=d8_dexmerger --define=android_incremental_dexing_tool=d8_dexbuilder \
    //blink_selective:blink_voice_aar
  cp bazel-bin/blink_selective/blink_voice_aar.aar "$work/$abi.aar"
done
artifact="$repo/build/litert-spike/com/blink/experimental/litert-voice/2.3.0-spike"
mkdir -p "$artifact"
python3 "$repo/scripts/combine-selective-aar.py" "$work" "$artifact/litert-voice-2.3.0-spike.aar"
cat > "$artifact/litert-voice-2.3.0-spike.pom" <<'XML'
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.blink.experimental</groupId>
  <artifactId>litert-voice</artifactId>
  <version>2.3.0-spike</version>
  <packaging>aar</packaging>
</project>
XML
