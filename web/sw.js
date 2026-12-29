// Sky-Mon: service worker (funciona sin conexion y recibe los avisos del servidor)
const VERSION = 'skymon-v9';
const SHELL = ['./', 'index.html', 'portal.css', 'portal.js', 'jugar.html', 'style.css', 'icons.js', 'game.js', 'app.js', 'manifest.webmanifest', 'icon-192.png', 'skymon_pixel.ttf'];
self.addEventListener('install', e => { e.waitUntil(caches.open(VERSION).then(c => c.addAll(SHELL)).then(() => self.skipWaiting())); });
self.addEventListener('activate', e => { e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== VERSION && k !== 'skymon-assets').map(k => caches.delete(k)))).then(() => self.clients.claim())); });
self.addEventListener('fetch', e => {
  const u = new URL(e.request.url);
  if (e.request.method !== 'GET' || u.origin !== location.origin || u.pathname.startsWith('/api/')) return;
  if (u.pathname.startsWith('/assets/sprites/') || u.pathname.startsWith('/assets/bg/') || u.pathname.startsWith('/assets/items/')) {
    // imagenes: primero la cache (no cambian)
    e.respondWith(caches.open('skymon-assets').then(c => c.match(e.request).then(r => r || fetch(e.request).then(n => { if (n.ok) c.put(e.request, n.clone()); return n; }))));
    return;
  }
  // la app y los datos: primero la red (asi siempre tienes la ultima version), si no hay red la cache
  e.respondWith(fetch(e.request).then(n => { if (n.ok) caches.open(VERSION).then(c => c.put(e.request, n.clone())); return n; })
    .catch(() => caches.match(e.request).then(r => r || caches.match(u.pathname.endsWith('jugar.html') ? 'jugar.html' : 'index.html'))));
});
self.addEventListener('push', e => {
  e.waitUntil((async () => {
    let list = [];
    try {
      const sub = await self.registration.pushManager.getSubscription();
      const r = await fetch('/api/push/pending?ep=' + encodeURIComponent(sub ? sub.endpoint : ''));
      list = (await r.json()).events || [];
    } catch (err) { }
    const m = list.length ? list[list.length - 1] : { title: 'Sky-Mon', body: 'Tu Digimon te necesita' };
    // una sola notificacion: si ya hay una sin abrir se actualiza el texto sin volver a sonar ni vibrar
    const open = await self.registration.getNotifications({ tag: 'skymon' });
    await self.registration.showNotification(m.title, { body: m.body, icon: 'icon-192.png', badge: 'icon-192.png', tag: 'skymon',
      renotify: open.length === 0, silent: open.length > 0, vibrate: open.length ? undefined : [300, 150, 300] });
  })());
});
self.addEventListener('notificationclick', e => {
  e.notification.close();
  e.waitUntil(self.clients.matchAll({ type: 'window' }).then(cs => cs.length ? cs[0].focus() : self.clients.openWindow('jugar.html')));
});
