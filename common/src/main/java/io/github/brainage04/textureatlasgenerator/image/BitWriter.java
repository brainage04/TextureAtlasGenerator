package io.github.brainage04.textureatlasgenerator.image;

import java.io.IOException;
import java.io.OutputStream;

/** Writes bits least-significant first, as the WebP lossless bitstream requires. */
final class BitWriter {
    private static final int BYTE_MASK = (1 << Byte.SIZE) - 1;

    private final OutputStream out;
    private long buffer;
    private int used;
    private long bytesWritten;

    BitWriter(final OutputStream out) {
        this.out = out;
    }

    void write(final int value, final int count) throws IOException {
        if (count == 0) {
            return;
        }
        this.buffer |= (value & ((1L << count) - 1)) << this.used;
        this.used += count;
        while (this.used >= Byte.SIZE) {
            this.out.write((int) this.buffer & BYTE_MASK);
            this.buffer >>>= Byte.SIZE;
            this.used -= Byte.SIZE;
            this.bytesWritten++;
        }
    }

    void flush() throws IOException {
        if (this.used > 0) {
            this.out.write((int) this.buffer & BYTE_MASK);
            this.bytesWritten++;
            this.buffer = 0;
            this.used = 0;
        }
    }

    long bytesWritten() {
        return this.bytesWritten;
    }
}
