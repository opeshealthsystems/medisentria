// Citizen app without a connection: keeps the page and its files, so that a certificate the person chose to keep still opens. It never keeps an answer of the server.
const CACHE = 'my-health-1', PAGE = '/my-health';
self.addEventListener('install', (e) => { e.waitUntil(caches.open(CACHE).then((c) => c.addAll([PAGE, '/mark.svg', '/config.js'])).then(() => self.skipWaiting())); });
self.addEventListener('activate', (e) => { e.waitUntil(self.clients.claim()); });
self.addEventListener('fetch', (e) => {
  const u = new URL(e.request.url);
  if (e.request.method !== 'GET' || u.origin !== self.location.origin || u.pathname.startsWith('/api/')) return;
  const save = (key, r) => { if (r.ok && !r.redirected) { const copy = r.clone(); e.waitUntil(caches.open(CACHE).then((c) => c.put(key, copy))); } return r; };
  if (e.request.mode === 'navigate') e.respondWith(fetch(e.request).then((r) => save(PAGE, r)).catch(() => caches.match(PAGE)));
  else if (u.pathname.startsWith('/assets/')) e.respondWith(caches.match(e.request).then((hit) => hit || fetch(e.request).then((r) => save(e.request, r)))); // these names change with every version
  else if (u.pathname === '/mark.svg' || u.pathname === '/config.js') e.respondWith(fetch(e.request).then((r) => save(e.request, r)).catch(() => caches.match(e.request)));
});
