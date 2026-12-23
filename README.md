# OpenME — Open Model Experimentation

Independent, free open-source Android assistant for running local models without requiring an account, subscription, API provider, or hosted inference. Initial target: ARM64 Android phones such as the Galaxy A16. **Development preview, not a finished autonomous agent framework.**

## Download OpenME 0.3 — one app, upgradeable signing

- [Download the current OpenME APK](downloads/OpenME-latest-arm64.apk) · [SHA-256](downloads/OpenME-latest-arm64.apk.sha256)

The supported install has application ID `org.openme.app`, with a persistent release signing certificate. Future versions increment Android's version code and use that same signing identity so Android performs in-place upgrades and retains private conversations, local models, agents and preferences. All chats continue to auto-save. Do not uninstall when updating.

Early experimental APKs used temporary signing certificates and sometimes separate package names. Android cannot upgrade those across signing identities. If you installed an early preview, export any needed chat text before the one-time removal of the old preview; then install the canonical APK. Earlier downloads remain in repository history only. No new side-by-side apps are supported.

The responsive preview moves chat file synchronization off the main thread, shows loading/prompt/generation stages and elapsed time, reduces native prompt batch size and throttles rendering updates. Galaxy A16 starting settings are 512 context, 96 output tokens and two CPU threads. Start in Solo with the 350M model, then increase settings/try larger models after checking device responsiveness.

## How to use

1. Install the preview from a trusted source. **Models** manages downloaded and imported single-file GGUF weights. The selected model is your solo assistant or team coordinator; weights are loaded on demand rather than kept resident unnecessarily.
2. **Agents** → Add agent. Choose a downloaded model, name, and responsibility (e.g., researcher, reviewer, writer). Enable up to four active agents; keep other profiles paused. Models and profiles are saved separately.
3. Choose a conversation mode:
   - **Solo:** the selected model answers by itself.
   - **Consult:** agents receive their assigned responsibilities; two run concurrently on hardware with sufficient available RAM and otherwise run serially. The selected model receives their findings and synthesizes one final answer. Tap **Show agent handoffs** to inspect their contributions.
   - **Relay:** each successive configured agent receives the previous completed response and the original request. The selected model synthesizes the resulting findings.
4. **Chats** opens previously saved conversations or starts a new one. All conversations save automatically to separate private files, including user requests and partial responses; no manual Save button. **Export** is only for an explicit text file copy.
5. **Settings** controls context, maximum response tokens, CPU threads, and fast-answer mode for LFM3. Responsive preview A16 defaults are 512 context / 96 response tokens / 2 CPU threads. An ordinary 4 GB phone uses serial handoffs rather than trying to hold multiple large models. Parallel execution is limited to two native contexts and requires enough available RAM. Memory estimates are approximate.

## Models

Live public Hugging Face discovery supports compact-model searches, `author:LiquidAI`, or an exact model repository. Repository updates are not necessarily training/release dates or quality scores. Individual model terms are available on the publisher card. Downloads use pinned repository revisions and verify file size, SHA-256 and GGUF magic. Import your own compatible single GGUF. Limit: 1.8 GB per model; actual RAM requirements exceed weight file size.

For Galaxy A16, test LiquidAI LFM2.5 350M Q4_K_M first (about 229 MB) or the newer LFM3 1.7B Q4_K_M (~1.10 GB). Team sessions with distinct agents can use the same model or different downloaded models. No model weights are bundled. An incomplete reasoning-only response is excluded from team synthesis and reported separately.

## Development

Original Android interface backed by MIT-licensed llama.cpp, pinned in `LLAMA_CPP_REVISION`; the third-party license is in `app/src/main/assets/LLAMA_CPP_LICENSE.txt`. The project is independent of other products. Source license is MIT.

Configure JDK 21, SDK platform 35, build-tools 35.0.0, NDK 27.3.13750724, CMake 3.22.1/Ninja:

```bash
./build-apk.sh  # aligned unsigned release input; not directly installable
```

The build script fetches only the pinned llama.cpp library if absent; it produces one aligned unsigned APK. CI uploads unsigned release inputs, not installable builds signed with temporary keys. The maintainer signs and verifies release APKs on the protected signing workstation using `scripts/sign-release.ps1` and `release/identity.json`, then updates the single canonical download and checksum. Increment `versionCode` and `versionName` in both AndroidManifest.xml and the Gradle module for each release; never rotate keys or change the application ID to work around mismatches. The Gradle module also retains the original Kotlin agent-sidebar scaffold. Signing keys/passwords and model weights must never be committed.

## Validation and next work

- Two distinct native model instances tested concurrently on the development host; actual worker findings reached the synthesis model.
- RAM fallback, relay, independent native cancellation, multi-chat persistence, interruption recovery, agent profile persistence and reasoning-incomplete rejection covered by tests.
- ARM64 APKs compiled and signature-verified; Android UI/device execution and A16 performance remain unverified.
- A small independently trained replaceable **OpenME Core** controller, model-generated planning and permission-bounded tool execution remain separate milestones. Team handoffs in 0.2 are role-based, user-configured text coordination, not unrestricted automation.

[Architecture](docs/ARCHITECTURE.md) · [Validation](docs/VALIDATION.md)
