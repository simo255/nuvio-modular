# Extension security model

Remote Full extensions are interpreted in AndroidX JavaScriptEngine, outside the app process. The host requires the WebView provider's heap-limit and isolate-termination support before evaluating any bundle. The app remains installable on API 24 and 25, where the runtime is gated off. The GitHub distribution is the release and verification target. [Android JavaScript sandbox](https://developer.android.com/develop/ui/views/layout/webapps/jsengine)

| Boundary | Control |
| --- | --- |
| Installation | Public HTTPS, pinned bundle digest, optional P-256 signature, source/key continuity on update, primary profile consent, and atomic persistent state. |
| User permissions | Deny by default. Check the current profile, approved installed version and grant in the native bridge. Review updates. Disable and revoke from the manager. Safe mode invalidates active authorizations. |
| Isolation | One active extension sandbox process connection at a time, no app objects, no token store, no direct Android calls, no filesystem or platform network API exposed. |
| Network | Exact HTTPS origins, application-specific unauthenticated transport, no cookies or proxy, filtered DNS results, no redirect following, response limits and request quotas. |
| Media | An explicit native user event, no arbitrary headers, exact origins and DNS checks on Media3 playlist and media requests. Supports foreground progressive and HLS playback. |
| Runtime | 24 MiB JS heap, bounded startup and dispatch time, capped wire size, screen tree quotas, runtime teardown on timeout or navigation. |
| Storage | Atomic extension registry in app-private, non-backed-up storage. Each extension-profile grant gets its own storage namespace. Removing a profile makes its retired namespace inaccessible and clears stored values. |

There is no distributed trust root. A digest received with a package provides tamper detection against the reviewed manifest. A verified detached signature proves possession of the displayed key. An approved key is pinned for that installation. Operator identity and reputation are external to the app.

The host deliberately omits universal filesystem access, background jobs, native code loading, authentication credentials and system integrations. Native providers need to implement narrow permission-gated interfaces. Using an interpreter does not by itself establish eligibility for store distribution. [Android dynamic code guidance](https://developer.android.com/privacy-and-security/risks/dynamic-code-loading) · [Google Play policy](https://support.google.com/googleplay/android-developer/answer/16559646?hl=en)
