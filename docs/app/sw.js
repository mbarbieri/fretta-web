// Tiene l'app sul telefono, così si apre anche senza rete. FILES lo scrive la build: percorso e impronta di ogni file.
const FILES = {"app.js":"6f5404f87dbb","core/core.mjs":"a8ba06292cf3","core/kotlin-kotlin-stdlib.mjs":"1ebbfd84d73a","core/kotlin_org_jetbrains_kotlin_kotlin_dom_api_compat.mjs":"eaeb36095e35","font/figtree_400.woff2":"3b8442692fe3","font/figtree_600.woff2":"55040a41b6c0","font/figtree_700.woff2":"f17805327305","font/fredoka_600.woff2":"414018e9bdff","geco-fermo.svg":"375fb031dbbb","geco.svg":"5e68437e1794","icons/192.png":"0cce96bd545a","icons/512.png":"313fbc33897f","index.html":"9fa4faba97f3","manifest.webmanifest":"48e7c9fdb5b7","mic.js":"ef603ae1754b","strings.js":"7b6b48279a7a","style.css":"cbfbbf70ef8e","worker.js":"2201c585aad3"};
const CACHE = "fretta-web-app";
const key = (path) => new URL(`${path}?v=${FILES[path]}`, registration.scope).href;

// La versione nuova si scarica tutta prima di sostituire la vecchia, che intanto continua a funzionare.
addEventListener("install", (event) => event.waitUntil((async () => {
    const cache = await caches.open(CACHE);
    await Promise.all(Object.keys(FILES).map(async (path) => {
        if (await cache.match(key(path))) return;
        const response = await fetch(key(path), { cache: "no-cache" });
        if (!response.ok) throw new Error(`${path}: ${response.status}`);
        await cache.put(key(path), response);
    }));
})()));

addEventListener("activate", (event) => event.waitUntil((async () => {
    const cache = await caches.open(CACHE);
    const keep = new Set(Object.keys(FILES).map(key));
    for (const request of await cache.keys()) if (!keep.has(request.url)) await cache.delete(request);
})()));

addEventListener("fetch", (event) => {
    if (event.request.method !== "GET" || !event.request.url.startsWith(registration.scope)) return;
    const path = decodeURIComponent(new URL(event.request.url).pathname.slice(new URL(registration.scope).pathname.length)) || "index.html";
    if (!(path in FILES)) return;
    event.respondWith(caches.open(CACHE).then((cache) => cache.match(key(path))).then((saved) => saved ?? fetch(event.request)));
});
