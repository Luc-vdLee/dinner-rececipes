# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

One household, using the site mostly on their phones. They plan dinner at home, shop with the grocery list open in the store, and cook with the phone in the kitchen. Everyone on the shared list signs in with Google; who may see it is an email allowlist in Firebase.

## Product Purpose

Plan dinners and shop for them without friction. Success means dinner gets decided, bought and cooked without anyone retyping a recipe or rewriting a list.

## Positioning

Two things a normal recipe or list app doesn't do together:

- **Mix-and-match meals.** Dishes are split into components (a main, a side, a base) that combine freely. Pick any mix and the site builds one merged shopping list, with shared ingredients listed once, and a cooking plan that finishes everything at the same time.
- **Quick to add to.** The shared grocery list takes items from anywhere: typed by hand, copied from a meal in one tap, or spoken to an Echo ("Alexa, ask pantry helper to add milk"). New items show up on everyone's phone within seconds.

## Operating Context

- In the store: one hand on a cart, the list sorted by the chosen store's layout (Walmart, Publix, Target or Aldi), checking items off as they go. The list keeps working with no signal and syncs later.
- In the kitchen: following numbered steps with timers, the screen kept awake while cooking.
- At home or on the move: adding items as they run out, often by voice through the Alexa skill.

## Capabilities and Constraints

- Two tabs: Meals (pick a saved meal or tick components; shopping list plus cooking plan) and Grocery list (shared, hand-added list).
- Store menu reorders both lists; Walmart brands and prices show only when Walmart is picked.
- Shared list in Firebase Firestore with Google sign-in (pop-up only). Without sign-in or a config, the list is saved on the device only.
- Adding a duplicate asks first: merge amounts, add anyway, or skip. Items show who added and checked them; items from the Alexa skill show "Added by Alexa".
- Single `index.html`, no build step, no framework, hosted on GitHub Pages. Must work at about 400px wide with no horizontal scroll and big tap targets.
- The repository is public: no email addresses or keys in it.

## Brand Commitments

None fixed. The name "Dinner Recipes" and the current icon are in use but not binding. Step copy is plain and direct, with US units first.

## Evidence on Hand

- Recipes, ingredients and steps are real, in the `COMPONENTS`, `ITEMS` and `MEALS` data in `index.html`.
- Icons: `icon.svg`, `apple-touch-icon.png`.
- No photos, testimonials or usage data; don't invent any.

## Product Principles

1. Recombine, don't duplicate: every dish is parts that work on their own and with others.
2. Adding to the list should take seconds, from wherever someone happens to be.
3. One-handed and glanceable in the store and the kitchen.
4. Shared by default, but never blocked by a bad signal.
