// Service worker de «Go en red».
// Guarda solo los ficheros de la propia página para que arranque sin conexión (la partida en sí
// necesita red). Nunca toca /ws ni /descargas/. Si cambias algo de la página, sube VERSION.
const VERSION = 'go-web-3';
const FICHEROS = [
  '/', '/app.css', '/app.js', '/conexion.js', '/sala.js', '/partida.js', '/tablero.js', '/protocolo.js',
  '/reglas.js', '/recuento.js', '/reloj.js', '/repeticion.js', '/manifest.webmanifest',
  '/icono-192.png', '/icono-512.png', '/icono-maskable-512.png',
];

self.addEventListener('install', (evento) => {
  evento.waitUntil(caches.open(VERSION).then((cache) => cache.addAll(FICHEROS)));
  self.skipWaiting();
});

self.addEventListener('activate', (evento) => {
  evento.waitUntil(
    caches.keys()
      .then((nombres) => Promise.all(nombres.filter((n) => n !== VERSION).map((n) => caches.delete(n))))
      .then(() => self.clients.claim()));
});

self.addEventListener('fetch', (evento) => {
  const peticion = evento.request;
  const url = new URL(peticion.url);
  if (peticion.method !== 'GET' || url.origin !== self.location.origin
      || url.pathname === '/ws' || url.pathname.startsWith('/descargas')) {
    return; // lo gestiona el navegador como siempre
  }
  // Primero la red (así siempre se ve la versión nueva); sin red, lo guardado.
  evento.respondWith(
    fetch(peticion).then((respuesta) => {
      if (respuesta.ok && FICHEROS.includes(url.pathname)) {
        const copia = respuesta.clone();
        caches.open(VERSION).then((cache) => cache.put(peticion, copia));
      }
      return respuesta;
    }).catch(() => sinRed(peticion)));
});

/**
 * Sin red: lo guardado; si es abrir una página que no está guardada, la de inicio. Para todo lo demás
 * (un icono o un módulo que no está en la lista), un error de red de verdad y no la página de inicio
 * haciéndose pasar por él.
 */
async function sinRed(peticion) {
  const guardado = await caches.match(peticion, { ignoreSearch: true });
  if (guardado) {
    return guardado;
  }
  if (peticion.mode === 'navigate') {
    const inicio = await caches.match('/');
    if (inicio) {
      return inicio;
    }
  }
  return Response.error();
}
