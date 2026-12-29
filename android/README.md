# Android app

A native Android app (Kotlin, Jetpack Compose) for the same recipes and grocery list as the website. It is not a browser wrapper: it has its own screens, notifications and settings.

- **Recipes update without reinstalling.** The app reads `recipes.json`, `prices.json` and `pictures.json` (the drawings of the dishes) from the live site (https://luc-vdlee.github.io/dinner-rececipes/) each time it opens, and keeps the last copy for offline use. A copy is built into the APK for the very first launch.
- **`recipes.json` is generated** from the data in `index.html` by `tools/export-recipes.js`. A GitHub Action (`.github/workflows/recipes-json.yml`) runs it on every push to main, so editing `index.html` is still the only step when adding a recipe.
- **Shared grocery list:** Google sign-in (Credential Manager) and the same Firestore `groceries` collection as the website and Alexa skill, with Firestore's offline copy. Signed out, the list is saved on the phone only.
- **Cooking timers** keep running with the app closed: a countdown notification while running, and an alarm-sound notification when time is up.
- **Screen stays on** while a timer runs, or while the cooking steps are open and were touched in the last 10 minutes (same rule as the website).
- **One rule for getting around:** pick a dish from the list, swipe sideways to change a part of it and keep the rest, and swipe up for the next cooking step. The next step always shows as a strip in its own color at the bottom (`PeekPager.kt`), which can be tapped too.
- **Dinners** (`DinnersScreen.kt`): a list with the planned dinners on top and then every dish once: mains (as the saved meal they lead), sides, breads and sauces, quickest first. The search box looks at names, then at what comes with a dish, then at ingredients, and says why a dish is there when its name doesn't (`find` in `Parts.kt`). A tap opens a dish, and it fills the screen, always the way it was saved. A dinner is a main with at most one side, bread and sauce (`Parts.kt`). Swipe a part, use its arrows, or tap it for all of its kind. Changing a planned dinner changes its groceries along with it; what is already ticked stays.
- **Groceries** (`GroceryScreen.kt`): one list in the order of the store, each aisle in its own color. The strips with the aisle names stay in view, a tap goes there, and an aisle folds up once everything in it is ticked.
- **The plan is shared** with the website (Firestore collection `plan`, see the root `CLAUDE.md`), shown as a list without days.
- **Adding a dinner puts its groceries on the list**, merged with what is already there. Basics (the staples of the price check, like oil and spices) and optional ingredients stay off the list and are under "Check you have" at the end of the list, where a tap adds one.
- **Removing a dinner** takes its unticked groceries off again (with Undo). **Finishing a dinner** takes it off the plan together with the groceries that were bought only for it; groceries that were never ticked stay, with an offer to remove them.
- **Cooking** (`CookScreen.kt`): first everything to get out, per part, then one step per page in the color of the part it belongs to, with the ingredients for that step on top. "More detail" shows the full text from the website. Running timers are strips at the top of every page. The step you're on is saved on the phone.
- **Colors and drawings** come from `pictures.json`: `tone` is a color name from `Theme.kt`, `slot` marks a part as `bread` or `sauce` (other parts are a main or a side by their `kind`). The app ignores a `pictures.json` with a `format` below its own `PICTURES_FORMAT` and then uses the copy in the APK.
- **Fonts:** Sofia Sans and Sofia Sans Extra Condensed (SIL Open Font License, `OFL-SofiaSans.txt`), cut down to Latin characters.
- **Settings tab:** sign-in, store mode options, saved stores, default store, dark mode (same as phone / light / dark) and text size.
- **Store mode** (app only, `StoreMode.kt` for the rules, `StoreGeo.kt` for Android's location and geofences): near a saved store (default 150 m) the app asks "Enter store mode?". Store mode shows only the grocery list in that store's layout, checked items in a pile at the bottom, screen kept on, and "Done shopping" at the bottom. It ends by itself once the phone has been past the exit distance (default 400 m) for 2 minutes. "Not now" or Done keeps it quiet until you've left. It doesn't ask when the list has nothing unchecked. By default it checks location only while the app is open (about once a minute); "Also when the app is closed" uses geofences and a notification, and needs location set to "Allow all the time". Saved stores are per phone; Luc's four regular stores are preloaded (`PRELOADED_STORES`), and "I'm at a store: remember this one" adds more.

The logic in `MealLogic.kt` follows the script in `index.html` where both do the same thing (merged amounts, choices, prices, duplicate check). When you change one of those, change both.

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

## Tests

`gradle testReleaseUnitTest` needs no phone. It runs:

- `ScreensTest`: draws each page into `app/build/screens/` (Paparazzi) with the repo's `recipes.json`, `prices.json` and `pictures.json`, and checks what adding, removing and finishing meals does to the list. Look at the pictures after UI changes.
- `FlowTest`: taps through the real app from adding a dinner to finishing it, with the swipes (Robolectric).
- `MealLogicTest`: every combination of parts and answers.
- `StoreModeTest`: when store mode starts and ends.

If Maven Central answers "429 Too Many Requests", use Google's mirror of it (`https://maven-central.storage-download.googleapis.com/maven2`) from a local init script.
