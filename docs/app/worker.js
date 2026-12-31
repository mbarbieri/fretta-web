// La lezione e l'ascolto girano qui, lontano dalla pagina: se lo schermo rallenta, l'audio non ne risente.
import { LessonRunner, TunerRunner } from "./core/core.mjs";

let runner = null;
let tuner = null;
let port = null;
let loudest = 0;
let blocks = 0;

onmessage = ({ data }) => {
    if (data.start) runner = new LessonRunner(data.start.saved, data.start.today, data.start.only);
    if (data.tuner) tuner = new TunerRunner();
    if (data.restart) runner.restart();
    if (data.skip && runner.skip()) send();
    if (data.again && runner.again()) send();
    if (data.clicks) runner.schedule(data.clicks.round, data.clicks.frames);
    if (data.port) {
        // I blocchi del microfono di prima non contano più.
        port?.close();
        port = data.port;
        port.onmessage = ({ data: { block, frame } }) => listen(block, frame);
    }
    if (data.start || data.restart) send();
};

function send() {
    postMessage({ view: runner.view(), saved: runner.save() });
}

function listen(block, frame) {
    if (tuner) {
        tuner.listen(block);
        if (++blocks % 4 === 0) postMessage(tuner.view());
        return;
    }
    if (runner.listen(block, frame)) send();
    loudest = Math.max(loudest, runner.loudness);
    if (++blocks % 6 === 0) {
        postMessage({ loudness: loudest, bent: runner.bent });
        loudest = 0;
    }
}
