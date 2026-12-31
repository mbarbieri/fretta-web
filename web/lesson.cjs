// Fa una lezione intera in Chromium: una chitarra registrata risponde a ogni domanda, come farebbe una persona.
// Uso: node web/lesson.cjs <cartella per le immagini> [lingua] [ritmo | muto | tastiera | diesis | solo=ABILITÀ]. Con «ritmo» le corde a vuoto sono già acquisite e ci sono i giri a tempo; con «muto» il microfono non sente i clic. Con «tastiera» e «diesis» si arriva alle parti del terzo livello. Con «solo=CHORDS_C_321» si suona solo quell'abilità.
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
            // L'altoparlante arriva al microfono in ritardo, come su un telefono.
            window.room = new DelayNode(this, { delayTime: window.LATENCY, maxDelayTime: 1 });
            window.room.connect(new GainNode(this, { gain: window.CLICK })).connect(window.out);
        }
    };
    window.LATENCY = 0.2;
    const connect = AudioNode.prototype.connect;
    AudioNode.prototype.connect = function (to, ...rest) {
        if (to === this.context.destination) connect.call(this, window.room);
        return connect.call(this, to, ...rest);
    };
    navigator.mediaDevices.getUserMedia = async () => window.out.stream;
    window.pluck = async (midi, seconds = 0.9, when = ctx.currentTime) => {
        // Le corde registrate più vicine, portate alla nota voluta.
        window.takes ??= {};
        const [name, from] = window.source(midi);
        window.takes[name] ??= await ctx.decodeAudioData(await (await fetch(`/recordings/${name}`)).arrayBuffer());
        const s = new AudioBufferSourceNode(ctx, { buffer: window.takes[name], playbackRate: 2 ** ((midi - from.midi) / 12) });
        const g = new GainNode(ctx, { gain: 1 });
        s.connect(g).connect(window.out);
        s.start(when, from.at, seconds * s.playbackRate.value);
        g.gain.setValueAtTime(1, when + seconds - 0.02); g.gain.linearRampToValueAtTime(0, when + seconds);
    };
}

/** Una corda tenuta che sale di [semitones]: un suono semplice, perché le registrazioni non hanno bending. */
function bends() {
    window.bendString = (midi, semitones) => {
        const hz = 440 * 2 ** ((midi - 69) / 12), t = ctx.currentTime + 0.05;
        for (let k = 1; k <= 6; k++) {
            const o = new OscillatorNode(ctx, { frequency: hz * k }), g = new GainNode(ctx, { gain: 0 });
            o.frequency.setValueAtTime(hz * k, t + 0.5); o.frequency.exponentialRampToValueAtTime(hz * k * 2 ** (semitones / 12), t + 0.9);
            g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(0.03 / k, t + 0.005); g.gain.setTargetAtTime(0, t + 1.8, 0.05);
            o.connect(g).connect(window.out); o.start(t); o.stop(t + 2.1);
        }
    };
}

