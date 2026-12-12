# Nuvio Modular

Community fork of [NuvioTV](https://github.com/NuvioMedia/NuvioTV) for Android TV. The GitHub **Full** build adds isolated JavaScript extensions, native TV controls, profile permissions, local catalogs and playback queues. This fork is experimental. The upstream releases linked further down do not include these changes.

### Try the extensions

In **Extensions → Marketplace → Add repository**, enter the [community index](https://raw.githubusercontent.com/simo255/nuvio-modular/main/reference-extensions/index.json).

```text
https://raw.githubusercontent.com/simo255/nuvio-modular/main/reference-extensions/index.json
```

Review each package's origin and permissions before installing. The six [examples](reference-extensions/) are unsigned. [Live TV setup](docs/IPTV.md) covers the optional private playlist import for debuggable builds.

### Build and develop

Use JDK 17, Android SDK 36 and the [Full build workflow](.github/workflows/modular-upstream-check.yml) for native prerequisites and local signing. For official account sign-in, set `NUVIO_SUPABASE_URL` and `NUVIO_SUPABASE_ANON_KEY` in ignored `local.dev.properties` using the public client configuration described in [local.example.properties](local.example.properties).

- For everyday TV use, run `./gradlew -PoptimizeForTv=true :app:assembleFullDebug`. This enables R8 optimization and resource shrinking and disables debugging, including ADB package and playlist imports.
- For development and ADB imports, run `./gradlew -Pdebuggable=true :app:assembleFullDebug`. Omit `-PoptimizeForTv` because it takes precedence.

Both builds use the same development package and account configuration. Keep the same signing key and use `adb install -r` to switch builds while retaining app data.

[SDK reference](docs/SDK_REFERENCE.md) · [Developer guide](docs/EXTENSION_DEVELOPMENT_GUIDE.md) · [Security](docs/SECURITY_MODEL.md) · [Tests](docs/TEST_REPORT.md) · [Limitations](docs/KNOWN_LIMITATIONS.md)

## Upstream NuvioTV

<div align="center">

  <img src="assets/brand/app_logo_wordmark.png" alt="Nuvio" width="300" />

  <p>
    A free, open-source media app for your phone, your desktop, and the TV you already own.
    <br />
    Bring your own sources. Nuvio turns them into a library with artwork, ratings, subtitles, and your place saved on every screen.
  </p>

  [Website](https://nuvio.tv) · [GitHub releases](https://github.com/NuvioMedia/NuvioTV/releases/latest) · [Support Nuvio](https://nuvio.tv/support)

</div>

## Get Nuvio TV

- [Android TV on Google Play](https://play.google.com/store/apps/details?id=com.nuvio.app)
- [Android TV APK](https://github.com/NuvioMedia/NuvioTV/releases/latest)

## Build from source

```bash
git clone https://github.com/NuvioMedia/NuvioTV.git
cd NuvioTV
./gradlew :app:assembleFullDebug
```

Nuvio TV is built with Kotlin, Jetpack Compose, TV Material 3, and Media3. Development requires Android Studio, a JDK, and the Android SDK.

## License

[GNU General Public License v3.0](./LICENSE)
