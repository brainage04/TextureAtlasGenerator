package io.github.brainage04.textureatlasgenerator.image;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public final class WebPWriter {
    public static final int MAX_DIMENSION = Vp8lEncoder.MAX_DIMENSION;
    private static final int OUTPUT_BUFFER_SIZE = 1 << 16;
    private static final int FOURCC_BYTES = 4;
    private static final int CHUNK_SIZE_BYTES = Integer.BYTES;
    private static final int CHUNK_HEADER_BYTES = FOURCC_BYTES + CHUNK_SIZE_BYTES;
    private static final int RIFF_SIZE_OFFSET = FOURCC_BYTES;
    private static final int FIRST_CHUNK_OFFSET =
            RIFF_SIZE_OFFSET + CHUNK_SIZE_BYTES + FOURCC_BYTES;
    private static final int VP8L_SIZE_OFFSET = FIRST_CHUNK_OFFSET + FOURCC_BYTES;
    private static final long MAX_RIFF_PAYLOAD = 0xFFFFFFFEL;
    private static final int VP8X_PAYLOAD_BYTES = 10;
    private static final int VP8X_RESERVED_BYTES = 3;
    private static final int VP8X_FLAGS_ALPHA_ANIMATION = 0x12;
    private static final int ANIM_PAYLOAD_BYTES = 6;
    private static final int ANMF_HEADER_BYTES = 16;
    private static final int ANMF_FLAGS_NO_BLEND_NO_DISPOSE = 0x02;
    private static final int ANMF_CAPACITY_SLACK = 32;

    private WebPWriter() {}

    /** {@code argb} is overwritten. */
    public static void writeStill(
            final Path path, final int[] argb, final int width, final int height)
            throws IOException {
        try (FileChannel channel =
                FileChannel.open(
                        path,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE)) {
            final OutputStream out =
                    new BufferedOutputStream(Channels.newOutputStream(channel), OUTPUT_BUFFER_SIZE);
            out.write(ascii("RIFF"));
            out.write(new byte[CHUNK_SIZE_BYTES]);
            out.write(ascii("WEBP"));
            out.write(ascii("VP8L"));
            out.write(new byte[CHUNK_SIZE_BYTES]);
            final BitWriter bits = new BitWriter(out);
            Vp8lEncoder.encode(bits, argb, width, height);
            bits.flush();
            final long payload = bits.bytesWritten();
            if (payload % 2 == 1) {
                out.write(0);
            }
            out.flush();
            final long riffSize = FOURCC_BYTES + CHUNK_HEADER_BYTES + payload + (payload % 2);
            if (riffSize > MAX_RIFF_PAYLOAD) {
                throw new IOException("WebP file would exceed 4 GiB");
            }
            channel.write(littleEndian((int) riffSize), RIFF_SIZE_OFFSET);
            channel.write(littleEndian((int) payload), VP8L_SIZE_OFFSET);
        }
    }

    public static final class Animation implements AutoCloseable {
        private final FileChannel channel;
        private final OutputStream out;
        private final int width;
        private final int height;
        private long riffPayload = FOURCC_BYTES;
        private boolean closed;

        public Animation(final Path path, final int width, final int height, final int loopCount)
                throws IOException {
            if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
                throw new IllegalArgumentException(
                        "WebP images are limited to " + MAX_DIMENSION + " px per side");
            }
            this.width = width;
            this.height = height;
            this.channel =
                    FileChannel.open(
                            path,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING,
                            StandardOpenOption.WRITE);
            this.out =
                    new BufferedOutputStream(
                            Channels.newOutputStream(this.channel), OUTPUT_BUFFER_SIZE);
            this.out.write(ascii("RIFF"));
            this.out.write(new byte[CHUNK_SIZE_BYTES]);
            this.out.write(ascii("WEBP"));

            final ByteBuffer vp8x =
                    ByteBuffer.allocate(VP8X_PAYLOAD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            vp8x.put((byte) VP8X_FLAGS_ALPHA_ANIMATION);
            vp8x.put(new byte[VP8X_RESERVED_BYTES]);
            putUint24(vp8x, width - 1);
            putUint24(vp8x, height - 1);
            this.chunk("VP8X", vp8x.array());

            final ByteBuffer anim =
                    ByteBuffer.allocate(ANIM_PAYLOAD_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            anim.putInt(0); // transparent background
            anim.putShort((short) loopCount);
            this.chunk("ANIM", anim.array());
        }

        /** {@code argb} is overwritten. */
        public void addFrame(final int[] argb, final int durationMillis) throws IOException {
            final ByteArrayOutputStream frame = new ByteArrayOutputStream(argb.length);
            final BitWriter bits = new BitWriter(frame);
            Vp8lEncoder.encode(bits, argb, this.width, this.height);
            bits.flush();
            final byte[] vp8l = frame.toByteArray();

            final ByteArrayOutputStream anmf =
                    new ByteArrayOutputStream(vp8l.length + ANMF_CAPACITY_SLACK);
            final ByteBuffer header =
                    ByteBuffer.allocate(ANMF_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            putUint24(header, 0);
            putUint24(header, 0);
            putUint24(header, this.width - 1);
            putUint24(header, this.height - 1);
            putUint24(header, durationMillis);
            header.put((byte) ANMF_FLAGS_NO_BLEND_NO_DISPOSE);
            anmf.write(header.array());
            anmf.write(ascii("VP8L"));
            anmf.write(littleEndian(vp8l.length).array());
            anmf.write(vp8l);
            if (vp8l.length % 2 == 1) {
                anmf.write(0);
            }
            this.chunk("ANMF", anmf.toByteArray());
        }

        private void chunk(final String type, final byte[] payload) throws IOException {
            this.out.write(ascii(type));
            this.out.write(littleEndian(payload.length).array());
            this.out.write(payload);
            if (payload.length % 2 == 1) {
                this.out.write(0);
            }
            this.riffPayload += CHUNK_HEADER_BYTES + payload.length + (payload.length % 2);
            if (this.riffPayload > MAX_RIFF_PAYLOAD) {
                throw new IOException("WebP file would exceed 4 GiB");
            }
        }

        @Override
        public void close() throws IOException {
            if (this.closed) {
                return;
            }
            this.closed = true;
            try {
                this.out.flush();
                this.channel.write(littleEndian((int) this.riffPayload), RIFF_SIZE_OFFSET);
            } finally {
                this.channel.close();
            }
        }
    }

    private static void putUint24(final ByteBuffer buffer, final int value) {
        buffer.put((byte) value);
        buffer.put((byte) (value >>> Byte.SIZE));
        buffer.put((byte) (value >>> 2 * Byte.SIZE));
    }

    private static ByteBuffer littleEndian(final int value) {
        return ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(0, value);
    }

    private static byte[] ascii(final String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
