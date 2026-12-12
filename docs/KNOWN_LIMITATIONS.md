# Known limitations

- Release validation targets the GitHub Full build. Extension execution also requires an API 26+ TV with compatible JavaScript sandbox features.
- The first renderer supports a bounded set of Compose controls. Images, video surfaces in arbitrary trees, third-party overlays, form dialogs, slider controls and cross-screen reactive streams remain outside the current SDK.
- Both TV layouts support an attributed horizontal row. Global search matches locally published titles after first activation. Remote query providers, artwork, background refresh, context/settings actions, main stream filtering and player overlays remain unavailable.
- Playback uses the bundled Media3 engine and the app's media-source factory via a foreground extension screen. Native Nuvio timeline, watch history, MPV fallback, DRM, background sessions and player overlay integration are unavailable in this path.
- No API exposes background tasks, shared libraries, history, metadata providers, host-wide themes or native integrations such as VPN. State and lifecycle hooks cover the foreground screen session. Origin redirects and local LAN sources are unavailable.
- The public packages are prepared for independent distribution. There is no published example repository, curated server, or central publisher enrollment in this checkout.
- The IPTV sample parses a bounded M3U and XMLTV fixture. Full playlist ingestion, recurring EPG sync, downloads and recording require additional APIs. The stream manager sorts its own sources. The music sample's Wikimedia source returned HTTP 403 on the emulator. The alternative Apple AAC test stream reached playing state.
- Development packages require a debug build with a document picker or ADB staging in a debuggable build. The Google TV API 36 image resolved document selection to a system stub. Re-import after increasing the version. Hot reload and runtime inspection beyond the local diagnostics are unavailable.
- The TV keyboard can intercept directional input on extension text fields. IPTV 1.1.1 places the filter after the channel controls. In Modern Home the host hero can retain the preceding catalog artwork when a text-only extension link is focused.
- See the test and performance reports for validation gaps. A device-level test must confirm complete TV focus and playback behavior.
