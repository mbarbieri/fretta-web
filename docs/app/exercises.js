// Le schermate degli esercizi fatti di più note: sequenze, frasi, bending e giri a tempo diversi dal metronomo semplice.
export function exercises({ app, neck, mark, icon, ICONS, INTERVALS, foot, seconds, chart, texts, wave }) {
    const T = () => texts();
    const note = (n) => T().notes[((n % 12) + 12) % 12];
    const chordName = (c) => T().chord(note(c.root), c.minor);
    const chordShort = (c) => T().chordShort(note(c.root), c.minor);
    const strings = (targets) => [...new Set(targets.map((x) => x.string))];
    const zoneOf = (targets) => [Math.min(...targets.map((x) => x.fret)), Math.max(...targets.map((x) => x.fret))];
    const skipFoot = (text, more = "") => `<footer class="foot">${more ? "" : wave}<span>${text}</span><span class="tools">${more}<button class="try" id="skip">${T().skip}</button></span></footer>`;
    const rightFoot = (view, text) => `<footer class="foot right"><span class="tick">${icon(ICONS.check, 30, 3)}</span><div><h2 data-say>${T().right}</h2>${text ?? next(view)}</div></footer>`;
    const next = (view) => (view.answered < view.total ? T().rightNext : T().rightLast);
    const skippedFoot = (view) => `<footer class="foot"><div><h2 data-say>${T().skipped}</h2>${view.answered < view.total ? T().skippedText : T().rightLast}</div></footer>`;
    const page = (view, title, body, footer) => `<main class="body"><p class="kind">${view.trial ? T().trialKind : T().kinds[view.kind]}</p><h1 class="ask" data-say>${title}</h1>${body}</main>${footer}`;
    const footer = (view, text, more) => (view.phase === "RIGHT" ? rightFoot(view, more?.right) : view.phase === "SKIPPED" ? skippedFoot(view) : skipFoot(text, more?.button));

    /** Un gruppo di accordi: quante note di fila hanno la stessa tonica. */
    function groups(targets) {
        const out = [];
        targets.forEach((target, i) => {
            const last = out.at(-1);
            if (last && last.root === target.root && last.minor === target.minor) last.end = i; else out.push({ root: target.root, minor: target.minor, start: i, end: i });
        });
        return out;
    }
    const strip = (list, step) => `<div class="chords" style="grid-template-columns:repeat(${Math.min(4, list.length)},1fr)">${list.map((c) => `<span class="${c.end < step ? "done" : c.start <= step ? "now" : ""}">${chordShort(c)}</span>`).join("")}</div>`;

    /** Le posizioni di una sequenza senza doppioni; quella da suonare adesso ha un anello. */
    function shape(targets, step) {
        const now = targets[step], spots = new Map();
        for (const x of targets) spots.set(`${x.string}-${x.fret}`, { ...x, now: now && x.string === now.string && x.fret === now.fret });
        // L'anello va disegnato per ultimo, sopra gli altri.
        return [...spots.values()].sort((a, b) => a.now - b.now);
    }
    const meaning = (targets) => {
        const seen = new Map(targets.map((x) => [x.interval, x]));
        return `<div class="legend many">${[...seen.values()].sort((a, b) => a.interval - b.interval).map((d) => `<div><svg aria-hidden="true" width="34" height="34" viewBox="-20 -20 40 40">${mark(0, 0, { interval: d.interval })}</svg><b>${note(d.note)}</b></div>`).join("")}</div>`;
    };

    // ---------- Sequenze ----------

    const wrongText = (view, target) => `<b class="heard" data-say>${T().lineWrong(note(view.run.heard))}</b>${target.shown === false ? "" : T().lineWanted(note(target.note))}`;
    function wrongDot(heard, target) {
        const fret = target.fret + heard - target.midi;
        return fret >= 0 && fret <= 12 ? [{ string: target.string, fret, label: note(heard), wrong: true }] : [];
    }

    function line(view) {
        const { item, run, phase } = view, step = Math.min(run.step, run.steps - 1), done = run.step >= run.steps, target = item.targets[step];
        const wrong = phase === "WRONG";
        if (item.hidden) return tones(view, target, step, done, wrong);
        const all = groups(item.targets), group = all.find((g) => step >= g.start && step <= g.end), chord = item.kind === "ARPEGGIO";
        const visible = chord ? item.targets.slice(group.start, group.end + 1) : item.targets;
        const dots = [...shape(visible, done ? -1 : chord ? step - group.start : step), ...(wrong ? wrongDot(run.heard, target) : [])];
        const text = wrong ? wrongText(view, target) : done || phase === "SKIPPED" ? "" : item.kind === "LEGATO" ? T().legatoStep(target.string, target.fret, target.legato ? item.targets[step - 1].fret < target.fret ? "hammer" : "pull" : "pick") : view.kind === "NEW" && step === 0 ? T().lineTip : "";
        const title = chord ? chordName(group) : item.kind === "LEGATO" ? T().legatoNames[item.pattern] : T().scaleName(note(target.root), target.minor);
        const sub = chord ? T().arpeggioHow : item.kind === "SCALE" ? T().patterns[item.pattern] : "";
        return page(view, title, `${chord && all.length > 1 ? strip(all, run.step) : ""}${sub ? `<p class="where">${sub}</p>` : ""}${count(run)}
            ${neck(strings(item.targets), dots, T().stringNames, [item.lowFret, item.highFret])}${meaning(visible)}${text ? `<p class="explain">${text}</p>` : ""}`,
        footer(view, wrong ? T().lineAgain : T().playToGoOn(note(target.note))));
    }
    const count = (run) => `<div class="count" aria-hidden="true"><i style="width:${(run.step / run.steps) * 100}%"></i></div>`;

    /** Le note di un accordo: si chiede l'intervallo, e la posizione si vede solo dopo un po'. */
    function tones(view, target, step, done, wrong) {
        const { item, run, phase } = view, zone = item.kind === "ZONE", open = phase === "HINT" || wrong || phase === "SKIPPED" || done;
        const cells = item.targets.map((x, i) => `<div class="tone ${i === step && !done ? "now" : ""}"><svg aria-hidden="true" width="44" height="44" viewBox="-20 -20 40 40">${mark(0, 0, { interval: x.interval })}</svg><b>${i < run.step || phase === "SKIPPED" ? note(x.note) : "?"}</b></div>`).join("");
        const dots = item.targets.map((x, i) => ({ ...x, i })).filter((x) => (zone ? x.i < run.step : false) || open && (x.i === step || done));
        const text = wrong ? wrongText(view, { ...target, shown: true }) : phase === "HINT" ? T().toneHint(note(target.note), target.string, target.fret) : zone ? T().toneZone(item.lowFret, item.highFret) : view.kind === "NEW" && !done ? T().toneTip : "";
        return page(view, done ? chordName(target) : T().askTone(T().intervals[target.interval], chordName(target)), `<div class="tones">${cells}</div>
            ${neck(zone ? strings(item.targets) : 0, [...dots, ...(wrong && zone ? wrongDot(run.heard, target) : [])], T().stringNames, zone ? [item.lowFret, item.highFret] : null)}${text ? `<p class="explain">${text}</p>` : ""}`,
        footer(view, T().listening, { right: view.typicalMs ? T().toneTime(seconds(view.typicalMs)) : undefined }));
    }

    // ---------- Frasi ----------

    function phrase(view) {
        const { run, phase } = view, done = phase === "RIGHT", all = run.shown || done || phase === "SKIPPED";
        const cell = (n, extra = "") => `<span class="${extra}">${n === undefined ? "" : n === null ? "?" : note(n)}</span>`;
        const wanted = run.targets.map((x, i) => (i === 0 || all ? x.midi : null));
        const row = (name, cells) => `<div class="phrase"><p>${name}</p><div class="chords" style="grid-template-columns:repeat(${run.steps},1fr)">${cells}</div></div>`;
        const wrong = phase === "WRONG";
        const mine = Array.from({ length: run.steps }, (_, i) => cell(run.answer[i], wrong && run.answer[i] !== run.targets[i].midi ? "bad" : i === run.answer.length && phase === "ASKING" ? "now" : ""));
        const title = { LISTEN: T().phraseListen, WRONG: T().phraseWrong, RIGHT: T().right, SKIPPED: T().phraseWas }[phase] ?? T().phraseRepeat;
        const dots = (all ? run.targets : run.targets.slice(0, 1)).map((x) => ({ ...x }));
        return page(view, title, `${row(T().phraseTheirs, wanted.map((n) => cell(n, done ? "done" : "")).join(""))}${phase === "LISTEN" ? "" : row(T().phraseYours, mine.join(""))}
            ${neck([4, 3, 2, 1], shape(dots, -1), T().stringNames, [5, 8])}<p class="explain">${wrong ? T().phraseCompare : phase === "LISTEN" ? T().phraseTip : phase === "ASKING" ? T().phraseStart(note(run.targets[0].note)) : ""}</p>`,
        phase === "LISTEN" || wrong ? `<footer class="foot">${icon(ICONS.ear, 34)}<span>${T().phraseMine}</span><span class="tools"><button class="try" id="skip">${T().skip}</button></span></footer>` : footer(view, T().listening, { button: `<button class="try" id="again">${T().phraseAgain}</button>` }));
    }

    // ---------- Bending ----------

    function bend(view) {
        const { item, run, phase } = view, first = run.step === 0, goal = note(item.goal.note);
        const target = first ? { ...item.goal, now: true } : { ...item.from, now: true };
        const text = phase === "WRONG" ? `<b class="heard" data-say>${run.cents < 0 ? T().bendLow(-run.cents) : T().bendHigh(run.cents)}</b>${T().bendRetry(item.from.fret)}` : phase === "RIGHT" ? T().bendDone(run.cents) : "";
        // Il termometro del bending: in basso la nota di partenza, la fascia verde è quella d'arrivo.
        const top = item.semitones + 0.6, at = (s) => 100 - ((s + 0.2) / (top + 0.2)) * 100;
        const meter = `<div class="bend" aria-hidden="true"><div class="band" style="top:${at(item.semitones + 0.25)}%;height:${at(item.semitones - 0.25) - at(item.semitones + 0.25)}%"></div><b style="top:${at(item.semitones)}%">${goal}</b><b style="top:${at(0)}%">${note(item.from.note)}</b><i id="needle" data-top="${top}" hidden></i></div>`;
        return page(view, first ? T().bendFirst(goal, item.goal.string, item.goal.fret) : T().bendThen(item.from.fret, goal), `<div class="bending">${meter}<p class="explain">${text || (first ? T().bendWhy : T().bendHold)}</p></div>
            ${neck(item.string, [{ ...target, interval: undefined, label: note(target.note) }], T().stringNames, [item.from.fret, item.goal.fret])}`,
        footer(view, T().listening));
    }

    // ---------- Giri a tempo ----------

    const thirdOf = (item, root) => item.thirds.find((x) => x.root === root);
    const seventh = (root) => `${note(root)}7`;
    const bars = (list) => `<div class="bars-grid">${list.map((x, i) => `<span data-bar="${i}" class="${x.rest ? "rest" : ""}">${x.text}</span>`).join("")}</div>`;
    const beatBox = `<div class="beat small"><b id="beat" aria-hidden="true">${icon(ICONS.metronome, 56, 1.8)}</b><span id="beat-text"></span></div>`;

    function count_(view) {
        const { item } = view, t = T();
        if (item.form === "scale") {
            const at = new Map();
            item.targets.forEach((x, i) => { const key = `${x.string}-${x.fret}`; at.set(key, [...(at.get(key) ?? []), i]); });
            const dots = shape(item.targets, -1).map((x) => ({ ...x, at: at.get(`${x.string}-${x.fret}`) }));
            return page(view, t.scaleName(note(item.root), item.minor), `<p class="where">${t.patterns.updown}. ${t.roundHow(item.perBeat)}, ${t.roundTempo(item.bpm)}</p>${beatBox}
                ${neck(strings(item.targets), dots, t.stringNames, zoneOf(item.targets))}<p class="explain">${t.scaleStart(note(item.root))}</p>`, "");
        }
        if (item.form === "changes") {
            const dots = item.thirds.map((x) => ({ ...x, at: item.bars.flatMap((root, bar) => (root === x.root ? [0, 1, 2, 3].map((b) => bar * 4 + b) : [])) }));
            return page(view, t.changesTitle, `<p class="where">${t.changesHow}</p>${bars(item.bars.map((root) => ({ text: seventh(root) })))}${beatBox}
                ${neck(strings(item.thirds), dots, t.stringNames, zoneOf(item.thirds))}<p class="explain">${item.thirds.map((x) => t.thirdOf(note(x.note), seventh(x.root))).join(" ")}</p>`, "");
        }
        return page(view, t.improviseTitle(item.targets.map((x) => note(x.note))), `<p class="where">${t.improviseHow(note(item.root))}</p>
            ${bars(Array.from({ length: item.bars }, (_, i) => ({ rest: item.rests.includes(i), text: item.rests.includes(i) ? t.rest : t.play })))}${beatBox}${neck(strings(item.targets), item.targets, t.stringNames, zoneOf(item.targets))}`, "");
    }

    const check = (ok, text) => `<li class="${ok ? "ok" : ""}">${icon(ok ? ICONS.check : ICONS.close, 24, 3)}<span>${text}</span></li>`;
    const endFoot = (view) => `<footer class="foot ${view.clean ? "right" : ""}">${view.clean ? `<span class="tick">${icon(ICONS.check, 30, 3)}</span>` : ""}<div>${view.answered < view.total ? T().rightNext : T().rightLast}</div></footer>`;

    function roundEnd(view) {
        const { item, offsets, improvised: done } = view, t = T();
        if (item.form === "improvise") return page(view, view.clean ? t.improviseGood : t.improviseNot, `<ul class="checks">${check(done.outside <= 1, done.outside ? t.outside(done.outside) : t.inside)}${check(!done.resting, done.resting ? t.resting(done.resting) : t.rested)}${check(done.home, done.home ? t.home(note(item.root)) : t.notHome(note(item.root)))}</ul>`, endFoot(view));
        if (item.form === "changes") {
            const roots = item.bars.filter((root, i) => i === 0 || root !== item.bars[i - 1]);
            const heard = roots.map((root, i) => {
                const name = seventh(root), third = note(thirdOf(item, root).note), off = offsets[i];
                if (off == null) return check(false, t.changeMissed(name, third));
                if (view.wrong[i] != null) return check(false, t.changeWrong(name, note(view.wrong[i]), third));
                return check(Math.abs(off) <= view.windowMs, Math.abs(off) <= view.windowMs ? t.changeRight(name, third) : off < 0 ? t.changeEarly(name) : t.changeLate(name));
            });
            return page(view, view.clean ? t.changesGood : t.changesNot, `<ul class="checks">${heard.join("")}</ul>`, endFoot(view));
        }
        const bad = [...view.wrong].filter((x) => x != null).length, total = offsets.length, good = total - view.early - view.late - view.missed - bad;
        const drift = view.driftMs;
        const title = item.form === "quiet" && drift != null && Math.abs(drift) > 40 ? (drift < 0 ? t.driftFast : t.driftSlow) : view.clean ? t.inTime : bad >= view.early + view.late ? t.scaleNotes : view.early > view.late ? t.early : t.late;
        return page(view, title, `${chart(view)}<p class="explain">${t.roundCount(good, total)}${item.form === "quiet" && drift != null ? ` ${t.drift(drift)}` : ""}${bad ? ` ${t.wrongNotes(bad)}` : ""}${view.missed ? t.missedNote : ""}</p>`, endFoot(view));
    }

    const RUNS = { line, phrase, bend };
    return {
        of(view) {
            const form = view.item?.form;
            if (!form) return null;
            if (form in RUNS) return ["ASKING", "HINT", "WRONG", "RIGHT", "SKIPPED", "LISTEN"].includes(view.phase) && view.run ? RUNS[form] : view.phase === "SKIPPED" ? () => page(view, T().skipped, "", skippedFoot(view)) : null;
            if (view.phase === "ROUND") return roundEnd;
            return form !== "quiet" && (view.phase === "COUNT" || view.phase === "PLAYING") ? count_ : null;
        },
        name(item) {
            const t = T();
            if (item.form === "phrase") return t.itemPhrase(item.length, item.jumps);
            if (item.form === "bend") return t.itemBend(item.semitones, item.string);
            if (item.form === "quiet") return t.itemQuiet(t.quietForms[item.quiet - 1], item.bpm);
            if (item.form === "scale") return `${t.scaleName(note(item.root), item.minor)}, ${t.itemTempo(item.perBeat, item.bpm)}`;
            if (item.form === "changes") return t.itemChanges([...new Set(item.bars)].map(seventh).join(", "), item.bars.length);
            if (item.form === "improvise") return t.improviseTitle(item.targets.map((x) => note(x.note)));
            const first = item.targets[0];
            if (item.kind === "SCALE") return `${t.scaleName(note(first.root), first.minor)}, ${t.patterns[item.pattern].toLowerCase()}`;
            if (item.kind === "LEGATO") return t.legatoNames[item.pattern];
            if (item.kind === "ARPEGGIO") return t.itemArpeggio(groups(item.targets).map(chordShort).join(", "));
            return item.kind === "ONE_TONE" ? t.itemTone(t.intervals[first.interval], chordName(first)) : t.itemTones(chordName(first), item.kind === "ZONE");
        },
        /** Il termometro segue la corda mentre si tira. */
        bend(semitones) {
            const needle = app.querySelector("#needle");
            if (!needle) return;
            const top = Number(needle.dataset.top), hidden = !(semitones >= -0.6 && semitones <= top + 0.6);
            needle.hidden = hidden;
            if (!hidden) needle.style.top = `${100 - ((Math.max(-0.2, Math.min(top, semitones)) + 0.2) / (top + 0.2)) * 100}%`;
        },
        beat(item, playing) {
            app.querySelectorAll("[data-bar]").forEach((bar) => bar.classList.toggle("on", playing >= 0 && Number(bar.dataset.bar) === Math.floor(playing / 4)));
        },
        beatText(item, playing) {
            if (playing < 0) return null;
            if (item.form === "improvise") return item.rests.includes(Math.floor(playing / 4)) ? T().restNow : T().roundPlay;
            if (item.form !== "changes") return null;
            const bar = Math.floor(playing / 4), after = item.bars[bar + 1];
            return after !== undefined && after !== item.bars[bar] ? T().thenChord(seventh(item.bars[bar]), seventh(after)) : seventh(item.bars[bar] ?? item.bars.at(-1));
        },
    };
}
