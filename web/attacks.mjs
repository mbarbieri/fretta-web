// Dove comincia ogni corda a vuoto in una registrazione, secondo la lista di ciò che è stato suonato.
import { readFileSync } from "node:fs";

export function attacks(file) {
    const wav = readFileSync(file);
    const pcm = Array.from({ length: (wav.length - 44) / 2 }, (_, i) => wav.readInt16LE(44 + 2 * i) / 32768);
    const size = 480, level = [];
    for (let i = 0; i + size <= pcm.length; i += size) level.push(Math.sqrt(pcm.slice(i, i + size).reduce((s, x) => s + x * x, 0) / size));
    const loud = Math.max(...level) / 12, found = [];
    for (let i = 5; i < level.length; i++) if (level[i] > loud && level[i] > level[i - 3] * 2.5 && i - (found.at(-1) ?? -100) > 40) found.push(i);
    const order = [40, 45, 50, 55, 59, 64].flatMap((m) => [m, m, m]);
    if (found.length !== order.length) throw new Error(`attacchi: ${found.length} invece di ${order.length}`);
    // Di ogni corda basta la seconda pennata.
    return found.map((i, n) => ({ midi: order[n], at: Math.max(0, i / 100 - 0.03) })).filter((_, n) => n % 3 === 1);
}
