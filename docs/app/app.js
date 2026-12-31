import { blockSamples, click, overview, sampleRate } from "./core/core.mjs";
import { languages } from "./strings.js";
import { exercises } from "./exercises.js";
import { pluck } from "./guitar.js";
import { tunerScreen } from "./tuner.js";

const PROGRESS = "fretta-web.progressi";
const LANGUAGE = "fretta-web.lingua";

const app = document.getElementById("app");
const read = (key) => { try { return localStorage.getItem(key) ?? ""; } catch { return ""; } };
const write = (key, value) => { try { localStorage.setItem(key, value); return true; } catch { return false; } };
const today = () => dayOf(new Date());
/** Il numero del giorno dal 1970, secondo il calendario del telefono. */
const dayOf = (date) => Math.round(Date.UTC(date.getFullYear(), date.getMonth(), date.getDate()) / 864e5);
const dateOf = (day) => { const d = new Date(day * 864e5); return new Date(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()); };

let t;
function setLanguage() {
    const wanted = read(LANGUAGE) || (navigator.languages ?? [navigator.language]).map((l) => l.slice(0, 2)).find((l) => l in languages);
    const code = wanted in languages ? wanted : "en";
    t = languages[code];
    document.documentElement.lang = code;
}
setLanguage();

// ---------- Pezzi ----------

const icon = (path, size = 26, width = 2.2) => `<svg aria-hidden="true" width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="${width}" stroke-linecap="round" stroke-linejoin="round">${path}</svg>`;
const ICONS = {
    close: '<path d="M6 6l12 12M18 6L6 18"/>',
    settings: '<circle cx="12" cy="12" r="3.2"/><path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.2 2.2M16.2 16.2l2.2 2.2M18.4 5.6l-2.2 2.2M7.8 16.2l-2.2 2.2"/>',
    note: '<circle cx="9" cy="17" r="3"/><path d="M12 17V5l5 2"/>',
    fork: '<path d="M8 3v6a4 4 0 0 0 8 0V3M12 13v8"/>',
    grid: '<path d="M9 4v16M15 4v16M4 9h16M4 15h16"/>',
    metronome: '<path d="M9 4h6l3 16H6zM12 14l5-7"/>',
    path: '<path d="M4 18l5-6 4 3 7-9"/><circle cx="4" cy="18" r="1"/><circle cx="20" cy="6" r="1"/>',
    bars: '<path d="M6 20v-6M12 20V9M18 20V4"/>',
    down: '<path d="M6 9l6 6 6-6"/>',
    bend: '<path d="M4 18h7c5 0 5-6 5-12M12.5 9.5L16 6l3.5 3.5"/>',
    legato: '<path d="M4 14c3-8 13-8 16 0"/><circle cx="5" cy="17" r="2"/><circle cx="19" cy="17" r="2"/>',
    ear: '<path d="M7 10a5 5 0 0 1 10 0c0 4-4 4-4 8a2.5 2.5 0 0 1-4.5 1.5M10 10.5a2 2 0 0 1 4 0"/>',
    star: '<path d="M12 4l2.400 5.200 5.600.6-4.200 3.800 1.200 5.600L12 16.300 7 19.200l1.200-5.600L4 9.800l5.600-.6z"/>',
    chords: '<path d="M4 6h16M4 12h16M4 18h16"/><circle cx="9" cy="6" r="1.6"/><circle cx="14" cy="12" r="1.6"/><circle cx="9" cy="18" r="1.6"/>',
    check: '<path d="M5 13l4.5 4.5L19 7"/>',
    again: '<path d="M4 12a8 8 0 0 1 14-5l2 2M20 4v5h-5M20 12a8 8 0 0 1-14 5l-2-2M4 20v-5h5"/>',
};
const seconds = (ms) => t.seconds(Math.max(0.1, ms / 1000));
const chordNames = (item) => item.chords.map((c) => t.chordShort(t.notes[c.root], c.minor)).join(", ");
const itemName = (item) => (item.form ? screens.name(item) : item.chords ? t.itemChords(chordNames(item), item.lowest) : item.bpm ? t.itemBeat(item.perBeat, item.bpm) : item.everywhere ? t.itemEverywhere(t.notes[item.note]) : item.open ? t.itemOpen(openName(item)) : t.itemName(t.notes[item.note], item.string));
/** I due Mi a vuoto hanno bisogno di un nome diverso. */
const openName = (item) => t.notes[item.note] + (item.string === 6 ? ` ${t.lowE}` : item.string === 1 ? ` ${t.highE}` : "");
const OPEN = [64, 59, 55, 50, 45, 40];

/**
 * Colore e forma di ogni intervallo, per semitoni dalla tonica: qui e solo qui si decidono. Tinte chiare, perché il manico è scuro,
 * e lontane dal rosso delle note sbagliate. Maggiore e minore hanno lo stesso segno e un'etichetta diversa.
 */
