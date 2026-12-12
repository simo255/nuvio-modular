# Nuvio Extension SDK 1.0.0

Load the [TypeScript declarations](../extension-sdk/index.d.ts) for the wire types. All listed capabilities currently use version `1.0.0`. Discover available capabilities with `nuvio.capabilities.list()` inside activation or an event handler. A missing capability can be omitted from the extension UI.

| API | Input and result | Permission |
| --- | --- | --- |
| `extension.metadata()` | Extension ID, name, installed version and API version. Returns null before activation. | Core |
| `extension.onActivate(fn)` | Runs once per screen session. May return a promise. | Core |
| `capabilities.list()` | Capability ID to version map for the current grants. | Core |
| `ui.registerScreen(id, fn)` | Registers the function for a declared screen ID. The result is a typed screen tree. | Core |
| `state.get/set(key, value)` | In-memory values for the current screen session, capped at 128 entries. | Core |
| `events.on(id, fn)` | Registers a handler for a native action. Receives a string for inputs and toggles or null for a button. | Core |
| `navigation.go(screen)` | Requests a route within the same package after a user event. | Core |
| `storage.get/set/remove` | Get a string or null. Set a string or remove its key. The host limits the total to 48 KiB and 64 keys. | `storage` |
| `settings.get/set` | Read or write strings in the same storage namespace with a settings key prefix. | `storage` |
| `http.get(url)` | HTTPS GET yielding status and bounded UTF-8 text. Redirect responses have an empty body and are never followed. | `network` plus matching origin |
| `player.play(url, title, format)` | Queue one user-initiated request for progressive media or HLS. The native player provides play/pause, seek and Back. Success means the request was accepted. | `player.play` plus matching origin |
| `notifications.show(text)` | Displays a bounded message inside the extension screen. | `notifications` |
| `logger.log(text)` | Adds a rate-limited event to local Logcat. Extension text is discarded. | Core |
| `home` | Manifest-only contribution to native home shortcuts. No global JS entry point. | `home.rows` |

Register screens and handlers at bundle evaluation time. Native host calls return JavaScript promises and may only run inside a dispatched activation, render or event handler. Await a host call to receive its result. `PERMISSION_DENIED` indicates a missing grant or capability. `REQUEST_FAILED` covers invalid input, I/O and quotas. Invocation failure, invalid UI and execution timeouts stop rendering until the user retries or leaves. A screen change closes the old session, so use persistent storage for state that must survive navigation.

The renderer accepts headings, text, buttons, cards, rows, columns, lists, grids, inputs, toggles, loading, empty and error states. Interactive elements need stable unique IDs. Posts of arbitrary Compose, browser HTML, Kotlin and Android intents are outside the type contract.
