import { blockSamples, overview, sampleRate } from "./core/core.mjs";
import { languages } from "./strings.js";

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
    check: '<path d="M5 13l4.5 4.5L19 7"/>',
    again: '<path d="M4 12a8 8 0 0 1 14-5l2 2M20 4v5h-5M20 12a8 8 0 0 1-14 5l-2-2M4 20v-5h5"/>',
};
const seconds = (ms) => t.seconds(Math.max(0.1, ms / 1000));
const itemName = (item) => (item.open ? t.itemOpen(openName(item)) : t.itemName(t.notes[item.note], item.string));
/** I due Mi a vuoto hanno bisogno di un nome diverso. */
const openName = (item) => t.notes[item.note] + (item.string === 6 ? ` ${t.lowE}` : item.string === 1 ? ` ${t.highE}` : "");
const OPEN = [64, 59, 55, 50, 45, 40];

/** Il manico fino al tasto 12, con la corda 1 in alto. dots: { string, fret, label, wrong }. names: che cosa si legge accanto alle corde. */
function neck(string, dots, names = t.stringNames) {
    const left = 34, top = 8, row = 30, fret = 23.2, nut = left + 24;
    const y = (s) => top + 15 + (s - 1) * row, x = (f) => (f === 0 ? left + 12 : nut + (f - 0.5) * fret);
    let s = `<rect x="${left}" y="${top}" width="${24 + 12 * fret + 4}" height="${6 * row}" rx="16" fill="#22315C"/>`;
    if (string) s += `<rect x="${left}" y="${y(string) - 15}" width="${24 + 12 * fret + 4}" height="30" fill="#FFF" fill-opacity=".16"/>`;
    for (let f = 0; f < 12; f++) s += `<path d="M${nut + f * fret} ${top}v${6 * row}" stroke="#8C9CCB" stroke-width="${f === 0 ? 5 : 1.6}"/>`;
    for (let n = 1; n <= 6; n++) {
        s += `<path d="M${left} ${y(n)}h${24 + 12 * fret + 4}" stroke="#C9D3EA" stroke-width="${1 + n * 0.45}"/>`;
        s += `<text x="${left - 8}" y="${y(n) + 5}" text-anchor="end" font-size="14" ${n === string ? 'font-weight="700" fill="#17233F"' : 'fill="#55607A"'}>${names[n - 1]}</text>`;
    }
    for (const f of [0, 3, 5, 7, 9, 12]) s += `<text x="${x(f)}" y="${top + 6 * row + 18}" text-anchor="middle" font-size="14" font-weight="600" fill="#55607A">${f}</text>`;
    for (const d of dots) s += `<circle cx="${x(d.fret)}" cy="${y(d.string)}" r="14.5" fill="${d.wrong ? "#FF8A70" : "#8ADBA6"}" stroke="#FFF" stroke-width="2.4" ${d.wrong ? 'stroke-dasharray="4 3"' : ""}/><text x="${x(d.fret)}" y="${y(d.string) + 4.5}" text-anchor="middle" font-size="12.5" font-weight="700" fill="#17233F">${d.label}</text>`;
    return `<svg class="neck" viewBox="0 0 346 212" aria-hidden="true">${s}</svg>`;
}

const say = (text) => { document.getElementById("live").textContent = text; };

// ---------- Percorso e Progressi ----------

let tab = "path";

function home(error = "") {
    const data = overview(read(PROGRESS), today());
    app.className = "home";
    app.innerHTML = `
        <header class="top"><h1>${t.tabs[tab]}</h1><button class="icon-button" id="settings" aria-label="${t.settings}">${icon(ICONS.settings)}</button></header>
        <main class="scroll">${error ? `<p class="error" role="alert">${error}</p>` : ""}${tab === "path" ? path(data) : progress(data)}</main>
        ${tab === "path" ? startButton(data) : ""}
        <nav>${["path", "progress"].map((id) => `<button data-tab="${id}" ${id === tab ? 'aria-current="page"' : ""}>${icon(ICONS[id === "path" ? "path" : "bars"], 24)}${t.tabs[id]}</button>`).join("")}</nav>`;
    app.querySelectorAll("[data-tab]").forEach((b) => { b.onclick = () => { tab = b.dataset.tab; home(); scrollTo(0, 0); }; });
    app.querySelector("#settings").onclick = settings;
    const start = app.querySelector("#start");
    if (start) start.onclick = () => begin(start);
}

const playedToday = (data) => data.lessons.some((l) => l.day === today());

function startButton(data) {
    return playedToday(data)
        ? `<div class="start"><p class="muted">${t.dayDone}</p><button class="main-button quiet" id="start">${t.anotherLesson}</button></div>`
        : `<div class="start"><button class="main-button" id="start">${t.startLesson}</button></div>`;
}

const level = (n, symbol) => `<div class="level"><span class="badge">${icon(symbol)}</span><div><p>${t.level(n)}</p><h2>${t.levelNames[n - 1]}</h2></div></div>`;
const bars = (fraction) => `<div class="bars" aria-hidden="true">${[1, 2, 3, 4].map((n) => `<i class="${fraction * 4 >= n - 0.001 || (n === 1 && fraction > 0) ? "on" : ""}"></i>`).join("")}</div>`;

