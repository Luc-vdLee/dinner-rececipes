# Dinner Recipes

A single-page, phone-first website (GitHub Pages) for planning dinners and shopping. Everything lives in `index.html`; `firebase-config.js` holds the Firebase web config.

## What the page does

- **Meal planner tab**: the week, Monday to Sunday (days only, no dates, one week at a time). Each day can hold several meals; "Add a meal" opens a dialog to pick a saved meal or build one from components, and recipe questions are answered there. Each planned meal has "Add to grocery list"; when more than 4 days are planned, "Add the whole week to my grocery list" appears too. Removing a planned meal also takes its unchecked ingredients off the grocery list (an item shared with another planned meal only loses that meal's amount). "Start new week" clears the plan and leaves the grocery list alone.
- **Meals tab**: shows only the meal(s) planned for one day, picked from a Day menu that defaults to today. The page builds one merged shopping list (shared ingredients appear once, with each component's amount) and a cooking plan (a "game plan" so all components finish together, then each component's numbered steps with timers).
- **Grocery list tab**: a general list people add to by hand. The planner's "Add to grocery list" copies a planned meal's non-optional ingredients into it.
- **Store menu**: Walmart, Publix, Target, Aldi or Sprouts. Both lists are ordered by that store's typical layout. Walmart-specific brands and prices show only when Walmart is selected.

## Data model (all in the script in `index.html`)

- `G_SECTIONS`: store sections (`produce`, `bakery`, `meat`, `pantry`, `spices`, `snacks`, `frozen`, `dairy`, `household`, `personal`, `other`).
- `STORES`: each store's walking order of those sections.
- `ITEMS`: ingredient catalog keyed by id: `section`, `name`, optional `buy` note, optional `walmart: {buy, price}`.
- `COMPONENTS`: reusable dish parts. Each has `id`, `name`, `short`, `kind` (Main / Side / Side or base), `minutes` (total time, used for the game plan), `uses` (`[itemKey, amount, optional?]`), `steps` (`{title, when?, need?: [html], p: [html paragraphs], tip?, timer?: [seconds, label], extra?: {otherComponentId: html}}`), and optional `with: {otherComponentId: {note, plan}}` for instructions that apply only when two components are cooked together.
- Optional `note` on a component: an html callout shown at the top of its cooking steps (the potato buns use it for the alpha-amylase flour warning).
- `MEALS`: named presets, each a list of component ids.
- **Extra fields only the Android app shows** (the website ignores them, `tools/export-recipes.js` passes them on): `brief` on every step (`["html" or {if, html}]`: the step in one to three short sentences, without the amounts, because the app lists those above it), `short` on an item (the name on a grocery line, e.g. "Bacon"), a fifth element on a `uses` entry (a shorter amount, e.g. "4" for "4 breasts"), a third element on `timer` (the timer's name when it isn't clear from the label), and on a meal `short` (a name that fits a card) and `order` (`["pasta:0,1", "sausage:0,1,2", ...]`: one running order through the steps of all its parts, each step exactly once; the exporter checks this). Without `order` the app works out an order from the minutes.
- Optional `serves` on a component (default 4). The erwtensoep serves 6 on purpose (soup leftovers); the header shows "Serves 4 to 6" when mixed.
- The erwtensoep is the recipe from Luc's Dutch cookbook (it replaced an earlier Miljuschka version). Its two variations are `choices`: whole peas soaked or split peas, and rookspek, marrow bone or rookworst.
- Dutch recipes: Luc wants ingredients that are specific to a Dutch recipe kept under their Dutch name with the English in brackets, e.g. "Rookworst (smoked sausage)", rather than swapped for US substitutes. Steps stay in English.
- Optional `choices` on a component: `[{id, question, options: [[value, label], ...]}]`. The question is asked when the meal is planned (the planner's Add button stays disabled until it's answered, no default). A `uses` entry can take a fourth element `{choiceId: value}`, a step paragraph can be `{if: {choiceId: value}, html}`, and a whole step can have `if: {choiceId: value}`; each shows only for that answer (step numbers follow the steps shown; checkbox ids keep the step's place in the full list). Answers are stored on the planned meal (`answers`), so a component planned twice can have different answers. The crunchwrap's beer-or-broth question is the first use.
- Baking: every component with a dough (pita, buns) asks `mixer`: stand mixer (kitchen machine) or by hand, with full steps and timers for each. Add the same question to any new baking recipe. The buns also ask `potato`: potato flour, or instant mashed potato flakes (same weight) instead.

## Adding a dish

The user wants every dish split into components that can be recombined with others. When adding a recipe:

1. Split it into components (for example a main and a side, or a protein and a sauce/base). Each component must make sense cooked on its own, serving 4.
2. Add any new ingredients to `ITEMS` with the right store section. Reuse existing keys when the ingredient is the same so shopping lists merge.
3. Add the components to `COMPONENTS` with realistic `minutes`, clear steps, and timers on anything that waits (boiling, baking, resting).
4. Add `with` notes / step `extra` text where two components share a pan or timing.
5. Add the original dish to `MEALS`, with an `order` when it has more than one part.
6. Give every step a `brief`, and new items a `short` name when the full one is long.
7. Add the component to `components` in `pictures.json`: a drawing, a `tint` (background in app 3), a `tone` (its color in the app, a name from `Theme.kt`: sides yellow, breads sky, sauces green, mains one of the others) and, for a bread or a sauce, `slot`. Reuse a drawing or add one: shapes on a 200 by 200 grid, `t` is `f` (filled), `l` (line) or `d` (thin detail). Without it the app shows a plain plate.
8. Run `node tools/export-recipes.js`, and `gradle testReleaseUnitTest` in `android/` if you can: it checks every combination of parts and answers.

Every step that uses ingredients lists them in `need` (shown as a bullet list above the text), each as `<span class="amt">amount</span> name`; entries can be `{if: {choiceId: value}, html}`. Copy style for steps: plain, direct sentences; amounts wrapped in `<span class="amt">`; US units first.

## Grocery list storage

The page picks a store at runtime:

1. Inside a Claude artifact (`window.claude.use` exists): the artifact's `db` capability, collection `groceries`.
2. `window.FIREBASE_CONFIG` set (this website): Firebase Firestore, collection `groceries`, with Google sign-in. Who can read and write is controlled by Firestore security rules in the Firebase console (an email allowlist), not by anything in this repo. Never put people's email addresses in this public repo.
3. Otherwise: `localStorage` on that device only.

Grocery documents: `{name, note, section, checked, createdAt, addedBy?, checkedBy?, plan?}`. `addedBy` and `checkedBy` are first names from the Google sign-in, set only on the shared (Firebase) list. `plan` maps a planned meal's id to the part of `note` that meal added, so removing the meal can take it off again. The app also uses the key `own` in `plan` for an amount someone had added by hand before a meal was merged into it.

The meal plan uses the same store choice with collection `plan` (local fallback key `plan-local-v1`): `{day (0 = Monday … 6 = Sunday), name, parts: [componentIds], answers: {componentId: {choiceId: value}}, createdAt, onList, addedBy?}`. The Android app reads and writes the same documents, so keep both in step. The app has no days: it shows the plan as a list of next meals and saves each new one under a day (today plus its place in the list), so the website still shows it. On Firebase it needs `match /plan/{item}` in the security rules (see `TODO.md`).

Adding an item that is already on the list unchecked (matched by `normName`) asks first: merge amounts, add anyway, or skip. Go through `findListed` and `askDup` for any new way of adding items.

Planned work is in `TODO.md`.

## Prices

A scheduled Claude task runs every Sunday and Wednesday at 1:00 AM Orlando time and follows `PRICE_CHECK.md`: it prices every ingredient in `COMPONENTS` at Walmart, Publix, Target and Sprouts and commits `prices.json`. The page fetches that file (not on `file://`) and shows a price card under the meal title for the selected store: the cost to buy everything (each item counted once, optional items left out), the cost per portion (only what the recipe uses, one portion of each picked component), and staples on a separate line. When you add ingredients or recipes, nothing else is needed: the next run prices them. Keep the `prices.json` shape described in `PRICE_CHECK.md` and `renderPrices` in step.

Meal checklists and cooking-step checks are per-device (`localStorage`) on purpose.

The Firebase store keeps an offline copy (`enablePersistence`). Its write promises settle only when the server confirms, so never chain shared-list writes one after another; use `writeAll`. Sign-in uses a pop-up only: the redirect flow can't work on GitHub Pages because the auth domain differs from the site's.

## Offline copy and Android app

- `sw.js` (registered from `index.html`, not on `file://` or in an artifact) is network-first: the live site always wins, and the last saved copy is used only offline or after 6 s with no answer. It caches same-origin files, the Firebase SDK from gstatic and Google Fonts, never Firestore or sign-in traffic. Bump `CACHE` only if the cache needs clearing; new files are picked up without it.
- `manifest.webmanifest` and the `icon-*.png` files make the site installable.
- Screen stays on (Wake Lock) while a timer runs, or while the cooking steps are open and were touched in the last 10 minutes (`updateWake`).
- `android/` is a native Kotlin/Compose app (see `android/README.md`). Since version 3.0 it has its own layout, made for planning the next couple of dinners. Version 4.0 is "Mix and swipe", a mix of two mock-ups that Luc asked for as an APK to test on Dec 28, 2026: tabs Dinners, Groceries and Settings; one dinner fills the screen, swiping sideways changes a part (main, side, bread, sauce) and keeps the rest, swiping up goes to the next cooking step. In 4.0 swiping up also went to the next dinner; Luc found that a clunky way to find a dish, so since 4.1 the Dinners tab opens on a list of every dish with a search box (name or ingredient) and the kinds All, Mains, Sides, Breads and Sauces. The website still has the week planner and is meant to follow once Luc has tried the app. It reads `recipes.json` and `prices.json` from the live site, so recipe changes never need a new APK. It ignores a `recipes.json` whose `format` is lower than its own `RECIPES_FORMAT` (now 2) and then uses the copy inside the APK. `recipes.json` is generated from `index.html` by `tools/export-recipes.js` (a GitHub Action does it on push to main; run it yourself in a PR that changes recipes so the PR shows it, and `node tools/export-recipes.js --check` verifies it). If you change the data model or how the page computes the shopping list, game plan, choices or prices, update `tools/export-recipes.js` and `android/.../MealLogic.kt` too. The signing key is not in the repo; never commit it.

## Alexa skill (`alexa-skill/`)

A private custom skill ("Alexa, ask pantry helper to add milk") that adds to the shared list. It is not part of the website: the code is pasted into the Alexa developer console by hand (see `alexa-skill/README.md`) and writes to Firestore with a service-account key, which bypasses the email allowlist. The key lives only in the skill backend; never commit it.

- Documents it writes must keep the same shape as the site's. It sets `addedBy: "Alexa"`, which the site shows as "Added by Alexa".
- `GUESS` in `alexa-skill/lambda/grocery.js` is a copy of `GUESS` in `index.html`. Change both together; `node alexa-skill/test.js` fails if they differ.
- The skill has no npm dependencies on purpose (plain `https` + `crypto`).

## Design and conventions

- Colors are CSS tokens on `:root` with dark-mode overrides; keep every color a token.
- Must work at ~400px wide with no horizontal scroll; big tap targets.
- No build step and no framework. Firebase SDK (compat, 10.12.2) loads from gstatic only when a config is present.
- Check script syntax after edits, e.g. extract the inline script and run `node --check`.
