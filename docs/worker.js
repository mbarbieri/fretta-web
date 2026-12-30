// La lezione e l'ascolto girano qui, lontano dalla pagina: se lo schermo rallenta, l'audio non ne risente.
import { LessonRunner } from "./core/core.mjs";

let runner = null;
let port = null;
let loudest = 0;
let blocks = 0;

onmessage = ({ data }) => {
    if (data.start) runner = new LessonRunner(data.start.saved, data.start.today);
    if (data.restart) runner.restart();
    if (data.port) {
        // I blocchi del microfono di prima non contano più.
        port?.close();
        port = data.port;
        port.onmessage = ({ data: block }) => listen(block);
    }
    if (data.start || data.restart) send();
};

function send() {
    postMessage({ view: runner.view(), saved: runner.save() });
}

function listen(block) {
    if (runner.listen(block)) send();
    loudest = Math.max(loudest, runner.loudness);
    if (++blocks % 6 === 0) {
        postMessage({ loudness: loudest });
        loudest = 0;
    }
}
