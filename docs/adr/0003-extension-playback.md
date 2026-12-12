# ADR 0003 — Scoped Media3 playback

Use Nuvio's bundled Media3 engine and media-source factory with a dedicated transport for extension playback. Accept requests only during a native user action. Pass a title, format and approved URL. Apply the same URL and DNS restrictions to manifests, tracks, keys and segments.

The extension route owns its player lifecycle and controls. The general-purpose host path can use existing source credentials, local networking, MPV engines and extension-provided headers for other workflows. Any future reuse of that path requires carrying the restricted network policy through every playback engine and fallback.
