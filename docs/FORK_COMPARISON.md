# Community fork comparison

| Repository | Audited commit | Branch |
| --- | --- | --- |
| [NuvioTV](https://github.com/NuvioMedia/NuvioTV/tree/71c1aa49589f2c14f9c7b6471cae54a32d7306dd) | `71c1aa49589f2c14f9c7b6471cae54a32d7306dd` | dev |
| [NuvioPlusIPTV](https://github.com/homelessbrian/NuvioPlusIPTV/tree/90bc7db38f0de7e23dbf37d525c4a7a0e70ea551) | `90bc7db38f0de7e23dbf37d525c4a7a0e70ea551` | dev |
| [Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One/tree/54951ad0aca957299fea1d38f13b76e08097ff60) | `54951ad0aca957299fea1d38f13b76e08097ff60` | main |

Paths are relative to `app/src/main/java/` in the indicated checkout. Findings are from source inspection.

| Feature | NuvioPlusIPTV | Nuvio One | Generic requirement |
| --- | --- | --- | --- |
| Live TV | `com/nuvio/tv/livetv/data/LiveTvRepository.kt`, `M3uParser.kt`, `livetv/player/LiveTvPlaybackController.kt` | `com/nuvio/tv/livetv/data/LiveTvRepository.kt`, `livetv/ui/LiveTvGuideScreen.kt` | Fetch feeds, store preferences, render large catalogues and start a media session. |
| EPG and DVR | `livetv/data/XmltvParser.kt`, `EpgDatabase.kt`, `livetv/record/LiveTvRecordingService.kt` under `com/nuvio/tv/` | `com/nuvio/tv/livetv/ui/LiveTvGuideScreen.kt`, `livetv/record/LiveTvRecordingScheduler.kt` | Bounded parsing and pagination for guides. Scheduled recording requires native lifecycle and storage. |
| Sports | `com/nuvio/tv/livetv/sports/SportsRepository.kt` and `livetv/sports/probe/` | `com/nuvio/tv/livetv/sports/SportsRepository.kt`, `SportsWatchLaunch.kt` | Feed aggregation, time-sensitive rows and media actions. Active channel probing and multiview need distinct host policies. |
| YouTube | `com/nuvio/tv/core/streams/YouTubeStreamResolver.kt`, `data/trailer/InAppYouTubeExtractor.kt` | Corresponding resolver plus `com/music/bitchord/data/innertube/` | Official provider integrations or approved URLs. Resolvers, request headers and custom extractors may need native support and service authorization. |
| Music and radio | Live channels use the TV playback stack | `com/music/bitchord/data/YtMusicRepository.kt`, `data/lyrics/`, `data/webdav/` | Audio sessions, metadata and bounded playback controls. Persistent background playback needs the OS media session. |
| VPN | `com/nuvio/tv/core/vpn/PlaybackVpn.kt`, `livetv/data/OutsideVpn.kt` | `com/nuvio/tv/core/vpn/PlaybackVpn.kt`, `VpnProfilePhoneServer.kt` | OS-authorized VPN provider and explicit user consent. |
| Host UI and launcher | `com/nuvio/tv/livetv/home/LiveTvHomeProvider.kt`, `LiveTvLauncherRows.kt` | Same integration family and `com/nuvio/tv/SidebarLabels.kt` | Scoped shelves and drawer destinations. Launcher rows require native lifecycle and Android TV APIs. |
| Player features | `com/nuvio/tv/livetv/multiview/LiveTvMediaSourceBuilder.kt`, `livetv/player/LiveTvTimeshift.kt` | `com/nuvio/tv/livetv/player/LiveTvPlayerHooks.kt`, `LiveTvTimeshift.kt` | A scoped playback interface for standard media. Native buffering, multiple surfaces and decoders need dedicated providers. |
