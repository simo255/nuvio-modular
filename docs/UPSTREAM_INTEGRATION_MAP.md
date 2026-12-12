# Upstream integration map

| Interface | Upstream seam | Implemented boundary |
| --- | --- | --- |
| Gradle | `settings.gradle.kts`, `app/build.gradle.kts`, `app/src/full/AndroidManifest.xml` | Engine module, Full-only runtime dependency and an API-guarded manifest minimum override |
| Both TV drawers | `app/src/main/java/com/nuvio/tv/MainActivity.kt`, `ModernSidebarBlurPanel.kt` | Append the manager and validated contributions after fixed host items. Scroll the expanded drawer to accommodate additional rows. |
| Navigation graph | `app/src/main/java/com/nuvio/tv/ui/navigation/NuvioNavHost.kt` | Generic manager and extension routes |
| Profile deletion | `app/src/main/java/com/nuvio/tv/extensions/ExtensionProfileModule.kt` | Use the existing Hilt profile cleanup interface to remove corresponding grants and storage |
| Playback | `app/src/main/java/com/nuvio/tv/ui/screens/player/PlayerMediaSourceFactory.kt` | Build extension progressive and HLS sources using the approved extension transport |
| Home | `app/src/main/java/com/nuvio/tv/ui/screens/home/ClassicHomeContent.kt`, `ModernHomeRowsList.kt` | Append an attributed native shortcut group when an enabled extension has a home contribution |
| Search | `app/src/main/java/com/nuvio/tv/ui/screens/search/SearchScreen.kt` | Append locally matched titles. Give extension results D-pad focus when they are the only matches. |

The remote `upstream` points to the official repository. Compare against the audit commit before integrating a new upstream snapshot. Revalidate flavor gating, concrete drawer selection, player policy and profile transitions when these seams change.

The GitHub upstream-check workflow merges the current official `dev` into a temporary CI checkout before running Full debug validation. It performs a read-only fetch from GitHub and never publishes a merged branch or release.
