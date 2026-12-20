# Android app

A native Android app (Kotlin, Jetpack Compose) for the same recipes and grocery list as the website. It is not a browser wrapper: it has its own screens, notifications and settings.

- **Recipes update without reinstalling.** The app reads `recipes.json` and `prices.json` from the live site (https://luc-vdlee.github.io/dinner-rececipes/) each time it opens, and keeps the last copy for offline use. A copy is built into the APK for the very first launch.
- **`recipes.json` is generated** from the data in `index.html` by `tools/export-recipes.js`. A GitHub Action (`.github/workflows/recipes-json.yml`) runs it on every push to main, so editing `index.html` is still the only step when adding a recipe.
- **Shared grocery list:** Google sign-in (Credential Manager) and the same Firestore `groceries` collection as the website and Alexa skill, with Firestore's offline copy. Signed out, the list is saved on the phone only.
- **Cooking timers** keep running with the app closed: a countdown notification while running, and an alarm-sound notification when time is up.
- **Screen stays on** while a timer runs, or while the cooking steps are open and were touched in the last 10 minutes (same rule as the website).
- Per-device check marks, picked components, answers and store choice are saved on the phone, like the website's `localStorage`.

The logic in `MealLogic.kt` mirrors the script in `index.html` (merged shopping list, game plan, choices, prices, duplicate check). When you change how the website works, change both.

## Building

Needs JDK 17+, Gradle 8.13+ and the Android SDK (platform 36).

- `app/google-services.json` (committed; Firebase Android config, public like `firebase-config.js`).
- `android/keystore.properties` with the signing details (never committed):

```
storeFile=/path/to/dinner-recipes.keystore
storePassword=...
keyAlias=dinner
keyPassword=...
```

Then from `android/`: `gradle assembleRelease`. The APK is `app/build/outputs/apk/release/app-release.apk`. Bump `versionCode` for each new APK.

Always sign with the same key. Android refuses to install an update signed with a different key (you would have to uninstall first). Google sign-in also depends on the key: its SHA-1 is registered for the Android app in the Firebase console.

## Screen pictures

`gradle testReleaseUnitTest` renders each screen on the computer (Paparazzi, no phone needed) into `app/build/screens/`, using the repo's `recipes.json` and `prices.json`. Look at them after UI changes.
