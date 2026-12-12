# Implementation checklist

- [x] Clone upstream into a clean checkout and identify all three audit revisions.
- [x] Inspect Android build, lifecycle, plugins, navigation, storage, profiles and playback.
- [x] Record the capability matrix, architecture and upstream integration constraints.
- [x] Assemble the unchanged GitHub Full APK at the audited upstream revision. Use SDK 36 and NDK 29.0.14206865.
- [x] Implement manifests, verified downloads, registry, grants and profile isolation.
- [x] Implement the isolated runtime and permission-scoped capability dispatch.
- [x] Wire TV navigation, manager, community marketplace, native screens, home shortcuts and the scoped media path.
- [x] Implement all six reference packages and exercise them in the SDK bridge test harness.
- [x] Add the starter template, manifest schema, TypeScript declarations, package and index tools and debug import.
- [x] Build GitHub Full debug and its instrumentation APK. Measure startup and memory on the dedicated Google TV emulator.
- [x] Run Android isolation and lifecycle tests. Install a new independent local package after the build, check D-pad interaction, persistence, multiple packages, an update and HLS playback.
- [x] Implement SDK 1.1 local catalog publication, search integration and dynamic Home favorites. Export the six packages for offline installation.
- [x] Add generic private media pages and filtered playback queues. Implement Live TV import, groups, search, guide and channel switching with a local M3U/Xtream converter.
- [ ] Test the Xtream export against a user-authorized provider. No real account was supplied.
- [ ] Remote installation deferred by user request. Keep all packages, builds and commits local.
- [ ] Extend the host contribution and multimedia API surface listed in the known limitations. Those capabilities remain release acceptance gaps.

See the audit and architecture documents for design decisions and the test report for measured results.