function path(data) {
    const next = data.skills.find((s) => s.open && !s.acquired);
    return level(1, ICONS.note) + data.skills.map((s) => {
        const status = !s.open ? t.lockedAfter[s.id] : !s.started ? t.nextNew : s.acquired || s.due <= today() ? t.reviewIn(s.due - today()) : t.inProgress;
        return `<div class="card skill ${s.open ? "" : "locked"} ${s === next ? "current" : ""}"><span class="badge">${icon(s.id === "OPEN_STRINGS" ? ICONS.fork : ICONS.grid)}</span><div><h3>${t.skills[s.id]}</h3><p>${status}</p>${bars(s.fraction)}</div></div>`;
    }).join("") + level(2, ICONS.metronome) + `<p class="muted">${t.later}</p>`;
}

function progress(data) {
    const now = new Date();
    const first = new Date(now.getFullYear(), now.getMonth(), 1), count = new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate();
    const played = new Set(data.days);
    const month = Array.from({ length: count }, (_, i) => played.has(dayOf(first) + i));
    const lessons = data.lessons.filter((l) => l.score !== null && l.score !== undefined).slice(-8).reverse();
    const weak = data.skills.flatMap((s) => s.items).filter((i) => i.weak);
    const timed = data.skills.filter((s) => s.id !== "OPEN_STRINGS" && s.items.some((i) => i.ms));
    return `
        <section class="card"><h2>${t.daysTitle(month.filter(Boolean).length)}</h2><p class="muted">${t.month(now)}</p>
            <div class="calendar" aria-hidden="true">${month.map((on, i) => `<span class="${on ? "on" : ""}">${i + 1}</span>`).join("")}</div></section>
        <section class="card"><h2>${t.abilities}</h2>${data.skills.map((s) => `<div class="ability"><b>${t.skills[s.id]}</b><span>${!s.started ? t.notStarted : s.due <= today() ? t.reviewToday : s.acquired ? t.acquired : t.inProgress.toLowerCase()}</span><div class="meter"><i style="width:${s.fraction * 100}%"></i></div></div>`).join("")}</section>
        <section class="card"><h2>${t.timesTitle}</h2><p class="muted">${timed.length ? t.timesText : t.timesEmpty}</p>
            ${timed.map((s) => `<h3 class="muted" style="font-size:16px;margin-top:12px">${t.stringTitle(s.items[0].string)}</h3><div class="times">${s.items.filter((i) => i.ms).map((i) => `<div><b>${t.notes[i.note]}</b>${seconds(i.ms)}${i.firstMs ? `<br><span class="muted">${t.before(seconds(i.firstMs))}</span>` : ""}</div>`).join("")}</div>`).join("")}</section>
        ${lessons.length ? `<section class="card"><h2>${t.lessonsTitle}</h2><table><thead><tr><th></th><th>${t.score}</th><th>${t.time}</th></tr></thead><tbody>${lessons.map((l) => `<tr><td>${t.date(dateOf(l.day))}</td><td>${l.score}</td><td>${l.ms ? seconds(l.ms) : ""}</td></tr>`).join("")}</tbody></table></section>` : ""}
        ${weak.length ? `<section class="card"><h2>${t.calmTitle}</h2><p class="muted">${weak.map(itemName).map((name, i) => (i ? name.replace(/^Il /, "il ") : name)).join(", ")}</p></section>` : ""}`;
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

async function begin(button) {
    button.disabled = true;
    try {
        const mic = await openMic();
        const worker = new Worker("worker.js", { type: "module" });
        lesson = { ...mic, worker, view: null };
        worker.onmessage = ({ data }) => {
            if (data.view) show(data);
            else app.style.setProperty("--loud", Math.max(0, Math.min(1, (data.loudness - 6) / 40)));
        };
        worker.onerror = () => leave(t.errors.other);
        worker.postMessage({ start: { saved: read(PROGRESS), today: today() } });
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

/** Una telefonata, un'altra app, lo schermo spento: la lezione resta com'è finché la si riprende. */
function interrupted() {
    if (!lesson || lesson.stopped || lesson.view?.phase === "DONE") return;
    lesson.stopped = true;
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
document.addEventListener("visibilitychange", () => { if (document.hidden) interrupted(); });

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
    const stored = view.answered === 0 || write(PROGRESS, saved);
    if (lesson.stopped) return;
    if (view.phase === "DONE") {
        closeMic(lesson);
        return end(view.summary, stored);
    }
    const first = app.className !== "lesson";
    const filled = (view.answered / view.total) * 12;
    app.className = "lesson";
    app.innerHTML = `
        <header class="lesson-top"><button class="icon-button" id="close" aria-label="${t.close}">${icon(ICONS.close, 26, 2.6)}</button>
            <div class="steps" role="img" aria-label="${t.progressLabel(Math.min(view.answered + 1, view.total), view.total)}">${Array.from({ length: 12 }, (_, i) => `<i style="--fill:${Math.max(0, Math.min(1, filled - i)) * 100}%"></i>`).join("")}</div></header>
        ${SCREENS[view.phase](view)}`;
    app.querySelector("#close").onclick = () => leave();
    if (first) scrollTo(0, 0);
    say([...app.querySelectorAll("[data-say]")].map((e) => e.textContent).join(". "));
}

const WAVE = `<span class="wave" aria-hidden="true">${[0.35, 0.6, 1, 0.7, 0.85, 0.5, 0.65].map((k) => `<i style="--k:${k}"></i>`).join("")}</span>`;
const foot = (text) => `<footer class="foot">${WAVE}<span>${text}</span></footer>`;
const label = (item) => t.notes[item.note];
const dotsOf = (item) => item.frets.map((fret) => ({ string: item.string, fret, label: label(item) }));
const title = ({ item }) => (item.open ? t.askOpen : t.askString(item.string));
const bigNote = ({ item }) => `<div class="note" data-say>${label(item)}${item.open && (item.string === 6 || item.string === 1) ? `<small>${item.string === 6 ? t.lowE : t.highE}</small>` : ""}</div>`;
const where = (item) => (item.open ? t.hintOpen(openName(item), item.string) : t.hintFret(label(item), item.string, item.frets));

// Finché si cerca una corda a vuoto, accanto alle corde ci sono i numeri: i nomi sarebbero la risposta.
const question = (view, dots, text = "") => `
    <main class="body"><p class="kind">${t.kinds[view.kind]}</p><h1 class="ask" data-say>${title(view)}</h1>${bigNote(view)}
        ${view.item.open && !dots.length ? neck(0, [], [1, 2, 3, 4, 5, 6]) : neck(view.item.string, dots)}${text ? `<p class="explain">${text}</p>` : ""}</main>`;

const SCREENS = {
    SILENCE: () => `<main class="body center"><img src="geco.svg" alt="" width="220" height="220"><h1 data-say>${t.quietTitle}</h1><p>${t.quietText}</p></main><footer class="foot"><span>${t.quietFoot}</span></footer>`,
    ASKING: (view) => question(view, [], view.kind === "NEW" ? t.newTip : "") + foot(t.listening),
    HINT: (view) => question(view, dotsOf(view.item), `<span data-say>${where(view.item)}</span>`) + foot(t.playToGoOn(label(view.item))),
    RIGHT: (view) => question(view, dotsOf(view.item)) + `<footer class="foot right"><span class="tick">${icon(ICONS.check, 30, 3)}</span><div><h2 data-say>${t.right}</h2>${view.answered < view.total ? t.rightNext : t.rightLast}</div>${view.ms && !view.item.open ? `<span class="time">${seconds(view.ms)}</span>` : ""}</footer>`,
    SKIPPED: (view) => question(view, dotsOf(view.item), where(view.item)) + `<footer class="foot"><div><h2 data-say>${t.skipped}</h2>${t.skippedText}</div></footer>`,
    PAUSED: () => `<main class="body center"><img src="geco-fermo.svg" alt="" width="200" height="200"><h1 data-say>${t.paused}</h1><p>${t.pausedText}</p></main>${foot(t.listening)}`,
    WRONG: wrong,
};

function wrong(view) {
    const { item, heard, gap } = view;
    const heardNote = t.notes[heard % 12];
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
    const { result, previous } = s;
    const card = [];
    if (s.improved) card.push([ICONS.grid, s.improved.ms ? t.improvedFaster(itemName(s.improved.item)) : t.improvedClean(itemName(s.improved.item)), s.improved.ms ? t.improvedTimes(seconds(s.improved.ms), seconds(s.improved.beforeMs)) : t.improvedCleanText]);
    if (s.review) card.push([ICONS.again, t.reviewTomorrow(itemName(s.review)), t.reviewText]);
    const box = (name, value, before) => `<div class="card"><p class="muted">${name}</p><div class="big">${value}</div>${before ? `<p class="muted">${t.lastTime(before)}</p>` : ""}</div>`;
    app.innerHTML = `<main class="body center"><img src="geco.svg" alt="" width="220" height="220"><h1 data-say>${t.endTitle}</h1><p>${t.endClean(s.clean, s.answers)}</p>
        ${result.score != null ? `<div class="scores">${box(t.score, result.score, previous?.score)}${result.ms ? box(t.time, seconds(result.ms), previous?.ms ? seconds(previous.ms) : "") : ""}</div>` : ""}
        ${card.length ? `<div class="card end-card">${card.map(([symbol, head, text]) => `<div class="skill"><span style="color:var(--blue)">${icon(symbol, 28)}</span><div><h3>${head}</h3><p>${text}</p></div></div>`).join("")}</div>` : ""}
        ${stored ? "" : `<p class="error" role="alert">${t.errors.save}</p>`}</main><div class="buttons"><button class="main-button" id="end">${t.end}</button></div>`;
    scrollTo(0, 0);
    say(t.endTitle);
    app.querySelector("#end").onclick = () => leave();
}

navigator.storage?.persist?.().catch(() => {});
if ("serviceWorker" in navigator) navigator.serviceWorker.register("sw.js").catch(() => {});
home();