const ROOT = { color: "#8ADBA6", shape: "circle" }, THIRD = { color: "#FFC24D", shape: "triangle" }, FIFTH = { color: "#8CCBFF", shape: "square" }, SEVENTH = { color: "#D3B5FF", shape: "diamond" }, OTHER = { color: "#D5DBE8", shape: "small" };
const INTERVALS = { 0: { ...ROOT, label: "1" }, 3: { ...THIRD, label: "♭3" }, 4: { ...THIRD, label: "3" }, 7: { ...FIFTH, label: "5" }, 10: { ...SEVENTH, label: "♭7" }, 11: { ...SEVENTH, label: "7" }, 2: { ...OTHER, label: "2" }, 5: { ...OTHER, label: "4" }, 9: { ...OTHER, label: "6" } };
const SHAPES = {
    circle: () => '<circle r="14.5"/>',
    triangle: () => '<path d="M0 -17L17.5 13H-17.5Z"/>',
    diamond: () => '<path d="M0 -17.5L17.5 0L0 17.5L-17.5 0Z"/>',
    small: () => '<circle r="10.5"/>',
    square: () => '<rect x="-13" y="-13" width="26" height="26" rx="3"/>',
};

/**
 * Un segno sul manico: una nota da suonare, un intervallo se c'è [interval], o una nota sbagliata, bianca e tratteggiata di rosso.
 * [at] elenca i momenti in cui si suona, per i giri a tempo; con [now] ha intorno un anello.
 */
function mark(x, y, { label, wrong, interval, at, now }) {
    const { color, shape } = INTERVALS[interval] ?? ROOT, text = INTERVALS[interval]?.label ?? label;
    return `<g transform="translate(${x} ${y})" class="mark ${now ? "now" : ""}" ${at ? `data-at="${at.join(" ")}"` : ""}><circle class="ring" r="19"/><g fill="${wrong ? "#FFF" : color}" stroke="${wrong ? "#C8371B" : "#FFF"}" stroke-width="2.4" stroke-linejoin="round" ${wrong ? 'stroke-dasharray="4 3"' : ""}>${SHAPES[wrong ? "circle" : shape]()}</g><text y="${shape === "triangle" && !wrong ? 8 : 4.5}" text-anchor="middle" font-size="${shape === "small" || interval === undefined ? 12.5 : 14}" font-weight="700" fill="${wrong ? "#9C2710" : "#17233F"}">${text}</text></g>`;
}

/** Il manico fino al tasto 12, con la corda 1 in alto. dots: { string, fret, label, wrong, interval }. names: che cosa si legge accanto alle corde. zone: [primo, ultimo] tasto, se si suona solo lì. */
function neck(string, dots, names = t.stringNames, zone = null) {
    const left = 34, top = 8, row = 30, fret = 23.2, nut = left + 24;
    const y = (s) => top + 15 + (s - 1) * row, x = (f) => (f === 0 ? left + 12 : nut + (f - 0.5) * fret);
    let s = `<rect x="${left}" y="${top}" width="${24 + 12 * fret + 4}" height="${6 * row}" rx="16" fill="#22315C"/>`;
    const marked = [string].flat();
    for (const n of zone ? [] : marked) if (n) s += `<rect x="${left}" y="${y(n) - 15}" width="${24 + 12 * fret + 4}" height="30" fill="#FFF" fill-opacity=".16"/>`;
    if (zone) {
        // La parte che serve è chiara e bordata di giallo; il resto del manico resta scuro.
        const from = zone[0] === 0 ? left + 2 : x(zone[0]) - fret / 2, to = x(zone[1]) + fret / 2;
        s += `<rect x="${from}" y="${y(Math.min(...marked)) - 15}" width="${to - from}" height="${30 * marked.length}" rx="8" fill="#FFF" fill-opacity=".24" stroke="#FFB938" stroke-width="3"/>`;
    }
    for (let f = 0; f < 12; f++) s += `<path d="M${nut + f * fret} ${top}v${6 * row}" stroke="#8C9CCB" stroke-width="${f === 0 ? 5 : 1.6}"/>`;
    for (let n = 1; n <= 6; n++) {
        s += `<path d="M${left} ${y(n)}h${24 + 12 * fret + 4}" stroke="#C9D3EA" stroke-width="${1 + n * 0.45}"/>`;
        s += `<text x="${left - 8}" y="${y(n) + 5}" text-anchor="end" font-size="14" ${marked.includes(n) ? 'font-weight="700" fill="#17233F"' : 'fill="#55607A"'}>${names[n - 1]}</text>`;
    }
    for (const f of [0, 3, 5, 7, 9, 12]) s += `<text x="${x(f)}" y="${top + 6 * row + 18}" text-anchor="middle" font-size="14" font-weight="600" fill="#55607A">${f}</text>`;
    for (const d of dots) s += mark(x(d.fret), y(d.string), d);
    return `<svg class="neck" viewBox="0 0 346 212" aria-hidden="true">${s}</svg>`;
}

const say = (text) => { document.getElementById("live").textContent = text; };

// ---------- Percorso e Progressi ----------

let tab = "path";

function home(error = "") {
    tuner.stop();
    const data = overview(read(PROGRESS), today());
    app.className = "home";
    app.innerHTML = `
        <header class="top"><h1>${t.tabs[tab]}</h1><button class="icon-button" id="settings" aria-label="${t.settings}">${icon(ICONS.settings)}</button></header>
        <main class="scroll">${error ? `<p class="error" role="alert">${error}</p>` : ""}${tab === "path" ? path(data) : tab === "tuner" ? tuner.html() : progress(data)}</main>
        ${tab === "path" ? startButton(data) : ""}
        <nav>${["path", "tuner", "progress"].map((id) => `<button data-tab="${id}" ${id === tab ? 'aria-current="page"' : ""}>${icon({ path: ICONS.path, tuner: ICONS.fork, progress: ICONS.bars }[id], 24)}${t.tabs[id]}</button>`).join("")}</nav>`;
    app.querySelectorAll("[data-tab]").forEach((b) => { b.onclick = () => { tab = b.dataset.tab; home(); scrollTo(0, 0); }; });
    app.querySelector("#settings").onclick = () => { tuner.stop(); settings(); };
    if (tab === "tuner") tuner.start();
    const start = app.querySelector("#start");
    if (start) start.onclick = () => begin(start);
    app.querySelectorAll("details").forEach((d) => { d.ontoggle = () => openLevels[d.open ? "add" : "delete"](Number(d.dataset.level)); });
    app.querySelectorAll("[data-only]").forEach((b) => { b.onclick = () => begin(b, b.dataset.only); });
}

