# ADR 0001 — Out-of-process JavaScript

Use AndroidX JavaScriptEngine for modern Full devices that expose an isolated WebView-provider sandbox with heap limits and per-isolate termination. Reserve the existing QuickJS and DexClassLoader paths for their current upstream use. The Android bridge will poll or accept bounded data messages, and requests affecting host resources must pass an independent policy check. Unsupported devices fail closed.

Android reports availability at runtime. The platform cannot guarantee a compatible system WebView on every TV, so the SDK cannot require API 24–25 support. [Android JavaScript sandbox](https://developer.android.com/develop/ui/views/layout/webapps/jsengine)

The Play policy restricts remote executable updates to the app and still holds dynamically loaded interpreted code to Play policies. The initial distribution turns off remote extensions in Play Store builds. [Play Device and Network Abuse policy](https://support.google.com/googleplay/android-developer/answer/16559646?hl=en)
