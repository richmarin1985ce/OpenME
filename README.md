# OpenME — Open Model Experimentation

OpenME is an independent, free open-source Android assistant for running local language models. No account, subscription, paid API, or hosted inference is required. The initial target is an ARM64 Galaxy A16-class device. **This is a development preview, not a finished agent framework.**

## Download

[OpenME 0.1 preview — ARM64 APK](downloads/OpenME-0.1.0-preview-arm64.apk) · [SHA-256](downloads/OpenME-0.1.0-preview-arm64.apk.sha256)

Newer build artifacts are available from [Android debug APK workflow runs](https://github.com/richmarin1985ce/OpenME/actions/workflows/android.yml?query=branch%3Amain) after successful compilation (GitHub sign-in may be required). The root project keeps the original agent-sidebar scaffold while the functional native chat activity is the launcher.

## What works in this preview

- Offline text chat through a native, pinned llama.cpp CPU engine; no model weights are bundled.
- Live public Hugging Face model catalog, not a hard-coded catalog. Search compact model names, a publisher such as `author:LiquidAI`, or an exact `owner/repo`. Repository updates are not necessarily model release dates or quality scores.
- Download a single public compatible GGUF, pinned to its model repository revision and verified against its size and SHA-256. Import a single existing GGUF from local storage. The first preview limits model files to 1.8 GB; actual RAM requirements exceed file size.
- Local private chat history, text attachments, copy and user-selected Save chat.
- Low-memory settings and a stop button. The default is a 1,024-token context, 192 output tokens and 3 CPU threads.

## Getting started

Install the preview from a source you trust. Under **Models**, try LiquidAI LFM2.5 350M Q4_K_M first for lower memory use (about 229 MB). For a more recent chat model, LFM3 1.7B Q4_K_M is about 1.10 GB and has been validated on the development host; the preview uses fast answer mode for its known chat template. On a 4 GB device, the smaller model is the safer first test. Download via Wi-Fi, then switch to airplane mode to test local chat.

The source is not a clone or fork of another app. The upstream native engine is used under MIT; its license is in `app/src/main/assets/LLAMA_CPP_LICENSE.txt`. Individual model terms are separate and should be checked using the corresponding publisher's model card.

## Development

The existing Gradle module is retained. For the reproducible command-line APK build, configure JDK 21, SDK platform 35, build-tools 35.0.0, NDK 27.3.13750724, and CMake 3.22.1/Ninja, then run:

```bash
./build-apk.sh
```

The script fetches only the pinned llama.cpp dependency if absent, builds native and Java code, aligns and signs a private preview version. See `LLAMA_CPP_REVISION`. It accepts JAVA_HOME and ANDROID_HOME, and optional explicit ANDROID_NDK_HOME, ANDROID_BUILD_TOOLS, CMAKE_BIN, NINJA_BIN. Preview keys and model weights are not included in Git. A differently signed build cannot update an existing installation without an uninstall.

To use Gradle, first fetch the same dependency into `vendor/llama.cpp` at the exact pinned revision, then use `gradle :app:assembleDebug`. The command-line build is the verified packaging route for this milestone.

## Roadmap

- Verify the preview on a real Galaxy A16, including cold start, RAM, generation speed, and offline use.
- Train and evaluate a compact, replaceable **OpenME Core** controller; provide a local model download, no hidden paid fallback.
- Integrate the existing agent sidebar, structured permission-checked tool actions, bounded local agents, and user-configured endpoint options.
- Add better dynamic model architecture and license filters and first-class device benchmarks.

See [Architecture](docs/ARCHITECTURE.md) and [Validation](docs/VALIDATION.md). The controller and autonomous agent actions are **not** included in this first build.