const playedToday = (data) => data.lessons.some((l) => l.day === today());

function startButton(data) {
    return playedToday(data)
        ? `<div class="start"><p class="muted">${t.dayDone}</p><button class="main-button quiet" id="start">${t.anotherLesson}</button></div>`
        : `<div class="start"><button class="main-button" id="start">${t.startLesson}</button></div>`;
}

const skillName = (s) => (s.id.startsWith("CHORDS") ? t.chordSkill(t.skills[s.id]) : t.skills[s.id]);
const LEVEL_ICONS = [ICONS.chords, ICONS.grid, ICONS.metronome, ICONS.grid, ICONS.path, ICONS.bend, ICONS.legato, ICONS.ear, ICONS.star];
/** I livelli aperti nel Percorso: all'inizio solo quello a cui si è arrivati, poi quelli che si toccano. */
let openLevels = null;
const level = (n, symbol, title, small, inside) => `<details data-level="${n}" ${openLevels.has(n) ? "open" : ""}><summary class="level"><span class="badge">${icon(symbol)}</span><div><p>${small}</p><h2>${title}</h2></div><span class="turn">${icon(ICONS.down, 26, 2.5)}</span></summary>${inside}</details>`;
const bars = (fraction) => `<div class="bars" aria-hidden="true">${[1, 2, 3, 4].map((n) => `<i class="${fraction * 4 >= n - 0.001 || (n === 1 && fraction > 0) ? "on" : ""}"></i>`).join("")}</div>`;

function path(data) {
    const next = data.skills.find((s) => s.level && s.open && !s.acquired);
    openLevels ??= new Set([next?.level ?? 1]);
    const cards = (n) => data.skills.filter((s) => s.level === n).map((s) => {
        const status = !s.open ? t.lockedAfter[s.id] ?? t.after(t.skills[s.after]) : !s.started ? t.nextNew : s.acquired || s.due <= today() ? t.reviewIn(s.due - today()) : t.inProgress;
        return `<div class="card skill ${s.open ? "" : "locked"} ${s === next ? "current" : ""}"><span class="badge">${icon(s.id === "OPEN_STRINGS" ? ICONS.fork : LEVEL_ICONS[s.level])}</span><div><h3>${t.skills[s.id]}</h3><p>${status}</p>${bars(s.fraction)}</div><button class="try" data-only="${s.id}" aria-label="${(s.open ? t.practiseLabel : t.tryLabel)(skillName(s))}">${s.open ? t.practise : t.tryIt}</button></div>`;
    }).join("");
    return t.levelNames.map((name, i) => level(i + 1, i === 0 ? ICONS.note : LEVEL_ICONS[i + 1], name, t.level(i + 1), cards(i + 1))).join("")
        + level(0, ICONS.chords, t.chordsTitle, t.sidePath, `<p class="muted">${t.chordsText}</p>${cards(0)}`);
}

function progress(data) {
    const now = new Date();
    const first = new Date(now.getFullYear(), now.getMonth(), 1), count = new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate();
    const played = new Set(data.days);
    const month = Array.from({ length: count }, (_, i) => played.has(dayOf(first) + i));
    const lessons = data.lessons.filter((l) => l.score !== null && l.score !== undefined).slice(-8).reverse();
    const weak = data.skills.flatMap((s) => s.items).filter((i) => i.weak);
    const timed = Object.entries(Object.groupBy(data.skills.flatMap((s) => s.items).filter((i) => i.ms && !i.open && !i.bpm && !i.chords && !i.form), (i) => (i.everywhere ? "0" : i.string))).reverse();
    const beats = data.skills.filter((s) => s.level === 2 && s.items.some((i) => i.ms));
    return `
        <section class="card"><h2>${t.daysTitle(month.filter(Boolean).length)}</h2><p class="muted">${t.month(now)}</p>
            <div class="calendar" aria-hidden="true">${month.map((on, i) => `<span class="${on ? "on" : ""}">${i + 1}</span>`).join("")}</div></section>
        <section class="card"><h2>${t.abilities}</h2>${data.skills.filter((s, i) => s.started || i === 0).map((s) => `<div class="ability"><b>${skillName(s)}</b><span>${!s.started ? t.notStarted : s.due <= today() ? t.reviewToday : s.acquired ? t.acquired : t.inProgress.toLowerCase()}</span><div class="meter"><i style="width:${s.fraction * 100}%"></i></div></div>`).join("")}</section>
        <section class="card"><h2>${t.timesTitle}</h2><p class="muted">${timed.length ? t.timesText : t.timesEmpty}</p>
            ${timed.map(([string, items]) => `<h3 class="muted" style="font-size:16px;margin-top:12px">${string === "0" ? t.skills.EVERYWHERE : t.stringTitle(string)}</h3><div class="times">${items.map((i) => `<div><b>${t.notes[i.note]}</b>${seconds(i.ms)}${i.firstMs ? `<br><span class="muted">${t.before(seconds(i.firstMs))}</span>` : ""}</div>`).join("")}</div>`).join("")}</section>
        ${beats.length ? `<section class="card"><h2>${t.beatsTitle}</h2><p class="muted">${t.beatsText}</p>${beats.map((s) => `<h3 class="muted" style="font-size:16px;margin-top:12px">${t.skills[s.id]}</h3><div class="times">${s.items.filter((i) => i.ms).map((i) => `<div><b>${i.bpm}</b>${t.milliseconds(i.ms)}</div>`).join("")}</div>`).join("")}</section>` : ""}
        ${lessons.length ? `<section class="card"><h2>${t.lessonsTitle}</h2><table><thead><tr><th></th><th>${t.score}</th><th>${t.time}</th></tr></thead><tbody>${lessons.map((l) => `<tr><td>${t.date(dateOf(l.day))}</td><td>${l.score}</td><td>${l.ms ? seconds(l.ms) : ""}</td></tr>`).join("")}</tbody></table></section>` : ""}
        ${weak.length ? `<section class="card"><h2>${t.calmTitle}</h2><p class="muted">${weak.map(itemName).map((name, i) => (i ? name.replace(/^(Il|La|Una|Due|One|Two|The) /, (word) => word.toLowerCase()) : name)).join(", ")}</p></section>` : ""}`;
}

