# FX DevTools Browser

An Android browser with an integrated, mobile-friendly web inspector.

## Features
- Android WebView browser with address bar, navigation, and reload.
- Built-in DevTools panel with Console, Network, Elements, and Page Info.
- Lightweight in-page instrumentation for console, Fetch, and XMLHttpRequest.
- GitHub Actions workflow that builds and uploads a debug APK.

## Build
Open the project in Android Studio, or run:

```bash
gradle assembleDebug
```

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Notes
The inspector reports information visible to the browser page. It does not bypass authentication, browser origin controls, or website access restrictions. Network logging records request metadata only; it does not collect request or response bodies, cookies, passwords, or form values.

Only inspect websites you own or are authorized to test.