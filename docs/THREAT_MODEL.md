# Threat model

| Scenario | Containment | Residual exposure |
| --- | --- | --- |
| Package changed between manifest and script downloads | Verify bundle digest before staging. Validate optional detached manifest signature. Commit registry only after consent. | A compromised unsigned publisher can offer a new, valid-looking version that still requires user approval. |
| Selected origin delegates to a private network | Validate the URL, check all resolved DNS answers at connection time and use only that transport. Reject redirects. | The public endpoint may proxy data on its own server. |
| Private URLs inside HLS or alternative media | Use the same HTTPS-only Media3 data source for playlist, keys and media. Reject unsupported schemes and unauthorized origins. | Approved public HLS can generate many segment requests. Playback uses the foreground player and Media3 retry limits. |
| CPU, heap or oversized message exhaustion | Isolated process with heap cap and termination, bounded dispatch, UI tree limits and explicit stop/retry. | A defect in the Android/WebView sandbox or Media3 native parsers remains a platform risk. |
| Bridge impersonation or cross-profile access | Every request is processed with host-supplied extension/profile context and a live authorization token. An extension cannot nominate a different principal. | A granted extension may disclose data it previously stored, via an approved origin. |
| Spoofed UI or publisher information | Keep host-owned controls and show the extension name/author in the screen chrome. Consent renders origin/source and the key fingerprint. | A publisher can choose misleading display text. |
| Revoked, removed or crashed extension | Drop contributions from registry state and invalidate storage/media operations. Safe mode remains reachable. | A call already in flight may finish within its transport timeout. |
| Update overwritten or interrupted | Compare the expected package revision during commit. Persist atomic snapshots and keep the previous package for rollback. | The app does not recover permanently corrupt registry data from an independent durable backup. |
