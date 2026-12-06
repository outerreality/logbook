// The Logbook app's background script.
//  - Keeps the app's files on the phone, so it opens with no signal. With a signal it always fetches the newest copy
//    first (so updates on GitHub show on the next open); if that takes more than a few seconds, the saved copy shows.
//  - Keeps the Inter font, so the app looks the same offline.
//  - Shows notifications from the logbook (Ready To Log, Times Updated); tapping one opens that flight.
var CACHE = 'logbook-app-2';
var FILES = ['./', 'index.html', 'manifest.json', 'icon-192.png', 'icon-512.png', 'badge-96.png'];
var NET_WAIT_MS = 3500;

self.addEventListener('install', function (e) {
  e.waitUntil(caches.open(CACHE).then(function (c) { return c.addAll(FILES); }).then(function () { return self.skipWaiting(); }));
});
self.addEventListener('activate', function (e) {
  e.waitUntil(caches.keys().then(function (keys) {
    return Promise.all(keys.filter(function (k) { return k !== CACHE && k !== 'logbook-fonts'; }).map(function (k) { return caches.delete(k); }));
  }).then(function () { return self.clients.claim(); }));
});

function networkFirst(req) {
  return new Promise(function (resolve) {
    var settled = false;
    function fromCache() {
      return caches.match(req, { ignoreSearch: true }).then(function (r) { return r || caches.match('./'); });
    }
    var timer = setTimeout(function () {                // slow connection: show the saved copy, keep fetching in the background
      fromCache().then(function (r) { if (r && !settled) { settled = true; resolve(r); } });
    }, NET_WAIT_MS);
    fetch(req).then(function (r) {
      if (r && r.ok) { var copy = r.clone(); caches.open(CACHE).then(function (c) { c.put(req, copy); }); }
      if (!settled) { settled = true; clearTimeout(timer); resolve(r); }
    }).catch(function () {
      clearTimeout(timer);
      fromCache().then(function (r) { if (!settled) { settled = true; resolve(r || Response.error()); } });
    });
  });
}
function fontCache(req) {                                // fonts never change: saved copy first
  return caches.open('logbook-fonts').then(function (c) {
    return c.match(req).then(function (hit) {
      if (hit) return hit;
      return fetch(req).then(function (r) { if (r && (r.ok || r.type === 'opaque')) c.put(req, r.clone()); return r; });
    });
  });
}
self.addEventListener('fetch', function (e) {
  if (e.request.method !== 'GET') return;
  var url = new URL(e.request.url);
  if (url.origin === location.origin) { e.respondWith(networkFirst(e.request)); return; }
  if (url.hostname === 'fonts.googleapis.com' || url.hostname === 'fonts.gstatic.com') { e.respondWith(fontCache(e.request)); return; }
  // everything else (the logbook's data, Firebase, weather): straight to the network, untouched
});

// ----- notifications
self.addEventListener('push', function (e) {
  var j = {};
  try { j = e.data ? e.data.json() : {}; } catch (err) { j = { data: { title: 'Logbook', body: e.data ? e.data.text() : '' } }; }
  var d = (j && j.data) || j || {};
  var title = d.title || 'Logbook';
  e.waitUntil(self.registration.showNotification(title, {
    body: d.body || '',
    icon: 'icon-192.png',
    badge: 'badge-96.png',
    tag: d.tag || undefined,
    renotify: !!d.tag,
    data: { url: d.url || './' }
  }));
});
self.addEventListener('notificationclick', function (e) {
  e.notification.close();
  var url = (e.notification.data && e.notification.data.url) || './';
  var m = /[#&]leg=([^&]+)/.exec(url), key = m ? decodeURIComponent(m[1]) : '';
  e.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(function (list) {
    for (var i = 0; i < list.length; i++) {
      var c = list[i];
      if (new URL(c.url).origin === location.origin) {   // the app is open: bring it forward and go to the flight
        if (key) c.postMessage({ type: 'openLeg', key: key });
        return c.focus();
      }
    }
    return self.clients.openWindow(url);
  }));
});
