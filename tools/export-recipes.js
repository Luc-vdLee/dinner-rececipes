#!/usr/bin/env node
/* Writes recipes.json from the recipe data in index.html, for the Android app.
   index.html stays the only place recipes are edited; a GitHub Action runs this on every push to main.
   Usage: node tools/export-recipes.js [--check]   (--check fails if recipes.json is out of date) */
"use strict";
const fs = require("fs");
const path = require("path");
const vm = require("vm");

const root = path.join(__dirname, "..");
const html = fs.readFileSync(path.join(root, "index.html"), "utf8");

function slice(startMarker, endMarker) {
  const a = html.indexOf(startMarker);
  if (a < 0) throw new Error("Can't find " + startMarker + " in index.html");
  const b = html.indexOf(endMarker, a);
  if (b < 0) throw new Error("Can't find the end of " + startMarker);
  return html.slice(a, b);
}

const code = slice("var G_SECTIONS = [", "var byId = {};") + "\n" + slice("var GUESS = [", "function guessSection");
const box = {};
vm.runInNewContext(code + "\n;this.out = {G_SECTIONS, STORES, ITEMS, COMPONENTS, MEALS, GUESS};", box);
const d = box.out;

function cond(c) { return c && Object.keys(c).length ? Object.assign({}, c) : undefined; }
function para(p) { return typeof p === "string" ? { html: p } : { html: p.html, if: cond(p.if) }; }

/* The amount as short as it can be, for the app's grocery list: "about 14 oz (400 g), to serve" is "14 oz" */
function shortAmount(a) {
  const s = (a || "").replace(/^about /, "").replace(/ \(.*/, "").replace(/, .*/, "");
  return /[\d½¼¾⅓⅛]/.test(s) || s.length <= 10 ? s : "";
}

/* "pasta:0,1" means the first two steps of pasta. Every step of every part must be there once. */
function order(m) {
  if (!m.order) return undefined;
  const list = [];
  m.order.forEach(s => { const [c, steps] = s.split(":"); steps.split(",").forEach(i => list.push({ component: c, step: +i })); });
  const want = [], got = list.map(x => x.component + ":" + x.step).sort();
  m.parts.forEach(p => d.COMPONENTS.find(c => c.id === p).steps.forEach((_, i) => want.push(p + ":" + i)));
  if (got.join() !== want.sort().join()) throw new Error("The cooking order of " + m.id + " doesn't have every step once");
  return list;
}

const out = {
  format: 2,
  sections: d.G_SECTIONS.map(s => ({ id: s.id, label: s.label })),
  stores: d.STORES.map(s => ({ id: s.id, name: s.name, order: s.order.slice() })),
  items: Object.keys(d.ITEMS).map(id => {
    const it = d.ITEMS[id];
    return { id, section: it.section, name: it.name, short: it.short, buy: it.buy, walmart: it.walmart ? { buy: it.walmart.buy, price: it.walmart.price } : undefined };
  }),
  components: d.COMPONENTS.map(c => ({
    id: c.id, name: c.name, short: c.short, kind: c.kind, minutes: c.minutes, serves: c.serves || 4, note: c.note,
    uses: c.uses.map(u => ({ item: u[0], amount: u[1] || "", short: u[4] || shortAmount(u[1]), optional: !!u[2], if: cond(u[3]) })),
    choices: (c.choices || []).map(ch => ({ id: ch.id, question: ch.question, options: ch.options.map(o => ({ value: o[0], label: o[1] })) })),
    with: c.with ? Object.keys(c.with).map(o => ({ component: o, note: c.with[o].note, plan: c.with[o].plan })) : [],
    steps: c.steps.map(st => ({
      title: st.title, when: st.when, if: cond(st.if), need: (st.need || []).map(para), p: st.p.map(para),
      brief: st.brief ? st.brief.map(para) : undefined, tip: st.tip,
      timer: st.timer ? { seconds: st.timer[0], label: st.timer[1], name: st.timer[2] } : undefined,
      extra: st.extra ? Object.keys(st.extra).map(o => ({ component: o, html: st.extra[o] })) : []
    }))
  })),
  meals: d.MEALS.map(m => ({ id: m.id, name: m.name, short: m.short, parts: m.parts.slice(), order: order(m) })),
  guess: d.GUESS.map(g => ({ pattern: g[0].source, section: g[1] }))
};

/* Catch broken references before the app sees them */
const itemIds = new Set(out.items.map(i => i.id)), compIds = new Set(out.components.map(c => c.id));
out.components.forEach(c => c.uses.forEach(u => { if (!itemIds.has(u.item)) throw new Error(c.id + " uses unknown item " + u.item); }));
out.meals.forEach(m => m.parts.forEach(p => { if (!compIds.has(p)) throw new Error(m.id + " has unknown component " + p); }));

const text = JSON.stringify(out, null, 1) + "\n";
const file = path.join(root, "recipes.json");
if (process.argv.includes("--check")) {
  const cur = fs.existsSync(file) ? fs.readFileSync(file, "utf8") : "";
  if (cur !== text) { console.error("recipes.json is out of date: run node tools/export-recipes.js"); process.exit(1); }
  console.log("recipes.json is up to date");
} else {
  fs.writeFileSync(file, text);
  console.log("Wrote recipes.json: " + out.components.length + " components, " + out.meals.length + " meals, " + out.items.length + " items");
}
