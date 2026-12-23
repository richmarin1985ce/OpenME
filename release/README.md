# Release identity and upgrade policy

One package: `org.openme.app`. The public certificate SHA-256 in identity.json is a release gate, not a private key. The maintainer's protected Windows signing folder holds the existing password-protected key and DPAPI-encrypted credential. Never recreate the key on another host, upload it to GitHub, or switch to an alternate package to ship an update. If the workstation/key is unavailable, produce an unsigned input and wait for signing rather than distributing a different app.

1. Increment Android versionCode and versionName in both the manifest and Gradle config.
2. Build with build-apk.sh; verify the unsigned aligned APK hash and source revision.
3. On the signing workstation, run `scripts/sign-release.ps1 -InputApk <aligned-apk> -ExpectedSha256 <verified-hash> -OutputName <unique-local-name.apk>`. The script checks the package, version, hash, alignment, and pinned certificate. It never creates a key.
4. Verify signature and actual APK SHA-256. Update release/identity.json with the published version, replace downloads/OpenME-latest-arm64.apk and checksum on main, and verify the public readback. Keep previous releases in Git history; no clone app packages.
5. On the A16, install an update over the existing release, open a saved chat and verify the previous model, agent profiles and messages. Do not uninstall or clear app data for an ordinary update.

Initial 0.3 signed baseline: `cb1af60366df742388bf1a11a43255c12fde70f21b3439bfa99d8ea7896241d8`. Early temporary certificates were incompatible; the one-time move from those old previews can't preserve app-private data automatically. Export needed conversations before removing an early preview. No new alternate package is built.
