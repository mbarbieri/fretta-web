// Raccoglie il microfono in blocchi di 10 ms e li manda alla lezione.
class Mic extends AudioWorkletProcessor {
    constructor(options) {
        super();
        this.size = options.processorOptions.block;
        this.block = new Float32Array(this.size);
        this.filled = 0;
        this.next = -1;
        this.port.onmessage = ({ data }) => { this.out = data; };
    }

    process(inputs) {
        const input = inputs[0][0];
        const length = input ? input.length : 128;
        // Un salto dell'orologio è audio perso: si riempie di silenzio, così i tempi restano giusti.
        if (this.next >= 0 && currentFrame > this.next) this.add(null, currentFrame - this.next);
        this.add(input, length);
        this.next = currentFrame + length;
        return true;
    }

    add(samples, length) {
        for (let i = 0; i < length; i++) {
            this.block[this.filled++] = samples ? samples[i] : 0;
            if (this.filled === this.size) {
                this.out?.postMessage(this.block, [this.block.buffer]);
                this.block = new Float32Array(this.size);
                this.filled = 0;
            }
        }
    }
}
registerProcessor("mic", Mic);
