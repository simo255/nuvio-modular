# Extension package format 1

A package is an HTTPS directory containing `manifest.json` and one self-contained UTF-8 JavaScript bundle. Use the [manifest schema](../extension-sdk/manifest.schema.json). The bundle path is relative to the manifest directory. A GitHub repository root resolves to `raw.githubusercontent.com/<owner>/<repo>/HEAD/manifest.json`. For a manifest elsewhere in a repo, use the explicit raw URL or a GitHub blob URL. Use a moving branch for updates or an immutable commit for a pinned install.

| Field | Contract |
| --- | --- |
| `manifestVersion` | Exactly 1. Unknown fields fail validation. |
| `id` | Two to four lowercase dot-separated identifiers. Each begins with a letter. IDs are unique in an installation. |
| `name`, `author`, `description`, `license`, `category` | Display metadata. Use an SPDX expression for the license. |
| `version` and `minApiVersion` | SemVer. The current host accepts a minimum in the 1.0.0 track. Build metadata has no effect on update precedence. |
| `entry`, `sha256` | Relative JS path and the lowercase SHA-256 of its exact bytes. A packed package must include the digest. |
| `permissions` | Optional list of unique SDK permissions. |
| `network.allowedOrigins` | Exact HTTPS origins. Required for HTTP or playback. Certificates are validated. |
| `contributes.screens` | One to sixteen screen IDs. The script registers matching render functions. |
| `contributes.sidebar` | Up to two links to distinct declared screens. The host chooses the icon. |
| `contributes.home` | Up to two links to declared screens. Requires `home.rows`. |
| `publisher.publicKey` | Optional P-256 SubjectPublicKeyInfo DER, standard Base64. A signed manifest requires a sibling `manifest.json.sig` with a binary DER ECDSA/SHA-256 signature covering the exact manifest bytes. |

The host enforces relationship checks in addition to schema validation. A manifest is capped at 24 KiB and its bundle at 128 KiB. No dependency resolver or archive extractor runs on the device. Bundle JS dependencies at build time and choose libraries that work without Node or DOM globals. Media uses the SDK's HTTPS policy.

Package URLs and signing identities are immutable for a particular installation. Publish the bundle (prefer a new versioned entry filename) before replacing the manifest. Serve the manifest and detached signature from the same revision. A transient mismatch aborts the update and preserves the installed package.
