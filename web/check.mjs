// Le due lingue devono avere le stesse voci, dello stesso tipo.
import { languages } from "../docs/app/strings.js";
const shape = (v, at = "") => (v && typeof v === "object" ? Object.entries(v).flatMap(([k, x]) => shape(x, `${at}.${k}`)) : [`${at}:${typeof v}${typeof v === "function" ? v.length : ""}`]);
const [a, b] = Object.values(languages).map((l) => shape(l));
const wrong = [...a.filter((x) => !b.includes(x)), ...b.filter((x) => !a.includes(x))];
if (wrong.length) { console.error("Voci diverse:", wrong); process.exit(1); }
console.log(`${a.length} voci in ${Object.keys(languages).length} lingue`);
