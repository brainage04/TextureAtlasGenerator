package io.github.brainage04.textureatlasgenerator.image;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * Writes an 8-bit RGBA PNG one band of scanlines at a time, so images far larger than memory (or
 * than WebP's 16383 px limit) can be encoded.
 */
public final class PngStreamWriter implements AutoCloseable {
    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int CHUNK_DATA_LIMIT = 1 << 20;
    private static final int DEFLATE_BUFFER_SIZE = 64 * 1024;
    private static final int OUTPUT_BUFFER_SIZE = 1 << 16;
    private static final int BYTES_PER_PIXEL = 4;
    private static final int FILTER_NONE = 0;
    private static final int FILTER_SUB = 1;
    private static final int FILTER_UP = 2;
    private static final int FILTER_AVERAGE = 3;
    private static final int FILTER_PAETH = 4;
    private static final int FILTER_COUNT = FILTER_PAETH + 1;
    private static final int IHDR_LENGTH = 13;
    private static final int IHDR_HEIGHT_OFFSET = Integer.BYTES;
    private static final int IHDR_BIT_DEPTH_OFFSET = 2 * Integer.BYTES;
    private static final int IHDR_COLOR_TYPE_OFFSET = IHDR_BIT_DEPTH_OFFSET + 1;
    private static final int BIT_DEPTH = Byte.SIZE;
    private static final int COLOR_TYPE_RGBA = 6;
    private static final int FIRST_BYTE_SHIFT = Integer.SIZE - Byte.SIZE;
    private static final int SECOND_BYTE_SHIFT = Integer.SIZE - 2 * Byte.SIZE;
    private static final int THIRD_BYTE_SHIFT = Byte.SIZE;

    private final OutputStream out;
    private final int height;
    private final int rowBytes;
    private final Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
    private final CRC32 crc = new CRC32();
    private final byte[] chunkData = new byte[CHUNK_DATA_LIMIT];
    private final byte[] deflateBuffer = new byte[DEFLATE_BUFFER_SIZE];
    private final byte[][] filtered = new byte[FILTER_COUNT][];
    private final byte[] previousRow;
    private int chunkLength;
    private int rowsWritten;
    private boolean closed;

    public PngStreamWriter(final Path path, final int width, final int height) throws IOException {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Invalid PNG size " + width + 'x' + height);
        }
        this.out = new BufferedOutputStream(Files.newOutputStream(path), OUTPUT_BUFFER_SIZE);
        this.height = height;
        this.rowBytes = Math.multiplyExact(width, BYTES_PER_PIXEL);
        for (int filter = 0; filter < this.filtered.length; filter++) {
            this.filtered[filter] = new byte[this.rowBytes + 1];
            this.filtered[filter][0] = (byte) filter;
        }
        this.previousRow = new byte[this.rowBytes];

        this.out.write(SIGNATURE);
        final byte[] header = new byte[IHDR_LENGTH];
        putInt(header, 0, width);
        putInt(header, IHDR_HEIGHT_OFFSET, height);
        header[IHDR_BIT_DEPTH_OFFSET] = BIT_DEPTH;
        header[IHDR_COLOR_TYPE_OFFSET] = COLOR_TYPE_RGBA;
        this.writeChunk("IHDR", header, header.length);
    }

    public void writeRows(final byte[] rgba, final int offset, final int rows) throws IOException {
        if (this.rowsWritten + rows > this.height) {
            throw new IllegalStateException("Too many PNG rows");
        }
        for (int row = 0; row < rows; row++) {
            final int start = offset + row * this.rowBytes;
            this.deflate(this.filterRow(rgba, start), false);
            System.arraycopy(rgba, start, this.previousRow, 0, this.rowBytes);
        }
        this.rowsWritten += rows;
        if (this.rowsWritten == this.height) {
            this.deflate(null, true);
            this.flushChunk();
        }
    }

    @Override
    public void close() throws IOException {
        if (this.closed) {
            return;
        }
        this.closed = true;
        try {
            if (this.rowsWritten != this.height) {
                throw new IllegalStateException(
                        "PNG closed after " + this.rowsWritten + " of " + this.height + " rows");
            }
            this.writeChunk("IEND", new byte[0], 0);
        } finally {
            this.deflater.end();
            this.out.close();
        }
    }

    public void abort() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        this.deflater.end();
        try {
            this.out.close();
        } catch (IOException ignored) {
            // The partial file is deleted by the caller.
        }
    }

    private byte[] filterRow(final byte[] rgba, final int start) {
        final byte[] prior = this.previousRow;
        long bestScore = Long.MAX_VALUE;
        int bestFilter = 0;
        for (int filter = 0; filter < this.filtered.length; filter++) {
            final byte[] target = this.filtered[filter];
            long score = 0;
            for (int i = 0; i < this.rowBytes; i++) {
                final int raw = Byte.toUnsignedInt(rgba[start + i]);
                final int left =
                        i >= BYTES_PER_PIXEL
                                ? Byte.toUnsignedInt(rgba[start + i - BYTES_PER_PIXEL])
                                : 0;
                final int up = Byte.toUnsignedInt(prior[i]);
                final int upLeft =
                        i >= BYTES_PER_PIXEL ? Byte.toUnsignedInt(prior[i - BYTES_PER_PIXEL]) : 0;
                final int value =
                        switch (filter) {
                            case FILTER_NONE -> raw;
                            case FILTER_SUB -> raw - left;
                            case FILTER_UP -> raw - up;
                            case FILTER_AVERAGE -> raw - ((left + up) >>> 1);
                            default -> raw - paeth(left, up, upLeft);
                        };
                final byte encoded = (byte) value;
                target[i + 1] = encoded;
                score += Math.abs(encoded);
            }
            if (score < bestScore) {
                bestScore = score;
                bestFilter = filter;
            }
        }
        return this.filtered[bestFilter];
    }

    private static int paeth(final int left, final int up, final int upLeft) {
        final int estimate = left + up - upLeft;
        final int distanceLeft = Math.abs(estimate - left);
        final int distanceUp = Math.abs(estimate - up);
        final int distanceUpLeft = Math.abs(estimate - upLeft);
        if (distanceLeft <= distanceUp && distanceLeft <= distanceUpLeft) {
            return left;
        }
        return distanceUp <= distanceUpLeft ? up : upLeft;
    }

    private void deflate(final byte[] input, final boolean finish) throws IOException {
        if (input != null) {
            this.deflater.setInput(input);
        }
        if (finish) {
            this.deflater.finish();
        }
        while (finish ? !this.deflater.finished() : !this.deflater.needsInput()) {
            final int produced = this.deflater.deflate(this.deflateBuffer);
            int offset = 0;
            while (offset < produced) {
                final int copied = Math.min(produced - offset, CHUNK_DATA_LIMIT - this.chunkLength);
                System.arraycopy(
                        this.deflateBuffer, offset, this.chunkData, this.chunkLength, copied);
                this.chunkLength += copied;
                offset += copied;
                if (this.chunkLength == CHUNK_DATA_LIMIT) {
                    this.flushChunk();
                }
            }
        }
    }

    private void flushChunk() throws IOException {
        if (this.chunkLength > 0) {
            this.writeChunk("IDAT", this.chunkData, this.chunkLength);
            this.chunkLength = 0;
        }
    }

    private void writeChunk(final String type, final byte[] data, final int length)
            throws IOException {
        final byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        final byte[] word = new byte[Integer.BYTES];
        putInt(word, 0, length);
        this.out.write(word);
        this.out.write(typeBytes);
        this.out.write(data, 0, length);
        this.crc.reset();
        this.crc.update(typeBytes);
        this.crc.update(data, 0, length);
        putInt(word, 0, (int) this.crc.getValue());
        this.out.write(word);
    }

    private static void putInt(final byte[] target, final int offset, final int value) {
        target[offset] = (byte) (value >>> FIRST_BYTE_SHIFT);
        target[offset + 1] = (byte) (value >>> SECOND_BYTE_SHIFT);
        target[offset + 2] = (byte) (value >>> THIRD_BYTE_SHIFT);
        target[offset + Integer.BYTES - 1] = (byte) value;
    }
}
