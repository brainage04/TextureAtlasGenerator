package io.github.brainage04.textureatlasgenerator.atlas;

import io.github.brainage04.textureatlasgenerator.image.PngStreamWriter;
import io.github.brainage04.textureatlasgenerator.image.WebPWriter;
import java.io.IOException;
import java.nio.file.Path;

abstract sealed class AtlasImage permits AtlasImage.Png, AtlasImage.WebP {
    static final int ALPHA_OFFSET = Integer.BYTES - 1;
    static final int BYTE_MASK = 0xFF;
    static final int ALPHA_SHIFT = Integer.SIZE - Byte.SIZE;
    static final int RED_SHIFT = 2 * Byte.SIZE;
    static final int GREEN_SHIFT = Byte.SIZE;

    private static final int HEADROOM_NUMERATOR = 5;
    private static final int HEADROOM_DENOMINATOR = 4;
    private static final int BYTES_TO_MIB_SHIFT = 20;

    enum EnumFormat {
        WEBP("webp"),
        PNG("png");

        private final String extension;

        EnumFormat(final String extension) {
            this.extension = extension;
        }

        String extension() {
            return this.extension;
        }
    }

    /**
     * WebP needs the whole image in memory; PNG is streamed, so it is used when the heap cannot
     * hold the image.
     */
    static Choice choose(final int side) {
        if (side > WebPWriter.MAX_DIMENSION) {
            throw new IllegalArgumentException(
                    side + " px exceeds WebP's " + WebPWriter.MAX_DIMENSION + " px limit");
        }
        final Runtime runtime = Runtime.getRuntime();
        final long available = runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory());
        final long needed =
                (long) side * side * Integer.BYTES * HEADROOM_NUMERATOR / HEADROOM_DENOMINATOR;
        if (needed > available) {
            return new Choice(
                    EnumFormat.PNG,
                    "a "
                            + side
                            + " px WebP needs about "
                            + (needed >> BYTES_TO_MIB_SHIFT)
                            + " MiB of free memory; "
                            + (available >> BYTES_TO_MIB_SHIFT)
                            + " MiB is available");
        }
        return new Choice(EnumFormat.WEBP, null);
    }

    record Choice(EnumFormat format, String fallbackReason) {}

    static AtlasImage open(
            final EnumFormat format, final Path path, final int width, final int height)
            throws IOException {
        return format == EnumFormat.WEBP
                ? new WebP(path, width, height)
                : new Png(path, width, height);
    }

    abstract void writeRows(byte[] rgba, int offset, int rows) throws IOException;

    abstract void finish() throws IOException;

    abstract void abort();

    static final class Png extends AtlasImage {
        private final PngStreamWriter writer;

        Png(final Path path, final int width, final int height) throws IOException {
            this.writer = new PngStreamWriter(path, width, height);
        }

        @Override
        void writeRows(final byte[] rgba, final int offset, final int rows) throws IOException {
            this.writer.writeRows(rgba, offset, rows);
        }

        @Override
        void finish() throws IOException {
            this.writer.close();
        }

        @Override
        void abort() {
            this.writer.abort();
        }
    }

    static final class WebP extends AtlasImage {
        private final Path path;
        private final int width;
        private final int height;
        private int[] argb;
        private int rowsWritten;

        WebP(final Path path, final int width, final int height) {
            this.path = path;
            this.width = width;
            this.height = height;
            this.argb = new int[Math.multiplyExact(width, height)];
        }

        @Override
        void writeRows(final byte[] rgba, final int offset, final int rows) {
            final int target = this.rowsWritten * this.width;
            int source = offset;
            for (int pixel = 0; pixel < rows * this.width; pixel++) {
                this.argb[target + pixel] =
                        (rgba[source + ALPHA_OFFSET] & BYTE_MASK) << ALPHA_SHIFT
                                | (rgba[source] & BYTE_MASK) << RED_SHIFT
                                | (rgba[source + 1] & BYTE_MASK) << GREEN_SHIFT
                                | (rgba[source + 2] & BYTE_MASK);
                source += Integer.BYTES;
            }
            this.rowsWritten += rows;
        }

        @Override
        void finish() throws IOException {
            if (this.rowsWritten != this.height) {
                throw new IllegalStateException(
                        "WebP finished after " + this.rowsWritten + " of " + this.height + " rows");
            }
            final int[] pixels = this.argb;
            this.argb = null;
            WebPWriter.writeStill(this.path, pixels, this.width, this.height);
        }

        @Override
        void abort() {
            this.argb = null;
        }
    }
}
