# Android app

A small Android app that opens the live website (https://luc-vdlee.github.io/dinner-rececipes/) full screen in Chrome. It is a Trusted Web Activity built with Google's `androidbrowserhelper`, so Google sign-in and the shared grocery list work exactly as in Chrome.

- **Always the latest version:** each launch loads the live site, so new recipes and prices show up without reinstalling.
- **Offline:** the site's service worker (`sw.js` in the repo root) saves the last version it loaded. With no connection the app opens that copy, and the Firebase offline copy keeps the grocery list usable until the connection is back.
- **Screen on:** handled by the website (Wake Lock), so it works in the browser too.

You only need a new APK when this folder changes (name, icon, colors), not when recipes change.

## Building

Needs JDK 17+, Gradle 8.13+ and the Android SDK (platform 36). Put the signing details in `android/keystore.properties` (never committed):

```
storeFile=/path/to/dinner-recipes.keystore
storePassword=...
keyAlias=dinner
keyPassword=...
```

Then from `android/`: `gradle assembleRelease`. The APK is `app/build/outputs/apk/release/app-release.apk`.

Always sign with the same key. Android refuses to install an update signed with a different key (you would have to uninstall first).

## Full screen (hiding the address bar)

Android shows a thin address bar unless the website proves it trusts the app. That proof is a file at the root of the domain, `https://luc-vdlee.github.io/.well-known/assetlinks.json`, which this repository can't serve (GitHub Pages serves it from `/dinner-rececipes/`). It needs a public repository named `Luc-vdLee.github.io` containing an empty `.nojekyll` file and `.well-known/assetlinks.json`:

```json
[{
  "relation": ["delegate_permission/common.handle_all_urls"],
  "target": {
    "namespace": "android_app",
    "package_name": "io.github.lucvdlee.dinnerrecipes",
    "sha256_cert_fingerprints": ["41:EF:EE:C4:42:0D:53:48:7E:D3:B3:17:F7:BE:AC:6E:6D:CB:18:35:D3:02:67:F5:9D:63:78:34:C8:5E:04:CD"]
  }
}]
```

The fingerprint belongs to the app's signing key; it is public information.
