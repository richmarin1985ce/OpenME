# Validation notes — OpenME 0.1 preview

## Predecessor implementation
The same native JNI and Java catalog implementation was tested before renaming and integrating into OpenME:
- Host-side real LFM2.5 350M Q4_K_M (229312224 bytes) and LFM3 1.7B Q4_K_M (1099627808 bytes): greeting, multi-turn context and cancellation passed on Linux x86-64.
- Live Java model search, current model metadata, private import, invalid-header rejection and cancelled-copy cleanup passed.
- Actual Java download of LFM2.5 350M verified size and publisher SHA-256 `7e6f72643caafc9a68256686638c4d7916f2cec76d1df478d4c3ddcd95a6aed4`.
- The new OpenME package uses the same inference/catalog implementation, with package and namespace changes. Real phone acceptance is still pending.

Host tests are in `tests/`. To run native host smoke, configure CMake from `app/src/main/cpp` and set JAVA_HOME; compile NativeEngine.java and HostSmoke.java with javac, and run the Java test with the host JNI library and a compatible publisher model. CatalogSmoke and DownloadSmoke are JVM tests using org.json. Do not commit downloaded weights.

## OpenME-branded APK (December 23, 2026)
- Independently rebuilt under namespace/package `org.openme.app`, version `0.1.0-preview`, launcher `org.openme.app.OpenMEActivity`.
- AArch64 native bridge exports all four expected JNI entry points. APK signing and 16 KiB zip alignment checks passed. Size: 2,843,299 bytes.
- SHA-256: `5206a7333d85e371d619e82623e5a3073f061bbbb757dc2a810e3e69a3f3d2c3`.
- The physical A16 has not been tested. The APK is a separate package from the earlier Local Chat private prototype; prior app data is not automatically migrated. OpenME Core remains a future milestone.

## OpenME 0.2 Teams — December 23, 2026
- Host Java TeamSmoke: true dispatch overlap, thread budget, 4 GB or low available RAM serial fallback, ordered relay, synthesis aggregation, incomplete reasoning exclusion and cancellation passed.
- Host Java ChatStoreSmoke: separate saved conversations, reopening, interruption recovery, agent notes, profile settings and replacing only one conversation passed.
- Host JNI NativeTeamSmoke: exact LFM2.5 350M Q4_K_M and LFM3 1.7B Q4_K_M ran in separate engine instances with overlapping dispatch; both actually returned 4 for the arithmetic fixture. Their real responses were passed to the selected LFM3 coordinator, which returned 4. Stopping one native context did not cancel another.
- Compiled main 0.2 ARM64 APK and side-by-side `org.openme.teams.preview` variant. Both signed and verified with the new preview certificate. Side-by-side install uses a separate app ID and preserves the older installation; it cannot read the other app's private models/chats. No real Galaxy A16 installation or UI/performance claim.
- Stable signing is pending; don't uninstall the earlier preview to test this build.

## OpenME 0.3 Responsive — December 23, 2026
- Code inspection identified synchronous chat JSON serialization, fsync, and preference commits on the UI thread during Send and streamed output. This is a genuine responsiveness defect but not a confirmed diagnosis of the particular phone's freeze (no device log was available).
- ChatSaveQueueSmoke deliberately blocks the storage worker: submission remains responsive, ordered snapshots do not mutate, the final write and separate chats are preserved, and disk errors propagate to the caller.
- ChatStoreSmoke and TeamSmoke pass. ResponsiveInferenceSmoke used the pinned real LFM2.5 350M and LFM3 1.7B Q4_K_M GGUF weights; both returned 4, delivered load/prepare/prompt/generation phases and at least one streamed update, and stopped during generation on command. The Linux x86-64 host elapsed times for the short arithmetic prompt were about 0.33 s and 1.71 s respectively; these are not A16 speed estimates.
- Reduced native prompt microbatch to 32 tokens, throttled stream callbacks to at most about four per second, and added an elapsed-time heartbeat. Responsive install starts at 512 context, 96 output tokens, two CPU threads; existing settings remain user-configurable.
- ARM64 preview APK and distinct responsive package were compiled, signed and checked for 16 KiB alignment. Buttons retain their text sizes, with more spacing and smaller bounds. No physical Galaxy A16 test, device-specific memory measurement or rendering screenshot is available. Use the separate preview to protect earlier private data; models are not bundled.

## OpenME 0.3 persistent release signing
- Canonical package is `org.openme.app`, versionCode 3, versionName 0.3.0-preview. The protected maintainer workstation signed the same tested 0.3 APK using a persistent RSA-3072 release key; password encrypted for the Windows account. No signing secret in Git. The independent second signing run produced the same SHA-256 and pinned certificate. All six non-signature APK entries are byte-identical to the tested source APK, and signature verification (v2/v3) plus 16 KiB alignment passed. This establishes compatible signing identity and package metadata, not a physical Android install test.
- Going forward, all public builds must use the pinned certificate in release/identity.json and increasing version codes. The CI workflow produces aligned unsigned inputs, the signing helper fails if the key or certificate differs, and the one canonical APK is the only supported download. ChatStore and existing private application files stay in the same app sandbox under normal Android in-place upgrades. Temporary preview packages are retired; old certificates cannot be bridged retroactively.
