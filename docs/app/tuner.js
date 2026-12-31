// L'accordatore. Il microfono è acceso solo finché si vede questa scheda, e niente di ciò che sente si salva.
const OPEN = { 6: 40, 5: 45, 4: 50, 3: 55, 2: 59, 1: 64 };
const RANGE = 50;

export function tunerScreen({ app, icon, ICONS, openMic, closeMic, errorText, texts }) {
    let mic = null, worker = null, turn = 0;
    const t = () => texts().tuner;
    const note = (midi) => texts().notes[midi % 12];
    const find = (selector) => app.querySelector(selector);

    function html() {
        const ticks = [-25, 0, 25].map((c) => `<line x1="${c * 3}" x2="${c * 3}" y1="8" y2="${c ? 20 : 26}" stroke="#55607A" stroke-width="${c ? 2 : 3}" stroke-linecap="round"/>`).join("");
        return `<section class="tuner" id="tuner"><p class="muted" id="tuner-string">&nbsp;</p><p class="tuner-note" id="tuner-note">–</p>
            <svg viewBox="-164 0 328 78" aria-hidden="true"><rect x="-160" y="30" width="320" height="34" rx="17" fill="#D9E1F0"/><rect x="-15" y="30" width="30" height="34" rx="8" fill="#8ADBA6"/>${ticks}
            <text x="-160" y="20" font-size="19" font-weight="700" fill="#55607A">♭</text><text x="160" y="20" font-size="19" font-weight="700" fill="#55607A" text-anchor="end">♯</text><g id="needle-tuner" visibility="hidden"><rect x="-5" y="25" width="10" height="44" rx="5" fill="currentColor" stroke="#FFF" stroke-width="2"/></g></svg>
            <p class="tuner-cents" id="tuner-cents">&nbsp;</p></section>
            <p class="tuner-say" id="tuner-say" aria-live="polite">${t().opening}</p>
            <div class="tuner-strings" role="list">${[6, 5, 4, 3, 2, 1].map((n) => `<span role="listitem" data-string="${n}"><small>${n}</small><b>${note(OPEN[n])}</b><i>${icon(ICONS.check, 18, 4)}</i></span>`).join("")}</div>
            <div id="tuner-retry" hidden><button class="main-button">${t().retry}</button></div><p class="muted center">${t().note}</p>`;
    }

    async function start() {
        stop();
        const mine = ++turn;
        try {
            const opened = await openMic();
            // Nel frattempo si può essere cambiata scheda.
            if (mine !== turn) return closeMic(opened);
            mic = opened;
            worker = new Worker("worker.js", { type: "module" });
            worker.onmessage = ({ data }) => { if (mine === turn) show(data); };
            worker.onerror = () => fail(texts().errors.other);
            worker.postMessage({ tuner: true });
            const channel = new MessageChannel();
            worker.postMessage({ port: channel.port1 }, [channel.port1]);
            mic.node.port.postMessage(channel.port2, [channel.port2]);
            mic.stream.getAudioTracks()[0].onended = () => fail(t().stopped);
            mic.audio.onstatechange = () => { if (mic?.audio.state !== "running") fail(t().stopped); };
        } catch (error) {
            if (mine === turn) fail(errorText(error));
        }
    }

    function stop() {
        turn++;
        worker?.terminate();
        if (mic) closeMic(mic);
        worker = mic = null;
    }

    function fail(text) {
        stop();
        if (!find("#tuner")) return;
        show({ tuned: [] });
        write("#tuner-say", text);
        const retry = find("#tuner-retry");
        retry.hidden = false;
        retry.firstChild.onclick = () => { retry.hidden = true; write("#tuner-say", t().opening); start(); };
    }

    // Si scrive solo ciò che cambia: chi usa un lettore di schermo non deve sentire la stessa frase di continuo.
    function write(selector, text) {
        const element = find(selector);
        if (element.textContent !== text) element.textContent = text;
    }

    function advice({ midi, string, off, inTune }) {
        if (inTune) return t().inTune;
        if (Math.abs(off) < RANGE) return off < 0 ? t().up : t().down;
        return (off < 0 ? t().farUp : t().farDown)(note(midi), note(OPEN[string]));
    }

    function show(view) {
        const box = find("#tuner"), heard = view.midi !== undefined, tuned = [...view.tuned];
        if (!box) return;
        box.classList.toggle("dimmed", heard && view.dimmed);
        box.classList.toggle("in", heard && view.inTune);
        write("#tuner-note", heard ? note(view.midi) : "–");
        write("#tuner-string", heard ? t().string(view.string) : "\u00a0");
        write("#tuner-cents", heard && Math.abs(view.off) < RANGE ? t().cents(Math.round(view.off)) : "\u00a0");
        const needle = find("#needle-tuner");
        needle.setAttribute("visibility", heard ? "visible" : "hidden");
        if (heard) needle.style.transform = `translateX(${Math.max(-RANGE, Math.min(RANGE, view.off)) * 3}px)`;
        write("#tuner-say", heard ? advice(view) : view.tooQuiet ? t().quiet : tuned.length === 6 ? t().all : t().play);
        app.querySelectorAll("[data-string]").forEach((chip) => {
            const n = Number(chip.dataset.string), done = tuned.includes(n);
            chip.className = `${heard && view.string === n ? "now" : ""} ${done ? "done" : ""}`;
            chip.setAttribute("aria-label", t().stringLabel(n, note(OPEN[n]), done));
        });
    }

    return { html, start, stop };
}
