// Prova l'accordatore in Chromium: corde simulate, stonate e intonate, e il microfono che si spegne cambiando scheda.
// Uso: node web/tuner.cjs <cartella per le immagini> [lingua]
const { chromium } = require("playwright");
const http = require("http"), fs = require("fs"), path = require("path"), assert = require("assert");
const out = process.argv[2], root = path.join(__dirname, "../docs");
const TYPES = { ".html": "text/html", ".js": "text/javascript", ".mjs": "text/javascript", ".css": "text/css", ".svg": "image/svg+xml", ".woff2": "font/woff2" };
const server = http.createServer((q, r) => {
    const u = q.url.split("?")[0], file = path.join(root, u.endsWith("/") ? `${u}index.html` : u);
    if (!fs.existsSync(file)) { r.writeHead(404); return r.end(); }
    r.writeHead(200, { "content-type": TYPES[path.extname(file)] ?? "application/octet-stream" }); fs.createReadStream(file).pipe(r);
});

function fakeMic() {
    window.streams = [];
    navigator.mediaDevices.getUserMedia = async () => {
        if (window.denied) throw new DOMException("", "NotAllowedError");
        const ctx = window.ctx = new AudioContext({ sampleRate: 48000 }), out = window.out = new MediaStreamAudioDestinationNode(ctx, { channelCount: 1 });
        const buffer = ctx.createBuffer(1, 96000, 48000), n = buffer.getChannelData(0);
        for (let i = 0; i < n.length; i++) n[i] = (Math.random() - 0.5) * 0.0006;
        const s = new AudioBufferSourceNode(ctx, { buffer, loop: true }); s.connect(out); s.start();
        window.streams.push(out.stream);
        return out.stream;
    };
    window.string = (midi, seconds) => {
        const hz = 440 * 2 ** ((midi - 69) / 12), t = ctx.currentTime + 0.02;
        for (let k = 1; k <= 6; k++) {
            const o = new OscillatorNode(ctx, { frequency: hz * k }), g = new GainNode(ctx, { gain: 0 });
            g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(0.03 / k, t + 0.005); g.gain.setTargetAtTime(0, t + seconds, 0.03);
            o.connect(g).connect(window.out); o.start(t); o.stop(t + seconds + 0.3);
        }
    };
    window.live = () => streams.filter((s) => s.getTracks().some((x) => x.readyState === "live")).length;
}

(async () => {
    await new Promise((r) => server.listen(0, r));
    const browser = await chromium.launch({ args: ["--autoplay-policy=no-user-gesture-required"] });
    const context = await browser.newContext({ viewport: { width: 393, height: 780 }, locale: process.argv[3] || "it-IT" });
    const page = await context.newPage(), errors = [];
    page.on("pageerror", (e) => errors.push(String(e)));
    await page.addInitScript(fakeMic);
    await page.goto(`http://localhost:${server.address().port}/app/`);
    const text = (id) => page.textContent(`#tuner-${id}`), shot = (name) => page.screenshot({ path: `${out}/${name}.png` });
    await page.click("[data-tab=tuner]");
    await page.waitForTimeout(1500); await shot("attesa");
    for (const [name, midi, seconds] of [["bassa", 39.82, 1], ["lontana", 43.1, 1], ["alta", 50.2, 1], ["giusta", 45, 1]]) {
        await page.evaluate(([m, s]) => string(m, s), [midi, seconds]);
        await page.waitForTimeout(800); await shot(name);
        console.log(name, "|", await text("string"), "|", await text("note"), "|", await text("cents"), "|", await text("say"));
        await page.waitForTimeout(700);
    }
    for (const midi of [40, 50, 55, 59, 64]) { await page.evaluate((m) => string(m, 1), midi); await page.waitForTimeout(1500); }
    await page.waitForTimeout(1800); await shot("tutte");
    console.log("alla fine:", await text("say"));
    assert.equal(await page.locator(".tuner-strings .done").count(), 6);
    assert.equal(await page.evaluate(() => live()), 1);
    await page.click("[data-tab=path]"); await page.waitForTimeout(200);
    assert.equal(await page.evaluate(() => live()), 0, "il microfono è rimasto acceso");
    // Cambiare scheda mentre il microfono si sta accendendo non deve lasciarlo acceso.
    await page.click("[data-tab=tuner]"); await page.click("[data-tab=progress]"); await page.waitForTimeout(800);
    assert.equal(await page.evaluate(() => live()), 0, "il microfono è rimasto acceso dopo un tocco veloce");
    await page.evaluate(() => { window.denied = true; });
    await page.click("[data-tab=tuner]"); await page.waitForSelector("#tuner-retry:not([hidden])"); await shot("negato");
    await page.evaluate(() => { window.denied = false; });
    await page.click("#tuner-retry button"); await page.waitForTimeout(1200);
    console.log("dopo il permesso:", await text("say"));
    // La lezione parte anche dopo l'accordatore.
    await page.click("[data-tab=path]"); await page.click("#start"); await page.waitForTimeout(1000);
    assert.equal(await page.evaluate(() => live()), 1);
    console.log("errori della pagina:", errors);
    await browser.close(); server.close();
    process.exit(errors.length ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(1); });