function settings() {
    const dialog = document.createElement("dialog");
    const chosen = read(LANGUAGE);
    dialog.innerHTML = `<form method="dialog"><h2>${t.settings}</h2><fieldset><legend>${t.language}</legend>${[["", t.automatic], ["it", "Italiano"], ["en", "English"]].map(([value, label]) => `<label><input type="radio" name="language" value="${value}" ${value === chosen ? "checked" : ""}>${label}</label>`).join("")}</fieldset><button class="main-button">${t.done}</button></form>`;
    dialog.onchange = ({ target }) => { write(LANGUAGE, target.value); };
    dialog.onclose = () => { dialog.remove(); setLanguage(); home(); };
    document.body.append(dialog);
    dialog.showModal();
}

// ---------- Lezione ----------

let lesson = null; // { worker, audio, stream, lock, view }

/** La lezione di oggi, o una sola abilità se c'è [only]. */
async function begin(button, only) {
    button.disabled = true;
    try {
        const mic = await openMic();
        const worker = new Worker("worker.js", { type: "module" });
        lesson = { ...mic, worker, only, view: null };
        worker.onmessage = ({ data }) => {
            if (data.view) show(data);
            else {
                app.style.setProperty("--loud", Math.max(0, Math.min(1, (data.loudness - 6) / 40)));
                screens.bend(data.bent);
            }
        };
        worker.onerror = () => leave(t.errors.other);
        worker.postMessage({ start: { saved: read(PROGRESS), today: today(), only } });
        connect();
    } catch (error) {
        home(errorText(error));
    }
}

const errorText = (error) => t.errors[{ unsupported: "unsupported", NotAllowedError: "denied", NotFoundError: "missing" }[error.name] ?? "other"];

/** Accende il microfono senza i filtri pensati per la voce, che rovinano la chitarra. */
async function openMic() {
    if (!navigator.mediaDevices?.getUserMedia || !globalThis.AudioWorkletNode) throw Object.assign(new Error(), { name: "unsupported" });
    const audio = new AudioContext({ sampleRate: sampleRate(), latencyHint: "interactive" });
    let stream;
    try {
        stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false, channelCount: 1 } });
        await audio.resume();
        await audio.audioWorklet.addModule("mic.js");
        const node = new AudioWorkletNode(audio, "mic", { numberOfOutputs: 0, channelCount: 1, channelCountMode: "explicit", processorOptions: { block: blockSamples() } });
        audio.createMediaStreamSource(stream).connect(node);
        const lock = await navigator.wakeLock?.request("screen").catch(() => null);
        return { audio, stream, node, lock };
    } catch (error) {
        closeMic({ audio, stream });
        throw error;
    }
}

function closeMic({ audio, stream, lock }) {
    if (audio) audio.onstatechange = null;
    stream?.getTracks().forEach((track) => { track.onended = null; track.stop(); });
    if (audio && audio.state !== "closed") audio.close();
    lock?.release().catch(() => {});
}

function connect() {
    const { audio, stream, node, worker } = lesson;
    const channel = new MessageChannel();
    worker.postMessage({ port: channel.port1 }, [channel.port1]);
    node.port.postMessage(channel.port2, [channel.port2]);
    stream.getAudioTracks()[0].onended = interrupted;
    audio.onstatechange = () => { if (audio.state !== "running") interrupted(); };
}

/** Suona i clic del giro e dice alla lezione quando partono: li ritroverà nel microfono. */
function playClicks({ round, leadMs, item, countIn, beats, audible }) {
    const { audio, worker } = lesson;
    const rate = audio.sampleRate, gap = (rate * 60) / item.bpm;
    const first = Math.round((audio.currentTime + leadMs / 1000) * rate);
    const sound = click();
    const buffer = audio.createBuffer(1, sound.length, rate);
    buffer.copyToChannel(Float32Array.from(sound), 0);
    const frames = Float64Array.from({ length: countIn + beats }, (_, i) => Math.round(first + i * gap));
    const sources = Array.from(frames).filter((_, i) => i < countIn || audible[i - countIn]).map((frame) => {
        const source = new AudioBufferSourceNode(audio, { buffer });
        source.connect(audio.destination);
        source.start(frame / rate);
        return source;
    });
    lesson.clicks = { round, sources };
    worker.postMessage({ clicks: { round, frames } });
    const draw = () => {
        if (lesson?.clicks?.round !== round) return;
        // Ciò che si vede segue ciò che si sente, non ciò che si è mandato all'altoparlante.
        const part = Math.floor((((audio.currentTime - (audio.outputLatency || 0)) * rate - first) / gap) * item.perBeat);
        if (part !== lesson.clicks.part) { lesson.clicks.part = part; showBeat(part, lesson.view); }
        requestAnimationFrame(draw);
    };
    draw();
}