(async () => {
    const { attacks } = await import("./attacks.mjs");
    const sources = attacks(path.join(root, "recordings/20261215-105550_semi_voice_recognition_open-strings.wav"));
    await new Promise((r) => server.listen(0, r));
    const url = `http://localhost:${server.address().port}/`;
    const browser = await chromium.launch({ args: ["--autoplay-policy=no-user-gesture-required"] });
    const context = await browser.newContext({ viewport: { width: 393, height: 780 }, deviceScaleFactor: 1, locale: process.argv[3] || "it-IT" });
    const page = await context.newPage();
    const errors = [];
    page.on("pageerror", (e) => errors.push(String(e)));
    page.on("console", (m) => m.type() === "error" && errors.push(m.text()));
    await page.addInitScript(fakeMic); await page.addInitScript(bends);
    await page.addInitScript((s) => {
        window.source = (midi) => ["20261215-105550_semi_voice_recognition_open-strings.wav", s.reduce((a, b) => (Math.abs(b.midi - midi) < Math.abs(a.midi - midi) ? b : a))];
        // La prova legge le stesse cose che riceve la pagina.
        const W = Worker;
        window.Worker = class extends W { postMessage(m, ...a) { if (m.clicks) window.clicks = m.clicks; super.postMessage(m, ...a); } constructor(...a) { super(...a); this.addEventListener("message", ({ data }) => { if (data.view) (window.views ??= []).push({ ...data.view, at: performance.now() }); }); } };
    }, sources);
    // Le abilità già acquisite prima di «una nota su ogni corda» e prima dei diesis.
    const known = { tastiera: 1, diesis: 2 }[process.argv.at(-1)] ?? 0;
    if (known) await page.addInitScript((everywhere) => {
        if (localStorage.getItem("fretta-web.progressi")) return;
        const d = Math.floor(Date.now() / 864e5) - 1, open = [64, 59, 55, 50, 45, 40], natural = [0, 2, 4, 5, 7, 9, 11];
        const ids = [6, 5, 4, 3, 2, 1].flatMap((s) => [`v${s}`, ...natural.map((n) => `${s}-${n}`)]).concat(everywhere ? natural.map((n) => `o-${n}`) : []);
        localStorage.setItem("fretta-web.progressi", ["fretta-web|1", ...ids.map((id) => `nota|${id}|1|${d + 3}|${d}|${d}:1:900`)].join("\n"));
    }, known === 2);
    const mute = process.argv.includes("muto"), rhythm = mute || process.argv.includes("ritmo");
    await page.addInitScript((level) => { window.CLICK = level; }, mute ? 0 : 0.05);
    if (rhythm) await page.addInitScript(() => { if (!localStorage.getItem("fretta-web.progressi")) { const d = Math.floor(Date.now() / 864e5) - 1; localStorage.setItem("fretta-web.progressi", ["fretta-web|1", ...[6, 5, 4, 3, 2, 1].map((s) => `nota|v${s}|1|${d + 3}|${d}|${d}:1:900`)].join("\n")); } });
    await page.goto(url + (process.argv[3]?.startsWith("en") ? "en/" : ""));
    await page.screenshot({ path: `${out}/sito.png` });
    await page.click(".open");
    await page.waitForSelector("#start");
    const shot = (name) => page.screenshot({ path: `${out}/${name}.png`, fullPage: false });
    await shot("percorso");
    const only = process.argv.find((a) => a.startsWith("solo="))?.slice(5), saved = () => page.evaluate(() => localStorage.getItem("fretta-web.progressi"));
    const before = await saved();
    if (only && !await page.isVisible(`[data-only=${only}]`)) await page.click(`details:has([data-only=${only}]) > summary`);
    await page.click(only ? `[data-only=${only}]` : "#start");
    const seen = new Set();
    const phrases = {}, line = {};
    let wrongAt = -1;
    let asked = 0, wrongDone = false, hintDone = false, unexpected = 0, n = 0, rounds = 0;
    const start = Date.now();
    for (;;) {
        await page.waitForFunction((k) => (window.views?.length ?? 0) > k, n, { timeout: 90000 });
        const v = await page.evaluate((k) => window.views[k], n++);
        if (!seen.has(v.phase)) { seen.add(v.phase); await page.waitForTimeout(120); await shot(`fase-${v.phase}`); }
        if (v.phase === "DONE") { console.log("fine:", JSON.stringify(v.summary)); break; }
        if (v.phase === "COUNT") {
            rounds++;
            // Il secondo giro è in anticipo, il quarto salta due note.
            const early = rounds === 2 ? -0.09 : 0, skip = rounds === 4 ? [2, 5] : [];
            await page.waitForFunction((r) => window.clicks?.round === r, v.round);
            await page.evaluate(({ v, early, skip, rounds }) => {
                const at = (beat) => clicks.frames[v.countIn] / 48000 + LATENCY + beat * 60 / v.item.bpm + early - 0.028;
                if (v.item.form === "scale") return v.item.targets.forEach((x, i) => pluck(rounds === 3 && i === 5 ? x.midi + 1 : x.midi, 60 / v.item.bpm / v.item.perBeat - 0.01, at(i / v.item.perBeat)));
                if (v.item.form === "changes") return v.item.bars.forEach((root, bar) => { const x = v.item.thirds.find((y) => y.root === root); if (!(rounds === 1 && bar === 2)) pluck(x.midi, 0.6, at(bar * 4)); pluck(57, 0.4, at(bar * 4 + 2)); });
                if (v.item.form === "improvise") return Array.from({ length: v.beats }, (_, b) => { if (!v.item.rests.includes(Math.floor(b / 4)) || rounds === 1 && b === 13) pluck(b >= v.beats - 6 ? v.item.targets.find((x) => x.interval === 0).midi : v.item.targets[b % 3].midi, 0.6, at(b)); });
                const per = v.item.perBeat, gap = 60 / v.item.bpm / per, midi = [64, 59, 55, 50, 45, 40][v.string - 1];
                for (let i = 0; i < v.beats * per; i++) if (!skip.includes(i)) pluck(midi, Math.min(0.9, gap - 0.01), clicks.frames[v.countIn] / 48000 + LATENCY + i * gap + early - 0.028);
            }, { v, early, skip, rounds });
            await page.waitForTimeout(v.leadMs + 300); await shot(`giro-${rounds}-conto`);
            continue;
        }
        if (v.phase === "NO_CLICK") { console.log(`giro ${rounds}: clic non sentito`); continue; }
        if (v.phase === "PLAYING") { await page.waitForTimeout(1500); await shot(`giro-${rounds}-suona`); continue; }
        if (v.phase === "ROUND") { console.log(`giro ${rounds}: ${v.item.id} corda ${v.string}`, v.clean, JSON.stringify(v.offsets), v.item.form ? JSON.stringify([v.wrong, v.driftMs, v.improvised]) : ""); await shot(`giro-${rounds}-fine`); continue; }
        if (v.chord) {
            const open = [64, 59, 55, 50, 45, 40], notes = v.chord.dots.map((d) => open[d.string - 1] + d.fret);
            const strum = (midis) => page.evaluate((m) => m.forEach((midi, i) => pluck(midi, 0.9, ctx.currentTime + 0.02 + i * 0.012)), midis);
            if (v.phase === "ASKING") {
                asked++;
                // Il primo accordo si aspetta; il secondo ha una nota sbagliata, il terzo è un altro accordo, al quinto manca una corda, il decimo si salta.
                if (asked === 1) continue;
                await page.waitForTimeout(asked === 4 ? 520 : 700);
                if (asked === 10) { await page.click("#skip"); continue; }
                await strum(asked === 2 ? [notes[0], notes[1] - 1, notes[2]] : asked === 3 ? [57, 60, 64] : asked === 5 ? notes.slice(1) : notes);
            } else if (v.phase === "HINT") { await page.waitForTimeout(500); await strum(notes); }
            else if (v.phase === "WRONG") {
                console.log(`accordo ${asked}:`, await page.textContent(".heard"));
                await shot(`accordo-${asked}`);
                if (![2, 3, 5].includes(asked)) unexpected++;
                await page.waitForTimeout(1500); await strum(notes);
            }
            continue;
        }
        if (v.run) {
            const name = `${v.item.id}-${v.phase}`;
            if (!seen.has(name) && (v.phase !== "ASKING" || v.run.step > 1)) { seen.add(name); await page.waitForTimeout(150); await shot(name); }
            const play = (list, gap = 0.45) => page.evaluate(({ list, gap }) => list.forEach((m, i) => pluck(m, gap - 0.03, ctx.currentTime + 0.05 + i * gap)), { list, gap });
            if (v.phase === "LISTEN") { asked++; phrases[JSON.stringify(v.run.targets)] ??= 0; continue; }
            if (v.item.form === "phrase" && v.phase === "ASKING" && v.run.answer.length === 0) {
                const key = JSON.stringify(v.run.targets), notes = v.run.targets.map((x) => x.midi);
                // La prima frase si sbaglia una volta, sull'ultima nota.
                await play(Object.keys(phrases).length === 1 && !phrases[key]++ ? [...notes.slice(0, -1), notes.at(-1) + 1] : notes, 0.6);
            }
            if (v.item.form === "line" && !line[v.answered] && (v.phase === "ASKING" || v.phase === "HINT")) {
                line[v.answered] = 1; asked++;
                const notes = v.item.targets.map((x) => x.midi);
                // Il primo esercizio ha una nota sbagliata a metà; poi si riprende da lì.
                if (v.answered === 0 && notes.length > 3) { wrongAt = 3; await play([...notes.slice(0, 3), notes[3] + 1]); } else await play(notes);
            }
            if (v.item.form === "line" && v.phase === "WRONG") {
                if (v.run.step !== wrongAt) { unexpected++; console.log("errore non voluto:", v.item.id, "passo", v.run.step, "sentita", v.run.heard); }
                await page.waitForTimeout(900);
                await play(v.item.targets.slice(v.run.step).map((x) => x.midi));
            }
            if (v.item.form === "bend" && (v.phase === "ASKING" || v.phase === "WRONG")) {
                asked++;
                // La nota di prima deve essersi spenta, come sulla corda vera.
                await page.waitForTimeout(v.run.step ? 2300 : 300);
                await page.evaluate(({ v }) => bendString(v.run.step === 0 ? v.item.goal.midi : v.item.from.midi, v.run.step === 0 ? 0 : v.answered === 0 && v.phase === "ASKING" ? v.item.semitones - 0.6 : v.item.semitones), { v });
                await page.waitForTimeout(700); await shot(`${v.item.id}-mentre-${v.run.step}`);
            }
            if (v.phase === "SKIPPED") { unexpected++; console.log("lasciato:", v.item.id); }
            continue;
        }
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
    if (only) console.log("progressi cambiati:", before !== await saved());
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
    console.log("senza rete:", await page.textContent("h1"), "/", await page.textContent("#start"), "/ salvati:", await page.evaluate(() => localStorage.getItem("fretta-web.progressi")?.split("\n").length ?? 0), "righe");
    console.log("errori della pagina:", errors);
    await browser.close();
})().catch((e) => { console.error(e); process.exit(1); });
