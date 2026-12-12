# ADR 0002 — Atomic packages and pinned signing identity

Accept an HTTPS manifest and hashed script from a single source. Use a detached P-256 signature where a publisher opts in. Review publisher and origins before committing an install. Keep source and signing identity stable across updates. Moving an installation across sources or keys requires an explicit new installation.

Use one atomic registry snapshot for active package metadata and bundles, rollback and per-profile grants. Writing first and publishing the in-memory snapshot second ensures navigation cannot advertise an update before the stored package is ready. The version cap and package size bounds keep snapshot writes predictable. Package storage stays independent of script-owned persistent storage.