/** Suona la frase da ripetere, una volta per ogni [plays]. */
function playPhrase({ run, phase }) {
    if (!run?.sounds || phase !== "LISTEN" && phase !== "WRONG") return;
    const { audio } = lesson, key = JSON.stringify([run.targets.map((n) => n.midi), run.plays]);
    if (lesson.phrase === key) return;
    lesson.phrase = key;
    let at = audio.currentTime + run.leadMs / 1000;
    for (const phrase of run.sounds) {
        for (const midi of phrase) {
            pluck(audio, midi, at, run.noteMs / 1000);
            at += run.noteMs / 1000;
        }
        at += run.gapMs / 1000;
    }
}

function stopClicks() {
    lesson?.clicks?.sources.forEach((source) => source.stop());
    if (lesson) lesson.clicks = null;
}

/** [part] conta le note, non i battiti: con due note per battito va veloce il doppio. */
function showBeat(part, { item, countIn, audible }) {
    const beat = Math.floor(part / item.perBeat), playing = beat - countIn;
    app.querySelectorAll("[data-at]").forEach((dot) => dot.classList.toggle("now", dot.dataset.at.split(" ").includes(String(part - countIn * item.perBeat))));
    screens.beat(item, playing);
    const number = app.querySelector("#beat");
    if (!number || beat < 0) return;
    number.textContent = (beat % 4) + 1;
    app.querySelector("#beat-text").textContent = screens.beatText(item, playing) ?? (beat < countIn ? t.roundListen : audible[playing] === false && item.quiet !== 3 ? t.quietAlone : t.roundPlay);
    app.querySelector(".beat").classList.toggle("on", beat >= countIn);
    app.querySelectorAll(".beats i").forEach((dot, i) => dot.classList.toggle("on", i <= beat - countIn));
}

/** Una telefonata, un'altra app, lo schermo spento: la lezione resta com'è finché la si riprende. */
function interrupted() {
    if (!lesson || lesson.stopped || lesson.view?.phase === "DONE") return;
    lesson.stopped = true;
    stopClicks();
    closeMic(lesson);
    app.className = "lesson";
    app.innerHTML = `<main class="body center"><img src="geco-fermo.svg" alt="" width="200" height="200"><h1>${t.stoppedTitle}</h1><p>${t.stoppedText}</p></main><div class="buttons"><button class="main-button" id="resume">${t.resume}</button><button class="main-button quiet" id="leave">${t.leave}</button></div>`;
    app.querySelector("#leave").onclick = () => leave();
    app.querySelector("#resume").onclick = async ({ currentTarget }) => {
        currentTarget.disabled = true;
        try {
            Object.assign(lesson, await openMic(), { stopped: false });
            lesson.worker.postMessage({ restart: true });
            connect();
        } catch (error) { leave(errorText(error)); }
    };
}
document.addEventListener("visibilitychange", () => {
    if (document.hidden) { tuner.stop(); interrupted(); } else if (tab === "tuner" && !lesson && !document.querySelector("dialog")) tuner.start();
});

function leave(error) {
    if (lesson) {
        closeMic(lesson);
        lesson.worker.terminate();
        lesson = null;
    }
    home(error);
    scrollTo(0, 0);
}

function show({ view, saved }) {
    if (!lesson) return;
    lesson.view = view;
    const stored = view.trial || view.answered === 0 || write(PROGRESS, saved);
    if (lesson.stopped) return;
    const counting = view.phase === "COUNT" || view.phase === "PLAYING";
    if (!counting) stopClicks();
    if (view.phase === "DONE") {
        closeMic(lesson);
        return end(view.summary, stored);
    }
    const first = app.className !== "lesson";
    // Le note già suonate di un esercizio in corso contano subito.
    const filled = ((view.answered + view.inside) / view.total) * 12;
    app.className = "lesson";
    app.innerHTML = `
        <header class="lesson-top"><button class="icon-button" id="close" aria-label="${t.close}">${icon(ICONS.close, 26, 2.6)}</button>
            <div class="steps" role="img" aria-label="${t.progressLabel(Math.min(view.answered + 1, view.total), view.total)}">${Array.from({ length: 12 }, (_, i) => `<i style="--fill:${Math.max(0, Math.min(1, filled - i)) * 100}%"></i>`).join("")}</div></header>
        ${(view.item?.chords && CHORD_SCREENS[view.phase] || screens.of(view) || SCREENS[view.phase])(view)}`;
    app.querySelector("#close").onclick = () => leave();
    const skip = app.querySelector("#skip");
    if (skip) skip.onclick = () => lesson.worker.postMessage({ skip: true });
    const again = app.querySelector("#again");
    if (again) again.onclick = () => lesson.worker.postMessage({ again: true });
    playPhrase(view);
    if (counting) {
        if (lesson.clicks?.round !== view.round) { stopClicks(); playClicks(view); }
        else showBeat(lesson.clicks.part, view);
    }
    if (first) scrollTo(0, 0);
    say([...app.querySelectorAll("[data-say]")].map((e) => e.textContent).join(". "));
}

