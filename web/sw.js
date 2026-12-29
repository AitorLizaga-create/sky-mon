// El juego web ya no existe: este service worker solo borra el antiguo (y su cache) para que se vea el portal.
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', e => {
  e.waitUntil((async () => {
    for (const k of await caches.keys()) await caches.delete(k);
    await self.registration.unregister();
    for (const c of await self.clients.matchAll({ type: 'window' })) c.navigate(c.url.replace(/jugar\.html.*$/, ''));
  })());
});
