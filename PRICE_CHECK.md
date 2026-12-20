# Price check

A scheduled Claude task runs this every Sunday and Wednesday at 1:00 AM (Orlando time). It looks up current prices for every ingredient the recipes use and writes them to `prices.json`. The site reads that file and shows, for the selected meal and store, what it costs to buy everything and what one portion costs. Nobody reads the run's chat, so the only output is the commit.

## Steps

1. **Read the recipes.** In `index.html`, read `ITEMS` (names, `buy` notes, sections) and `COMPONENTS` (each `uses` entry is `[itemKey, amount, optional?, choiceCondition?]`, and `serves` defaults to 4). Price every item key that appears in any component's `uses`, including optional ones and every choice variant. Items no component uses can be skipped.

2. **Look up prices** at four stores: `walmart`, `publix`, `target` and `sprouts`.
   - This session can only open pages that a search result linked to. For each item and store, run a WebSearch such as `walmart <product> <size>` (for Publix, Instacart's `delivery.publix.com` pages work; for Sprouts, `shop.sprouts.com` or Instacart's Sprouts pages), then fetch the product page from the results to read the current price.
   - Pick the product that matches the item's name and `buy` note, preferring the store brand (Great Value, Publix, Good & Gather, Sprouts) in an ordinary size. Dutch items (e.g. `Rookworst (smoked sausage)`) can be priced as their closest US product, such as smoked sausage for rookworst.
   - Record the shelf price you'd pay for enough of the item for one recipe. If the recipe needs two packages, the price is for two.
   - If a lookup fails, copy that item's entry from the existing `prices.json` and add `"stale": "<date it was last checked>"`. If there's no earlier entry, leave the item out; the site lists it as "No price found".
   - Use online prices. They can differ from a specific store's shelf price; the site says so.

3. **Work out what each recipe uses.** For every component and every item it uses, estimate the cost of only the amount used: `price × (amount used ÷ amount bought)`, never more than the price. Convert units sensibly (3 tsp = 1 tbsp, 16 tbsp = 1 cup, 16 oz = 1 lb, 1 lb ≈ 454 g, a "head", "bunch" or count as a fraction of the package). For "to taste" amounts, use a small realistic quantity (for example ¼ tsp of salt).

4. **Mark staples.** Set `"staple": true` on items people usually already have: everything in the `spices` section, salt and pepper, cooking oils and spray, foil, and condiments like soy sauce, oyster sauce, sriracha and mustard. Everything else is `false`. The site shows staples on a separate line.

5. **Write `prices.json`** in this exact shape, with prices as numbers in dollars rounded to cents:

   ```json
   {
     "checkedAt": "2026-12-12T01:05:00-05:00",
     "stores": {
       "walmart": {
         "items": {
           "ground-beef": { "product": "Great Value 80% Lean Ground Beef, 1 lb", "size": "1 lb", "price": 5.48, "url": "https://www.walmart.com/ip/...", "staple": false }
         },
         "used": {
           "crunchwrap": { "ground-beef": 5.48, "paprika": 0.42 }
         }
       },
       "publix": { "items": {}, "used": {} },
       "target": { "items": {}, "used": {} },
       "sprouts": { "items": {}, "used": {} }
     }
   }
   ```

   Check that the file parses (`node -e "JSON.parse(require('fs').readFileSync('prices.json','utf8'))"`).

6. **Commit and push** `prices.json` straight to `main` with the message `Price check YYYY-MM-DD`. Change no other file. If nothing could be priced at all, don't commit.