const WAVE = `<span class="wave" aria-hidden="true">${[0.35, 0.6, 1, 0.7, 0.85, 0.5, 0.65].map((k) => `<i style="--k:${k}"></i>`).join("")}</span>`;
const foot = (text) => `<footer class="foot">${WAVE}<span>${text}</span></footer>`;
/** Le note tra due naturali hanno due nomi: la domanda ne sceglie uno, e la lezione usa quello. */
const names = () => (lesson?.view?.flat ? t.flats : t.notes);
const label = (item) => names()[item.note];
const dotsOf = (item) => item.frets.map((fret) => ({ string: item.string, fret, label: label(item) }));
const twoNames = (item) => (t.notes[item.note] === t.flats[item.note] ? "" : t.sameNote(t.notes[item.note], t.flats[item.note]));
const found = (view) => (view.steps ?? []).slice(0, view.step).flatMap(dotsOf);
const title = ({ item }) => (item.open ? t.askOpen : t.askString(item.string));
const bigNote = ({ item }) => `<div class="note" data-say>${label(item)}${item.open && (item.string === 6 || item.string === 1) ? `<small>${item.string === 6 ? t.lowE : t.highE}</small>` : ""}</div>`;
const where = (item) => (item.open ? t.hintOpen(openName(item), item.string) : t.hintFret(label(item), item.string, item.frets) + twoNames(item));

// Finché si cerca una corda a vuoto, accanto alle corde ci sono i numeri: i nomi sarebbero la risposta.
const question = (view, dots, text = "") => `
    <main class="body"><p class="kind">${view.trial ? t.trialKind : t.kinds[view.kind]}${view.steps ? `. ${t.askEverywhere(view.step + 1, view.steps.length)}` : ""}</p><h1 class="ask" data-say>${title(view)}</h1>${bigNote(view)}
        ${view.item.open && !dots.length ? neck(0, [], [1, 2, 3, 4, 5, 6]) : neck(view.item.string, [...found(view), ...dots])}${text ? `<p class="explain">${text}</p>` : ""}</main>`;

const SCREENS = {
    SILENCE: () => `<main class="body center"><img src="geco.svg" alt="" width="220" height="220"><h1 data-say>${t.quietTitle}</h1><p>${t.quietText}</p></main><footer class="foot"><span>${t.quietFoot}</span></footer>`,
    ASKING: (view) => question(view, [], view.kind === "NEW" ? t.newTip : "") + foot(t.listening),
    HINT: (view) => question(view, dotsOf(view.item), `<span data-say>${where(view.item)}</span>`) + foot(t.playToGoOn(label(view.item))),
    RIGHT: (view) => question(view, dotsOf(view.item)) + `<footer class="foot right"><span class="tick">${icon(ICONS.check, 30, 3)}</span><div><h2 data-say>${t.right}</h2>${view.answered < view.total ? t.rightNext : t.rightLast}</div>${view.ms && !view.item.open ? `<span class="time">${seconds(view.ms)}</span>` : ""}</footer>`,
    SKIPPED: (view) => question(view, dotsOf(view.item), where(view.item)) + `<footer class="foot"><div><h2 data-say>${t.skipped}</h2>${t.skippedText}</div></footer>`,
    COUNT: round, PLAYING: round,
    ROUND: roundEnd,
    NO_CLICK: () => `<main class="body center"><img src="geco-fermo.svg" alt="" width="200" height="200"><h1 data-say>${t.noClick}</h1><p data-say>${t.noClickText}</p></main>${foot(t.listening)}`,
    PAUSED: () => `<main class="body center"><img src="geco-fermo.svg" alt="" width="200" height="200"><h1 data-say>${t.paused}</h1><p>${t.pausedText}</p></main>${foot(t.listening)}`,
    WRONG: wrong,
};

// ---------- Accordi ----------

const chordName = (c) => t.chord(t.notes[c.root], c.minor);
const chordDots = (c) => c.dots.map((d) => ({ ...d, interval: (d.note - c.root + 12) % 12 }));
/** Sotto il manico, che cosa vuol dire ogni segno e che nota è. */
const legend = (c) => `<div class="legend">${chordDots(c).sort((a, b) => a.interval - b.interval).map((d) => `<div><svg aria-hidden="true" width="34" height="34" viewBox="-20 -20 40 40">${mark(0, 0, d)}</svg><span><b>${t.notes[d.note]}</b>${t.intervals[d.interval]}</span></div>`).join("")}</div>`;

/** I quattro accordi in fila, così si vede già quello che viene dopo; poi il nome grande di quello da suonare. */
const chord = (view, dots, text) => `
    <main class="body"><p class="kind">${view.trial ? t.trialKind : t.kinds[view.kind]}</p>
        <div class="chords">${view.item.chords.map((c, i) => `<span class="${i < view.step ? "done" : i === view.step ? "now" : ""}">${t.chordShort(t.notes[c.root], c.minor)}</span>`).join("")}</div>
        <h1 class="chord" data-say>${chordName(view.chord)}</h1><p class="where">${t.askChord(view.item.lowest, view.item.lowFret, view.item.highFret)}</p>
        ${neck([0, 1, 2].map((i) => view.item.lowest - i), dots, t.stringNames, [view.item.lowFret, view.item.highFret])}${dots.length ? legend(view.chord) : ""}${text ? `<p class="explain">${text}</p>` : ""}</main>`;
