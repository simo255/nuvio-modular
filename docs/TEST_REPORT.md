# Test report

## SDK 1.2 and Live TV 1.2.1

Full debug universal APK SHA-256 `4F285B7EBCA4FA34AC1E98FE67E7AE586845460EF95D619BB52CD837973D2D0A`. Only the GitHub Full variant was built. The x86_64 APK ran on the same Google TV API 36 emulator.

- 8 JVM contract tests, 8 Node tests, 5 Python importer tests and 6 Android extension tests passed. The importer capped a 5,001-entry synthetic playlist at 5,000. This was a desktop parsing test, not a TV performance measurement.
- The Android tests verified encrypted storage, reopening, profile separation, stale access rejection and removal. The private library contract test confirmed the response excludes source locations.
- Updated Live TV from 1.1.1 to 1.2.0 and approved an imported two-channel M3U with synthetic XMLTV entries. Checked current and next programs, the Radio group filter, filter reset, adding a favorite and HLS video. Channel Up switched to the Apple AAC test stream and Channel Down resumed video. Audio output was disabled on the emulator.
- Updated the extension to 1.2.1 without rebuilding the APK. The favorites filter retained the selected channel and its guide.
- Xtream URL generation was tested locally with synthetic credentials. No real subscription or physical TV was used. Provider availability, refresh longevity, and large-library performance on hardware remain unverified.

## SDK 1.1 local validation

GitHub Full debug assembled successfully. The universal APK is 266,983,027 bytes with SHA-256 `41057D69D81D7A1E6D1410304D6132D2DA9359AAECACEE16752913949E9445EE`. The x86_64 APK ran on the dedicated Google TV API 36 emulator. All 7 engine tests, 7 Node tests and 5 Android extension tests passed without skips. Coverage includes catalog consent, duplicate and invalid destinations, local publication, profile separation, revocation and IPTV favorite changes. The local export contains six standalone packages and a Windows ADB staging helper.

Installed IPTV 1.1.0 and updated to 1.1.1 via ADB staging and on-TV approval without rebuilding the app. On the initial package, moving down entered the input field and the TV keyboard interfered with navigation. The emulator needed a reboot. The updated package puts the filter after the channel controls. Using D-pad controls, marked Apple Bip Bop as a favorite, found it on Modern Home and opened its channel screen. Global search for “Bip Bop test” returned the same channel. Down and Select opened it and explicit Play started HLS video with subtitles. Classic Home, physical TV, remote updates and arbitrary playlists were not exercised.

## SDK 1.0 baseline

| Verification | Observed result |
| --- | --- |
| Official GitHub Full baseline | `:app:assembleFullDebug` succeeded on the unchanged upstream commit `71c1aa49589f2c14f9c7b6471cae54a32d7306dd`, using a local debug signer. |
| Manifest, version, grants, signing, URL and DNS policy, UI contracts | 6 JVM tests passed. |
| SDK bridge, reference extensions and signing tools | 7 Node tests passed. The bridge harness uses the app's JS bootstrap and fixture capability replies. The packaging test verifies signing, local export and rejection of changed manifest and script bytes. |
| Manifest hashes and developer tools | Verified all six reference packages, generated a marketplace index with two packages and exported a debug package. |
| GitHub Full debug | Built universal, arm64-v8a, armeabi-v7a, x86 and x86_64 APKs and the Android test APK using a local debug signer and `-Pdebuggable=true`. Installed x86_64 on Google TV API 36. |
| Android instrumentation | 4 passed, 0 skipped in `com.nuvio.tv.extensions`. WebView 143.0.7499.24 initially exposed the provider's android global. After masking that namespace before package execution the unchanged isolation test passed. Other tests verified timeout recovery, profile grants, updates, rollback, safe mode, deletion and a script action persisted via the bridge. Two existing Trakt test call sites needed an `onSync` callback to compile. The entire upstream test suite was not run. |
| Independent local installation | Created Cinema Choice 1.0.0 in a separate directory after building the final APK. Packed and verified it with the CLI. Staged through ADB, approved storage in the manager, revoked and re-enabled it, then changed Undecided to Comedy using the D-pad. After force-stop and cold launch, the sidebar entry restored Comedy. Verified simultaneous enabled entries with Music and Radio. |
| Media and update | Stream Manager played Apple's adaptive HLS sample with video and subtitles. Pause and Back worked. Media3 reported playing the AAC rendition. Wikimedia returned HTTP 403 for the Bach Ogg stream despite a successful desktop header probe. Updated Music and Radio from 1.0.0 to 1.1.0 without rebuilding, reviewed the added Apple origin, confirmed disabled status was preserved and re-enabled it. The new AAC action reached playing state. Emulator audio output was disabled, so sound quality was not assessed. |
| Independent remote installation | Pending. No package was published or pushed. |

Universal APK SHA-256 for the tested build: `1AB676A138B1BDD5EAFACAF0A1F505DFFD495093DB981D3D5DCE90D67F11E59D`. Debug signatures and build outputs can vary between machines. No physical TV was attached.
