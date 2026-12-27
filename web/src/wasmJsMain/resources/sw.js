// Tiene una copia di tutta l'app sul telefono: si apre anche senza rete.
// La versione e l'elenco dei file li scrive la compilazione (web/build.gradle.kts).
const VERSION = 'imbusta-@VERSION@';
const FILES = @FILES@;
// I caratteri di altre scritture si tengono la prima volta che servono, e restano anche dopo un aggiornamento.
const FONTS = 'caratteri-imbusta';

self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(VERSION).then((cache) => cache.addAll(FILES.map((file) => new Request(file, { cache: 'reload' })))));
});

self.addEventListener('activate', (event) => {
  event.waitUntil(caches.keys()
    .then((names) => Promise.all(names.filter((name) => name.startsWith('imbusta-') && name !== VERSION).map((name) => caches.delete(name))))
    .then(() => self.clients.claim()));
});

self.addEventListener('fetch', (event) => {
  if (event.request.method !== 'GET' || new URL(event.request.url).origin !== location.origin) return;
  if (event.request.url.includes('/caratteri/')) {
    event.respondWith(caches.open(FONTS).then(async (cache) => {
      const found = await cache.match(event.request);
      if (found) return found;
      const fresh = await fetch(event.request);
      if (fresh.ok) await cache.put(event.request, fresh.clone());
      return fresh;
    }));
    return;
  }
  const wanted = event.request.mode === 'navigate' ? './' : event.request;
  event.respondWith(caches.open(VERSION).then((cache) => cache.match(wanted)).then((found) => found || fetch(event.request)));
});
