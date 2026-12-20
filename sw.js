/* Offline copy for the website and the Android app.
   Always tries the live site first and saves what it gets. With no
   connection (or a very slow one) it serves the last saved version. */
var CACHE = "dinner-recipes-v1";
var CORE = ["./", "index.html", "firebase-config.js", "prices.json", "manifest.webmanifest",
  "icon.svg", "icon-192.png", "icon-512.png", "apple-touch-icon.png"];
var SLOW = 6000; // ms to wait for the network before using the saved copy

// Other sites whose files the page needs to start (Firebase SDK, fonts).
// Firestore and sign-in traffic is never cached here: Firebase keeps its own offline copy.
function cacheable(url) {
  if (url.origin === self.location.origin) return true;
  if (url.hostname === "www.gstatic.com") return url.pathname.indexOf("/firebasejs/") === 0;
  return url.hostname === "fonts.googleapis.com" || url.hostname === "fonts.gstatic.com";
}

self.addEventListener("install", function (e) {
  e.waitUntil(caches.open(CACHE).then(function (c) {
    return Promise.all(CORE.map(function (u) {
      return fetch(u, { cache: "no-cache" }).then(function (r) { if (r.ok) return c.put(u, r); }).catch(function () {});
    }));
  }).then(function () { return self.skipWaiting(); }));
});

self.addEventListener("activate", function (e) {
  e.waitUntil(caches.keys().then(function (keys) {
    return Promise.all(keys.filter(function (k) { return k !== CACHE; }).map(function (k) { return caches.delete(k); }));
  }).then(function () { return self.clients.claim(); }));
});

self.addEventListener("fetch", function (e) {
  var req = e.request;
  if (req.method !== "GET") return;
  var url = new URL(req.url);
  if (!cacheable(url)) return;
  var page = req.mode === "navigate";
  var key = page ? "./" : req;

  e.respondWith(caches.open(CACHE).then(function (c) {
    var live = fetch(req, page || url.origin === self.location.origin ? { cache: "no-cache" } : undefined)
      .then(function (r) {
        if (r && (r.ok || r.type === "opaque")) c.put(key, r.clone());
        return r;
      });
    var saved = function () {
      return c.match(key, { ignoreSearch: url.origin === self.location.origin }).then(function (hit) {
        if (hit) return hit;
        throw new Error("offline and not saved");
      });
    };
    return new Promise(function (resolve, reject) {
      var done = false;
      var timer = setTimeout(function () {
        saved().then(function (r) { if (!done) { done = true; resolve(r); } }).catch(function () {});
      }, SLOW);
      live.then(function (r) {
        clearTimeout(timer);
        if (done) return;
        done = true;
        if (r.ok || r.type === "opaque") { resolve(r); return; }
        saved().then(resolve, function () { resolve(r); });
      }).catch(function () {
        clearTimeout(timer);
        if (done) return;
        done = true;
        saved().then(resolve, reject);
      });
    });
  }));
});
