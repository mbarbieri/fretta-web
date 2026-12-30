// Per pochi minuti l'app è stata alla radice. Questo toglie la copia rimasta sul telefono di chi l'ha aperta; i progressi restano.
addEventListener("install", () => skipWaiting());
addEventListener("activate", (event) => event.waitUntil(caches.delete("fretta-web").then(() => registration.unregister())));
