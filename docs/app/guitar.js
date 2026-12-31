// Una corda di chitarra calcolata al momento (Karplus-Strong), per le frasi da ripetere: niente file da scaricare.
const cache = new Map();

function string(rate, midi) {
    const seconds = 1.6, period = rate / (440 * 2 ** ((midi - 69) / 12)), size = Math.floor(period - 0.5), rest = period - 0.5 - size;
    const out = new Float32Array(Math.round(rate * seconds)), line = new Float32Array(size + 1);
    // Il plettro: rumore, ammorbidito perché non graffi.
    let last = 0;
    for (let i = 0; i <= size; i++) line[i] = last = 0.45 * last + 0.55 * (Math.random() * 2 - 1);
    const mean = line.reduce((a, b) => a + b, 0) / line.length;
    for (let i = 0; i <= size; i++) line[i] -= mean;
    let at = 0, before = 0;
    for (let i = 0; i < out.length; i++) {
        const now = line[at], next = line[(at + 1) % (size + 1)];
        // Il ritardo ha una parte decimale, altrimenti le note acute sarebbero stonate.
        const value = now * rest + next * (1 - rest);
        out[i] = now;
        line[at] = 0.996 * 0.5 * (value + before);
        before = value;
        at = (at + 1) % (size + 1);
    }
    const top = out.reduce((a, b) => Math.max(a, Math.abs(b)), 0);
    return out.map((x) => (x / top) * 0.5);
}

/** Suona la nota [midi] all'istante [when], per [seconds] secondi. */
export function pluck(audio, midi, when, seconds) {
    if (!cache.has(midi)) cache.set(midi, string(audio.sampleRate, midi));
    const samples = cache.get(midi), buffer = audio.createBuffer(1, samples.length, audio.sampleRate);
    buffer.copyToChannel(samples, 0);
    const source = new AudioBufferSourceNode(audio, { buffer }), gain = new GainNode(audio, { gain: 1 });
    source.connect(gain).connect(audio.destination);
    gain.gain.setValueAtTime(1, when + seconds * 0.85);
    gain.gain.linearRampToValueAtTime(0, when + seconds);
    source.start(when);
    source.stop(when + seconds);
}