const chordFoot = (text) => `<footer class="foot">${WAVE}<span>${text}</span><button class="try" id="skip">${t.skip}</button></footer>`;

function chordWrong(view) {
    const off = view.gaps.map((gap, i) => ({ gap, string: view.item.lowest - i })).filter((x) => x.gap);
    // Una nota sola fuori posto si può dire quale; altrimenti si dice che accordo si è sentito.
    const one = off.length === 1 && Math.abs(off[0].gap) <= 2 ? off[0] : null;
    const [heading, detail] = view.missing ? [t.chordMissing, t.chordMissingText]
        : view.sameNotes ? [t.chordElsewhere, t.chordElsewhereText]
        : one ? [t.chordString(one.string, t.gap(one.gap).replace(/^./, (c) => c.toLowerCase())), ""]
        : view.heardChord ? [t.chordHeard(chordName(view.heardChord)), ""] : [t.chordOther, ""];
    const dot = one && !view.missing ? view.chord.dots.filter((d) => d.string === one.string).map((d) => ({ string: d.string, fret: d.fret + one.gap, label: t.notes[(d.note + one.gap + 12) % 12], wrong: true })) : [];
    return chord(view, [...chordDots(view.chord), ...dot], `<b class="heard" data-say>${heading}</b>${detail}`) + chordFoot(t.playToGoOn(chordName(view.chord)));
}

const CHORD_SCREENS = {
    ASKING: (view) => chord(view, [], view.kind === "NEW" && view.step === 0 ? t.chordTip : "") + chordFoot(t.listening),
    HINT: (view) => chord(view, chordDots(view.chord), t.chordHint) + chordFoot(t.playToGoOn(chordName(view.chord))),
    WRONG: chordWrong,
    RIGHT: (view) => chord(view, chordDots(view.chord), "") + `<footer class="foot right"><span class="tick">${icon(ICONS.check, 30, 3)}</span><div><h2 data-say>${t.right}</h2>${view.step < view.item.chords.length - 1 ? t.chordNext : view.typicalMs ? t.changeTime(seconds(view.typicalMs)) : view.answered < view.total ? t.rightNext : t.rightLast}</div></footer>`,
    SKIPPED: (view) => chord(view, chordDots(view.chord), "") + `<footer class="foot"><div><h2 data-say>${t.skipped}</h2>${view.answered < view.total ? t.skippedText : t.rightLast}</div></footer>`,
};

function round({ trial, kind, item, string, beats, audible }) {
    const note = openName({ string, note: OPEN[string - 1] % 12 });
    return `<main class="body"><p class="kind">${trial ? t.trialKind : t.kinds[kind]}</p><h1 class="ask" data-say>${t.roundTitle(note, string)}</h1>
        <p class="how"><b data-say>${t.roundHow(item.perBeat)}</b>${t.roundTempo(item.bpm)}</p>
        <div class="beat"><b id="beat" aria-hidden="true">${icon(ICONS.metronome, 84, 1.8)}</b><span id="beat-text">${t.roundWait}</span></div>
        <div class="beats" aria-hidden="true">${audible.map((on) => `<i class="${on ? "" : "mute"}"></i>`).join("")}</div>
        ${item.quiet ? `<p class="explain">${t.quietHow[item.quiet - 1]}</p>` : kind === "NEW" ? `<p class="explain">${t.roundTip}</p>` : ""}${neck(string, [{ string, fret: 0, label: t.notes[OPEN[string - 1] % 12] }])}</main>`;
}

function roundEnd(view) {
    const { offsets, clean, early, late, missed } = view, total = offsets.length;
    const heading = clean ? t.inTime : missed >= early + late ? t.missed(total - missed, total) : early > 2 * late ? t.early : late > 2 * early ? t.late : t.uneven;
    const next = view.answered < view.total ? t.roundNext : t.rightLast;
    return `<main class="body middle"><p class="kind">${t.itemBeat(view.item.perBeat, view.item.bpm)}</p><h1 class="ask" data-say>${heading}</h1>
        ${chart(view)}<p class="explain">${t.roundCount(total - early - late - missed, total)}${missed ? t.missedNote : ""}</p></main>
        ${clean ? `<footer class="foot right"><span class="tick">${icon(ICONS.check, 30, 3)}</span><div>${next}</div></footer>` : `<footer class="foot"><div>${next}</div></footer>`}`;
}

