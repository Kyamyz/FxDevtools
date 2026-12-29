# FX DevTools Browser

FX DevTools is an Android WebView browser with an integrated web inspector.

## Features
- Browser navigation, address bar, reload, and back/forward.
- Console output collected through Android WebChromeClient.
- Network metadata for Fetch, XMLHttpRequest, and browser resource loads.
- Elements and page information panels.
- Build-time custom launcher icon support.
- GitHub Actions debug APK artifact.

## Custom launcher icon

1. Create a square PNG image (512 × 512 recommended; transparent background supported).
2. Add it to the repository as `branding/icon.png`.
3. Push to `main` or run the **Build FX DevTools APK** workflow manually.
4. The Gradle build automatically uses that image as the launcher icon.

If `branding/icon.png` is missing, the built-in FX DevTools vector icon is used. No code changes are needed to switch icons.

## Build

Open the project in Android Studio, or run:

```bash
gradle assembleDebug
```

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Inspector scope and privacy

The inspector reports information available to the loaded page and WebView. Network entries contain request metadata only; request/response bodies, cookies, passwords, and form values are not collected. It does not bypass authentication, origin controls, or website access restrictions.

Only inspect websites you own or are authorized to test.
