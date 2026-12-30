// Fa una lezione intera in Chromium: una chitarra registrata risponde a ogni domanda, come farebbe una persona.
// Uso: node web/lesson.cjs <cartella per le immagini>
const { chromium } = require("playwright");
const http = require("http"), fs = require("fs"), path = require("path");
const out = process.argv[2], root = path.join(__dirname, "..");
const TYPES = { ".html": "text/html", ".js": "text/javascript", ".mjs": "text/javascript", ".css": "text/css", ".svg": "image/svg+xml", ".woff2": "font/woff2", ".wav": "audio/wav", ".png": "image/png", ".webmanifest": "application/manifest+json" };
const server = http.createServer((q, r) => {
    const u = decodeURIComponent(q.url.split("?")[0]);
    const file = u.startsWith("/recordings/") ? path.join(root, u) : path.join(root, "docs", u.endsWith("/") ? `${u}index.html` : u);
    if (!fs.existsSync(file)) { r.writeHead(404); return r.end(); }
    r.writeHead(200, { "content-type": TYPES[path.extname(file)] }); fs.createReadStream(file).pipe(r);
});

/** Un microfono finto: rumore di stanza, più le note che la prova decide di suonare. */
function fakeMic() {
    const Real = AudioContext;
    window.AudioContext = class extends Real {
        constructor(o) {
            super(o);
            window.ctx = this;
            window.out = new MediaStreamAudioDestinationNode(this, { channelCount: 1 });
            const noise = this.createBuffer(1, 96000, 48000), n = noise.getChannelData(0);
            for (let i = 0; i < n.length; i++) n[i] = (Math.random() - 0.5) * 0.0006;
            const s = new AudioBufferSourceNode(this, { buffer: noise, loop: true });
            s.connect(window.out); s.start();
        }
    };
    navigator.mediaDevices.getUserMedia = async () => window.out.stream;
    window.pluck = async (midi, seconds = 0.9) => {
        // Le corde registrate più vicine, portate alla nota voluta.
        window.takes ??= {};
        const [name, from] = window.source(midi);
        window.takes[name] ??= await ctx.decodeAudioData(await (await fetch(`/recordings/${name}`)).arrayBuffer());
        const s = new AudioBufferSourceNode(ctx, { buffer: window.takes[name], playbackRate: 2 ** ((midi - from.midi) / 12) });
        const g = new GainNode(ctx, { gain: 1 });
        s.connect(g).connect(window.out);
        s.start(0, from.at, seconds * s.playbackRate.value);
        g.gain.setValueAtTime(1, ctx.currentTime + seconds - 0.05); g.gain.linearRampToValueAtTime(0, ctx.currentTime + seconds);
    };
}

(async () => {
    const { attacks } = await import("./attacks.mjs");
    const sources = attacks(path.join(root, "recordings/20261215-105550_semi_voice_recognition_open-strings.wav"));
    await new Promise((r) => server.listen(0, r));
    const url = `http://localhost:${server.address().port}/`;
    const browser = await chromium.launch({ args: ["--autoplay-policy=no-user-gesture-required"] });
    const context = await browser.newContext({ viewport: { width: 393, height: 780 }, deviceScaleFactor: 1, locale: process.argv[3] ?? "it-IT" });
    const page = await context.newPage();
    const errors = [];
    page.on("pageerror", (e) => errors.push(String(e)));
    page.on("console", (m) => m.type() === "error" && errors.push(m.text()));
    await page.addInitScript(fakeMic);
    await page.addInitScript((s) => {
        window.source = (midi) => ["20261215-105550_semi_voice_recognition_open-strings.wav", s.reduce((a, b) => (Math.abs(b.midi - midi) < Math.abs(a.midi - midi) ? b : a))];
        // La prova legge le stesse cose che riceve la pagina.
        const W = Worker;
        window.Worker = class extends W { constructor(...a) { super(...a); this.addEventListener("message", ({ data }) => { if (data.view) (window.views ??= []).push({ ...data.view, at: performance.now() }); }); } };
    }, sources);
    await page.goto(url + (process.argv[3]?.startsWith("en") ? "en/" : ""));
    await page.screenshot({ path: `${out}/sito.png` });
    await page.click(".open");
    await page.waitForSelector("#start");
    const shot = (name) => page.screenshot({ path: `${out}/${name}.png`, fullPage: false });
    await shot("percorso");
    await page.click("#start");
    const seen = new Set();
    let asked = 0, wrongDone = false, hintDone = false, unexpected = 0, n = 0;
    const start = Date.now();
    for (;;) {
        await page.waitForFunction((k) => (window.views?.length ?? 0) > k, n, { timeout: 90000 });
        const v = await page.evaluate((k) => window.views[k], n++);
        if (!seen.has(v.phase)) { seen.add(v.phase); await page.waitForTimeout(120); await shot(`fase-${v.phase}`); }
        if (v.phase === "DONE") { console.log("fine:", JSON.stringify(v.summary)); break; }
        const midi = v.item ? v.item.openMidi + v.item.frets[0] : 0;
        if (v.phase === "ASKING") {
            asked++;
            if (asked === 6) {
                // Lo schermo si spegne: la lezione aspetta e riprende dalla stessa domanda.
                await page.evaluate(() => { Object.defineProperty(document, "hidden", { value: true, configurable: true }); document.dispatchEvent(new Event("visibilitychange")); delete document.hidden; });
                await page.waitForSelector("#resume");
                await shot("interrotta");
                await page.click("#resume");
                continue;
            }
            if (!hintDone && asked === 3) { hintDone = true; continue; }
            if (!wrongDone && !v.item.open) { wrongDone = true; await page.evaluate((m) => pluck(m), midi + 2); continue; }
            await page.evaluate((m) => pluck(m), midi);
        } else if (v.phase === "HINT") await page.evaluate((m) => pluck(m), midi);
        else if (v.phase === "WRONG") {
            if (v.heard !== midi + 2) { unexpected++; console.log("errore non voluto: attesa", midi, "sentita", v.heard); }
            else await shot("errore");
            await page.waitForTimeout(1200);
            await page.evaluate((m) => pluck(m), midi);
        }
    }
    console.log(`${asked} domande in ${Math.round((Date.now() - start) / 1000)} s; fasi: ${[...seen].join(" ")}; errori non voluti: ${unexpected}`);
    await page.screenshot({ path: `${out}/fine.png`, fullPage: true });
    await page.click("#end");
    await page.screenshot({ path: `${out}/percorso-dopo.png`, fullPage: true });
    await page.click("[data-tab=progress]");
    await page.screenshot({ path: `${out}/progressi.png`, fullPage: true });
    // Senza rete deve aprirsi lo stesso, con i progressi.
    await page.evaluate(() => navigator.serviceWorker.ready);
    await page.waitForFunction(() => navigator.serviceWorker.controller || navigator.serviceWorker.getRegistration().then((r) => r?.active?.state === "activated"));
    server.close(); server.closeAllConnections();
    await context.setOffline(true);
    await page.goto(`${url}app/`);
    await page.waitForSelector("#start");
    console.log("senza rete:", await page.textContent("h1"), "/", await page.textContent("#start"), "/ salvati:", await page.evaluate(() => localStorage.getItem("fretta-web.progressi").split("\n").length), "righe");
    console.log("errori della pagina:", errors);
    await browser.close();
})().catch((e) => { console.error(e); process.exit(1); });