/** Una colonna per nota: la fascia verde è il battito, sopra chi arriva prima, sotto chi arriva dopo. */
function chart({ offsets, windowMs, wrong, audible, item }) {
    const left = 66, width = 276, middle = 110, most = 160, scale = 92 / most, band = windowMs * scale;
    const step = width / offsets.length, radius = Math.min(10, step * 0.4);
    let s = `<rect x="${left}" y="${middle - band}" width="${width}" height="${2 * band}" rx="10" fill="#D5F2E8"/><path d="M${left} ${middle}h${width}" stroke="#0A5748" stroke-width="1.6" stroke-dasharray="3 5"/>`;
    for (const [y, text] of [[30, t.chart.early], [middle + 5, t.chart.inTime], [200, t.chart.late]]) s += `<text x="0" y="${y}" font-size="15" font-weight="600" fill="#55607A">${text}</text>`;
    // Dove il clic taceva la colonna è più scura.
    if (item.form === "quiet") audible.forEach((on, i) => { if (!on) s += `<rect x="${left + i * step}" y="14" width="${step}" height="192" fill="#17233F" fill-opacity=".1"/>`; });
    // Una nota mancata è un buco nell'elenco, che forEach salterebbe.
    [...offsets].forEach((offset, i) => {
        const x = left + (i + 0.5) * step;
        if (offset == null) { s += `<path d="M${x - 6} ${middle}h12" stroke="#55607A" stroke-width="4" stroke-linecap="round"/>`; return; }
        const y = middle + Math.max(-most, Math.min(most, offset)) * scale, good = Math.abs(offset) <= windowMs && wrong[i] == null;
        if (wrong[i] != null) { s += `<path d="M${x - 6} ${y - 6}l12 12M${x + 6} ${y - 6}l-12 12" stroke="#C8371B" stroke-width="4" stroke-linecap="round"/>`; return; }
        s += `<circle cx="${x}" cy="${y}" r="${radius}" fill="${good ? "#8ADBA6" : "#FF8A70"}" stroke="#17233F" stroke-width="1.8" ${good ? "" : 'stroke-dasharray="3 2.4"'}/>`;
    });
    return `<svg class="neck" viewBox="0 0 346 220" aria-hidden="true">${s}</svg>`;
}

function wrong(view) {
    const { item, heard, gap } = view;
    const heardNote = names()[heard % 12];
    let heading, detail = "", dot = null;
    if (item.open) {
        const string = OPEN.indexOf(heard) + 1;
        heading = heard % 12 === item.note ? t.otherOctave : t.otherString;
        if (string) {
            detail = t.heardOpen(openName({ string, note: heard % 12 }), string);
            dot = { string, fret: 0, label: heardNote, wrong: true };
        }
    } else {
        const fret = heard - item.openMidi;
        heading = Math.abs(gap) <= 12 ? t.gap(gap) : t.otherString;
        if (fret >= 0 && fret <= 12) {
            detail = t.heardFret(heardNote, fret);
            dot = { string: item.string, fret, label: heardNote, wrong: true };
        }
    }
    return `<main class="body"><h1 class="ask" data-say>${heading}</h1>
        <div class="pair"><div class="played">${t.played}<b>${heardNote}</b></div><div class="wanted">${t.wanted}<b>${label(item)}</b></div></div>
        ${neck(item.string, [...dotsOf(item), ...(dot ? [dot] : [])])}<p class="explain" data-say>${where(item)}${detail}</p></main>${foot(t.playToGoOn(label(item)))}`;
}

function end(s, stored) {
    const trial = lesson.view.trial, title = trial ? t.trialTitle : lesson.only ? t.practiceTitle : t.endTitle;
    const { result, previous } = s;
    const card = [];
    if (s.improved) {
        const { item, ms, beforeMs } = s.improved, name = itemName(item);
        if (item.form || item.chords) card.push([ICONS.path, t.improvedRound(name), t.improvedExtra]);
        else if (item.bpm) card.push([ICONS.metronome, ms ? t.improvedCloser(name) : t.improvedRound(name), ms ? t.improvedBeat(ms, beforeMs) : t.improvedRoundText]);
        else card.push([ICONS.grid, ms ? t.improvedFaster(name) : t.improvedClean(name), ms ? t.improvedTimes(seconds(ms), seconds(beforeMs)) : t.improvedCleanText]);
    }
    if (s.review && !trial) card.push([ICONS.again, (s.review.bpm || s.review.form || s.review.chords ? t.reviewRound : t.reviewTomorrow)(itemName(s.review)), t.reviewText]);
    const box = (name, value, before) => `<div class="card"><p class="muted">${name}</p><div class="big">${value}</div>${before ? `<p class="muted">${t.lastTime(before)}</p>` : ""}</div>`;
    app.innerHTML = `<main class="body center"><img src="geco.svg" alt="" width="220" height="220"><h1 data-say>${title}</h1>${trial ? `<p>${t.trialText}</p>` : ""}<p>${[s.notes && t.endClean(s.clean, s.notes), s.rounds && t.endRounds(s.cleanRounds, s.rounds), s.extras && t.endExtras(s.cleanExtras, s.extras)].filter(Boolean).join("<br>")}</p>
        ${result.score != null ? `<div class="scores">${box(t.score, result.score, previous?.score)}${result.ms ? box(t.time, seconds(result.ms), previous?.ms ? seconds(previous.ms) : "") : ""}</div>` : ""}
        ${card.length ? `<div class="card end-card">${card.map(([symbol, head, text]) => `<div class="skill"><span style="color:var(--blue)">${icon(symbol, 28)}</span><div><h3>${head}</h3><p>${text}</p></div></div>`).join("")}</div>` : ""}
        ${stored ? "" : `<p class="error" role="alert">${t.errors.save}</p>`}</main><div class="buttons"><button class="main-button" id="end">${t.end}</button></div>`;
    scrollTo(0, 0);
    say(title);
    app.querySelector("#end").onclick = () => leave();
}

const screens = exercises({ app, neck, mark, icon, ICONS, INTERVALS, foot, seconds, chart, texts: () => t, wave: WAVE });

const tuner = tunerScreen({ app, icon, ICONS, openMic, closeMic, errorText, texts: () => t });

navigator.storage?.persist?.().catch(() => {});
if ("serviceWorker" in navigator) navigator.serviceWorker.register("sw.js").catch(() => {});
home();
