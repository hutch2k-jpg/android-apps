package com.mike.pushtotalk;

/**
 * IMA ADPCM codec (4 bits per sample, 4:1 compression vs 16-bit PCM),
 * implemented in pure Java with no dependencies.
 *
 * Each encoded frame is self-contained: the packet header carries the
 * encoder state (predictor + step index) at the start of the frame, and
 * the decoder initialises from that state. Losing or reordering packets
 * therefore never desynchronises the decoder.
 */
public class Adpcm {

    private static final int[] STEP_TABLE = {
            7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31,
            34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143,
            157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544,
            598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707,
            1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871,
            5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
            15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    };

    private static final int[] INDEX_TABLE = {
            -1, -1, -1, -1, 2, 4, 6, 8,
            -1, -1, -1, -1, 2, 4, 6, 8
    };

    public static class Encoder {
        private int predictor;
        private int index;

        public void reset() {
            predictor = 0;
            index = 0;
        }

        public int getPredictor() { return predictor; }
        public int getIndex() { return index; }

        /** Encode samples[off..off+len) into packed nibbles (low nibble first). */
        public byte[] encode(short[] samples, int off, int len) {
            byte[] out = new byte[(len + 1) / 2];
            for (int i = 0; i < len; i++) {
                int sample = samples[off + i];
                int step = STEP_TABLE[index];
                int diff = sample - predictor;
                int code = 0;
                if (diff < 0) {
                    code = 8;
                    diff = -diff;
                }
                int quant = step >> 3;
                if (diff >= step) { code |= 4; diff -= step; quant += step; }
                if (diff >= step >> 1) { code |= 2; diff -= step >> 1; quant += step >> 1; }
                if (diff >= step >> 2) { code |= 1; quant += step >> 2; }
                predictor += (code & 8) != 0 ? -quant : quant;
                predictor = clamp(predictor);
                index = clampIndex(index + INDEX_TABLE[code]);
                if ((i & 1) == 0) out[i / 2] = (byte) code;
                else out[i / 2] |= (byte) (code << 4);
            }
            return out;
        }
    }

    public static class Decoder {
        private int predictor;
        private int index;

        /** Initialise from the state carried in the packet header. */
        public void reset(int predictor, int index) {
            this.predictor = clamp(predictor);
            this.index = clampIndex(index);
        }

        /** Decode count samples from packed nibbles (low nibble first). */
        public short[] decode(byte[] data, int off, int count) {
            short[] out = new short[count];
            for (int i = 0; i < count; i++) {
                int packed = data[off + i / 2] & 0xff;
                int code = (i & 1) == 0 ? packed & 0x0f : (packed >> 4) & 0x0f;
                int step = STEP_TABLE[index];
                int quant = step >> 3;
                if ((code & 4) != 0) quant += step;
                if ((code & 2) != 0) quant += step >> 1;
                if ((code & 1) != 0) quant += step >> 2;
                predictor += (code & 8) != 0 ? -quant : quant;
                predictor = clamp(predictor);
                index = clampIndex(index + INDEX_TABLE[code]);
                out[i] = (short) predictor;
            }
            return out;
        }
    }

    private static int clamp(int v) {
        return Math.max(-32768, Math.min(32767, v));
    }

    private static int clampIndex(int v) {
        return Math.max(0, Math.min(88, v));
    }
}
