# Extension platform architecture

Keep package contracts, validation and request policies in `extension-engine/`. The Android adapter owns disk state, the sandbox session, consent and the Compose UI. The public SDK includes JSON Schema and TypeScript declarations. Host integrations translate data-only capability calls and contributions at existing Nuvio entry points.

The extension screen receives only its own profile-scoped state and public metadata. Every host operation checks the active profile, installed revision and grants at its boundary. Scripts run on demand in a WebView-provider JavaScript sandbox. An unsupported provider leaves extension execution unavailable. The Android bridge caps execution time, result size, queued requests, storage writes and networking. Compose receives validated data trees and dispatches user actions using stable IDs.

A remote manifest pins its script by SHA-256. Optional detached signatures cover the entire manifest. Install, update, disable, rollback and removal commit an atomic registry snapshot before publishing state. A grants expansion requires consent and previous versions keep their own grant requirements. The host commits prepared packages only if the installation has not changed during consent.

Keep the remote runtime in Full. The Play Store flavor continues to follow the upstream distribution split. The native provider seam admits individual, versioned host capabilities with their own validation and avoids exposing the Android component system to scripts.
