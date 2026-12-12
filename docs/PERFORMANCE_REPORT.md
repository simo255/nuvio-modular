# Performance report

SDK 1.2 limits native media pages to eight items and ten group names. A private import is limited to 8 MiB before encryption. No performance claim is made for a full 5,000-item library on a physical TV. Earlier baseline measurements below predate the private library.

The feature avoids JavaScript process startup for an empty registry. The application reads the small registry snapshot off the UI thread when the Full TV layout starts. Static drawer and home contributions do not evaluate scripts. A single sandbox is opened on a foreground extension route, with a 24 MiB heap limit, a 256 KiB sandbox evaluation return limit, and a smaller host message limit.

## Google TV emulator

Google TV API 36, x86_64, 1080p, 3 GiB RAM, WHPX and software graphics. The upstream and initial modular Full debug builds ran in that order on one boot, before onboarding, with an empty registry. Each sample used a force stop, `am start -W` and a main process `dumpsys meminfo` sample three seconds later. Android reported COLD and MainActivity in the foreground on all six runs.

| Full debug | TotalTime in ms | Total PSS in KiB |
| --- | --- | --- |
| Upstream 71c1aa4 | 6289, 4475, 4292 | 222907, 226623, 223536 |
| Initial modular build | 4058, 4070, 4216 | 223278, 223761, 223964 |

The second APK was installed as an update. Cache warming and run order prevent a speedup claim. These samples predate the ADB import and sandbox namespace changes. They do not measure an active extension.

Universal debug APK size went from 265,786,692 to 266,320,909 bytes (+534,217 bytes, about 0.20%). The x86_64 APK went from 121,011,774 to 121,545,995 bytes. These are packaged file sizes, not installed footprint.

| Measurement | Evidence required |
| --- | --- |
| Cold startup and memory | Repeat on physical hardware with randomized order and more samples. |
| Navigation and frames | Baseline and modular captures with no extensions and with two enabled packages. Record frame statistics and D-pad focus transitions. |
| Playback | Run the same public HLS sample across builds. Capture startup, drop/stall events and seek behavior. |
| Runtime overhead | Capture sandbox startup latency, PSS and APK size separately. |

Quantitative budgets require an unmodified baseline and representative physical TV measurements. Emulator and desktop results cannot establish TV budgets.
