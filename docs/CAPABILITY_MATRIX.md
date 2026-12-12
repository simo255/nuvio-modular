# Feature-to-capability matrix

| Feature | Dynamic boundary | Classification |
| --- | --- | --- |
| Alternative screens and workflows | Compose-rendered extension routes, screen state, controls | Fully dynamic |
| Custom catalogs and sports listings | Bounded HTTP, storage, actions, local search and Home entries. Full remote search and artwork require more host support | Dynamic with additional host capabilities |
| IPTV and EPG | Playlist and guide parsing, favorites plus scoped playback. Large guides require streamed input or indexed storage | Dynamic with additional host capabilities |
| Radio and foreground music | Scoped audio/video playback and extension metadata | Dynamic with additional host capabilities |
| YouTube and external services | Documented provider API, approved URLs, user-mediated authentication. DRM or specialized resolvers may require native facilities | Dynamic with additional host capabilities |
| Playback actions and stream ranking | Validated actions and stable host-provided stream IDs. Keep playback providers in control of the original URLs | Dynamic with additional host capabilities |
| Background playback, recording, timeshift and multiview | OS media session, scheduling, file ownership and buffering | Native Android integration |
| VPN and specialized decoders | OS consent and versioned native providers bundled with the app | Native Android integration |
| Raw host credentials, databases, filesystem, host-wide overlays and renderer overrides | No public grant | Unsuitable for unrestricted extension access |
