package io.github.brainage04.textureatlasgenerator.image;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Encodes an ARGB image as a WebP lossless (VP8L) bitstream, following RFC 9649.
 *
 * <p>Decisions do not depend on the prefix codes, so the image is scanned twice, once to gather
 * symbol statistics and once to write, without storing the symbol stream.
 */
final class Vp8lEncoder {
    /** libwebp's WEBP_MAX_DIMENSION; the 14-bit header could express 16384. */
    static final int MAX_DIMENSION = 16383;

    private static final int NUM_LENGTH_CODES = 24;
    private static final int NUM_DISTANCE_CODES = 40;
    private static final int MIN_MATCH = 3;
    private static final int MAX_MATCH = 4096;
    private static final int WINDOW_BITS = 20;
    private static final int WINDOW = 1 << WINDOW_BITS;
    private static final int DISTANCE_MAP_CODES = 120;
    private static final int MAX_DISTANCE = (1 << WINDOW_BITS) - DISTANCE_MAP_CODES;
    private static final int HASH_BITS = 18;
    private static final int MAX_CHAIN = 48;
    private static final int CACHE_BITS = 10;
    private static final int PREDICTOR_BITS = 4;

    private static final int GREEN_SHIFT = Byte.SIZE;
    private static final int RED_SHIFT = 2 * Byte.SIZE;
    private static final int ALPHA_SHIFT = 3 * Byte.SIZE;
    private static final int CHANNEL_MASK = 0xFF;
    private static final int CHANNEL_MAX = CHANNEL_MASK;
    private static final int CHANNEL_VALUES = CHANNEL_MASK + 1;
    private static final int OPAQUE_BLACK = 0xFF000000;
    private static final int GREEN_ALPHA_MASK = 0xFF00FF00;
    private static final int LOW_BIT_CLEAR_MASK = 0xFEFEFEFE;

    private static final int HEADER_SIGNATURE = 0x2F;
    private static final int DIMENSION_BITS = 14;
    private static final int VERSION_FIELD_BITS = 3;
    private static final int TILE_SIZE_FIELD_BITS = 3;
    private static final int COLOR_CACHE_FIELD_BITS = 4;
    private static final int MAX_CODE_LENGTH = 15;
    private static final double REPEAT_RATIO_THRESHOLD = 0.5;

    private static final int MIN_TILE_BITS = 3;
    private static final int MAX_TILE_BITS = 9;
    private static final int MAX_TILES = 4096;

    private static final int MODE_BLACK = 0;
    private static final int MODE_LEFT = 1;
    private static final int MODE_TOP = 2;
    private static final int MODE_TOP_RIGHT = 3;
    private static final int MODE_TOP_LEFT = 4;
    private static final int MODE_AVERAGE_LEFT_TOP_RIGHT_TOP = 5;
    private static final int MODE_AVERAGE_LEFT_TOP_LEFT = 6;
    private static final int MODE_AVERAGE_LEFT_TOP = 7;
    private static final int MODE_AVERAGE_TOP_LEFT_TOP = 8;
    private static final int MODE_AVERAGE_TOP_TOP_RIGHT = 9;
    private static final int MODE_AVERAGE_PAIRS = 10;
    private static final int MODE_SELECT = 11;
    private static final int MODE_CLAMP_ADD_SUBTRACT_FULL = 12;
    private static final int PREDICTOR_MODE_COUNT = 14;

    private static final int LENGTH_SYMBOL_BASE = CHANNEL_VALUES;
    private static final int CACHE_SYMBOL_BASE = CHANNEL_VALUES + NUM_LENGTH_CODES;
    private static final int BLUE_OFFSET = CHANNEL_VALUES;
    private static final int ALPHA_OFFSET = 2 * CHANNEL_VALUES;
    private static final int DISTANCE_OFFSET = 3 * CHANNEL_VALUES;

    private static final int PART_GREEN = 0;
    private static final int PART_RED = 1;
    private static final int PART_BLUE = 2;
    private static final int PART_ALPHA = 3;
    private static final int PART_DISTANCE = 4;
    private static final int PART_COUNT = 5;
    private static final int STATS_PER_PART = 3;
    private static final int STAT_TOTAL = 0;
    private static final int STAT_SUM = 1;
    private static final int STAT_USED = 2;
    private static final int STATS_LENGTH = PART_COUNT * STATS_PER_PART;

    private static final int PREFIX_DIRECT_LIMIT = 4;
    private static final int XLOG2X_TABLE_SIZE = 4096;

    private static final int CACHE_HASH_MULTIPLIER = 0x1E35A7BD;
    private static final long HASH_MULTIPLIER_FIRST = 0x9E3779B1L;
    private static final long HASH_MULTIPLIER_SECOND = 0x85EBCA77L;
    private static final long HASH_MULTIPLIER_THIRD = 0xC2B2AE3DL;
    private static final long HASH_MULTIPLIER_FINAL = 0x165667B1L;
    private static final int HASH_MIX_SHIFT = 29;

    private static final int PLANE_RADIUS = 8;
    private static final int PLANE_WIDTH = 2 * PLANE_RADIUS + 1;

    /** RFC 9649 distance map: (xi, yi) for distance codes 1..120. */
    private static final int[] DISTANCE_MAP = {
        0, 1, 1, 0, 1, 1, -1, 1, 0, 2, 2, 0, 1, 2, -1, 2, 2, 1, -2, 1, 2, 2, -2, 2, 0, 3, 3, 0, 1,
                3, -1, 3,
        3, 1, -3, 1, 2, 3, -2, 3, 3, 2, -3, 2, 0, 4, 4, 0, 1, 4, -1, 4, 4, 1, -4, 1, 3, 3, -3, 3, 2,
                4, -2, 4,
        4, 2, -4, 2, 0, 5, 3, 4, -3, 4, 4, 3, -4, 3, 5, 0, 1, 5, -1, 5, 5, 1, -5, 1, 2, 5, -2, 5, 5,
                2, -5, 2,
        4, 4, -4, 4, 3, 5, -3, 5, 5, 3, -5, 3, 0, 6, 6, 0, 1, 6, -1, 6, 6, 1, -6, 1, 2, 6, -2, 6, 6,
                2, -6, 2,
        4, 5, -4, 5, 5, 4, -5, 4, 3, 6, -3, 6, 6, 3, -6, 3, 0, 7, 7, 0, 1, 7, -1, 7, 5, 5, -5, 5, 7,
                1, -7, 1,
        4, 6, -4, 6, 6, 4, -6, 4, 2, 7, -2, 7, 7, 2, -7, 2, 3, 7, -3, 7, 7, 3, -7, 3, 5, 6, -5, 6,
                6, 5, -6, 5,
        8, 0, 4, 7, -4, 7, 7, 4, -7, 4, 8, 1, 8, 2, 6, 6, -6, 6, 8, 3, 5, 7, -5, 7, 7, 5, -7, 5, 8,
                4, 6, 7,
        -6, 7, 7, 6, -7, 6, 8, 5, 7, 7, -7, 7, 8, 6, 8, 7
    };

    private static final int[] PLANE_CODES = new int[PLANE_RADIUS * PLANE_WIDTH];

    static {
        for (int code = 0; code < DISTANCE_MAP_CODES; code++) {
            PLANE_CODES[
                            DISTANCE_MAP[2 * code + 1] * PLANE_WIDTH
                                    + DISTANCE_MAP[2 * code]
                                    + PLANE_RADIUS] =
                    code + 1;
        }
    }

    private Vp8lEncoder() {}

    /** {@code argb} is overwritten with residuals. */
    static void encode(final BitWriter out, final int[] argb, final int width, final int height)
            throws IOException {
        if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
            throw new IllegalArgumentException(
                    "WebP images are limited to " + MAX_DIMENSION + " px per side");
        }
        boolean alpha = false;
        for (int pixel : argb) {
            if (pixel >>> ALPHA_SHIFT != CHANNEL_MAX) {
                alpha = true;
                break;
            }
        }
        out.write(HEADER_SIGNATURE, Byte.SIZE);
        out.write(width - 1, DIMENSION_BITS);
        out.write(height - 1, DIMENSION_BITS);
        out.write(alpha ? 1 : 0, 1);
        out.write(0, VERSION_FIELD_BITS);

        subtractGreen(argb);
        out.write(1, 1);
        out.write(2, 2);
        if (repeatRatio(argb, width) > REPEAT_RATIO_THRESHOLD) {
            // Pixel art and upscaled cells repeat exactly; LZ77 codes raw pixels far better than
            // residuals.
            out.write(0, 1);
            writeImage(out, argb, width, height, true);
            return;
        }

        final int[] modes = chooseModes(argb, width, height);
        final int tilesWide = Math.ceilDiv(width, 1 << PREDICTOR_BITS);
        final int tilesHigh = Math.ceilDiv(height, 1 << PREDICTOR_BITS);
        out.write(1, 1);
        out.write(0, 2);
        out.write(PREDICTOR_BITS - 2, TILE_SIZE_FIELD_BITS);
        final int[] modeImage = new int[modes.length];
        for (int index = 0; index < modes.length; index++) {
            modeImage[index] = OPAQUE_BLACK | modes[index] << GREEN_SHIFT;
        }
        writeImage(out, modeImage, tilesWide, tilesHigh, false);
        toResiduals(argb, width, height, modes, tilesWide);
        out.write(0, 1);

        writeImage(out, argb, width, height, true);
    }

    static double repeatRatio(final int[] argb, final int width) {
        long repeats = 0;
        for (int index = 1; index < argb.length; index++) {
            final int pixel = argb[index];
            if (pixel == argb[index - 1] || (index >= width && pixel == argb[index - width])) {
                repeats++;
            }
        }
        return (double) repeats / argb.length;
    }

    private static void subtractGreen(final int[] argb) {
        for (int index = 0; index < argb.length; index++) {
            final int pixel = argb[index];
            final int green = (pixel >>> GREEN_SHIFT) & CHANNEL_MASK;
            final int red = (((pixel >>> RED_SHIFT) & CHANNEL_MASK) - green) & CHANNEL_MASK;
            final int blue = ((pixel & CHANNEL_MASK) - green) & CHANNEL_MASK;
            argb[index] = (pixel & GREEN_ALPHA_MASK) | red << RED_SHIFT | blue;
        }
    }

    private static int[] chooseModes(final int[] argb, final int width, final int height) {
        final int tileSize = 1 << PREDICTOR_BITS;
        final int tilesWide = Math.ceilDiv(width, tileSize);
        final int tilesHigh = Math.ceilDiv(height, tileSize);
        final int[] modes = new int[tilesWide * tilesHigh];
        final long[] cost = new long[PREDICTOR_MODE_COUNT];
        for (int tileY = 0; tileY < tilesHigh; tileY++) {
            for (int tileX = 0; tileX < tilesWide; tileX++) {
                Arrays.fill(cost, 0);
                final int yEnd = Math.min(height, (tileY + 1) * tileSize);
                final int xEnd = Math.min(width, (tileX + 1) * tileSize);
                for (int y = Math.max(1, tileY * tileSize); y < yEnd; y++) {
                    for (int x = Math.max(1, tileX * tileSize); x < xEnd; x++) {
                        final int pixel = argb[y * width + x];
                        for (int mode = 0; mode < PREDICTOR_MODE_COUNT; mode++) {
                            cost[mode] += residualCost(pixel, predict(argb, width, x, y, mode));
                        }
                    }
                }
                int best = 0;
                for (int mode = 1; mode < PREDICTOR_MODE_COUNT; mode++) {
                    if (cost[mode] < cost[best]) {
                        best = mode;
                    }
                }
                modes[tileY * tilesWide + tileX] = best;
            }
        }
        return modes;
    }

    private static int residualCost(final int pixel, final int prediction) {
        int cost = 0;
        for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
            final int delta = ((pixel >>> shift) - (prediction >>> shift)) & CHANNEL_MASK;
            cost += Math.min(delta, CHANNEL_VALUES - delta);
        }
        return cost;
    }

    /** Last to first, so every prediction still sees original pixels. */
    private static void toResiduals(
            final int[] argb,
            final int width,
            final int height,
            final int[] modes,
            final int tilesWide) {
        for (int y = height - 1; y >= 0; y--) {
            for (int x = width - 1; x >= 0; x--) {
                final int prediction;
                if (y == 0) {
                    prediction = x == 0 ? OPAQUE_BLACK : argb[x - 1];
                } else if (x == 0) {
                    prediction = argb[(y - 1) * width];
                } else {
                    prediction =
                            predict(
                                    argb,
                                    width,
                                    x,
                                    y,
                                    modes[
                                            (y >> PREDICTOR_BITS) * tilesWide
                                                    + (x >> PREDICTOR_BITS)]);
                }
                argb[y * width + x] = subtract(argb[y * width + x], prediction);
            }
        }
    }

    private static int subtract(final int pixel, final int prediction) {
        final int alpha = ((pixel >>> ALPHA_SHIFT) - (prediction >>> ALPHA_SHIFT)) & CHANNEL_MASK;
        final int red = ((pixel >>> RED_SHIFT) - (prediction >>> RED_SHIFT)) & CHANNEL_MASK;
        final int green = ((pixel >>> GREEN_SHIFT) - (prediction >>> GREEN_SHIFT)) & CHANNEL_MASK;
        final int blue = (pixel - prediction) & CHANNEL_MASK;
        return alpha << ALPHA_SHIFT | red << RED_SHIFT | green << GREEN_SHIFT | blue;
    }

    /** RFC 9649 predictor modes for a pixel not in the first row or column. */
    private static int predict(
            final int[] argb, final int width, final int x, final int y, final int mode) {
        final int index = y * width + x;
        final int left = argb[index - 1];
        final int top = argb[index - width];
        final int topLeft = argb[index - width - 1];
        final int topRight = x == width - 1 ? argb[y * width] : argb[index - width + 1];
        return switch (mode) {
            case MODE_BLACK -> OPAQUE_BLACK;
            case MODE_LEFT -> left;
            case MODE_TOP -> top;
            case MODE_TOP_RIGHT -> topRight;
            case MODE_TOP_LEFT -> topLeft;
            case MODE_AVERAGE_LEFT_TOP_RIGHT_TOP -> average(average(left, topRight), top);
            case MODE_AVERAGE_LEFT_TOP_LEFT -> average(left, topLeft);
            case MODE_AVERAGE_LEFT_TOP -> average(left, top);
            case MODE_AVERAGE_TOP_LEFT_TOP -> average(topLeft, top);
            case MODE_AVERAGE_TOP_TOP_RIGHT -> average(top, topRight);
            case MODE_AVERAGE_PAIRS -> average(average(left, topLeft), average(top, topRight));
            case MODE_SELECT -> select(left, top, topLeft);
            case MODE_CLAMP_ADD_SUBTRACT_FULL -> clampAddSubtractFull(left, top, topLeft);
            default -> clampAddSubtractHalf(average(left, top), topLeft);
        };
    }

    private static int average(final int a, final int b) {
        return (((a ^ b) & LOW_BIT_CLEAR_MASK) >>> 1) + (a & b);
    }

    private static int select(final int left, final int top, final int topLeft) {
        int distanceLeft = 0;
        int distanceTop = 0;
        for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
            final int l = (left >>> shift) & CHANNEL_MASK;
            final int t = (top >>> shift) & CHANNEL_MASK;
            final int predicted = l + t - ((topLeft >>> shift) & CHANNEL_MASK);
            distanceLeft += Math.abs(predicted - l);
            distanceTop += Math.abs(predicted - t);
        }
        return distanceLeft < distanceTop ? left : top;
    }

    private static int clampAddSubtractFull(final int a, final int b, final int c) {
        int result = 0;
        for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
            final int value =
                    ((a >>> shift) & CHANNEL_MASK)
                            + ((b >>> shift) & CHANNEL_MASK)
                            - ((c >>> shift) & CHANNEL_MASK);
            result |= Math.clamp(value, 0, CHANNEL_MAX) << shift;
        }
        return result;
    }

    private static int clampAddSubtractHalf(final int a, final int b) {
        int result = 0;
        for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
            final int av = (a >>> shift) & CHANNEL_MASK;
            final int value = av + (av - ((b >>> shift) & CHANNEL_MASK)) / 2;
            result |= Math.clamp(value, 0, CHANNEL_MAX) << shift;
        }
        return result;
    }

    private static void writeImage(
            final BitWriter out,
            final int[] pixels,
            final int width,
            final int height,
            final boolean main)
            throws IOException {
        final int cacheBits = main ? CACHE_BITS : 0;
        if (cacheBits > 0) {
            out.write(1, 1);
            out.write(cacheBits, COLOR_CACHE_FIELD_BITS);
        } else {
            out.write(0, 1);
        }
        final Layout layout = new Layout(CACHE_SYMBOL_BASE + (cacheBits > 0 ? 1 << cacheBits : 0));

        final int tileBits = main ? tileBits(width, height) : 0;
        final int tilesWide = Math.ceilDiv(width, 1 << tileBits);
        final int tileCount = main ? tilesWide * Math.ceilDiv(height, 1 << tileBits) : 1;
        final int[][] tileHistograms = new int[tileCount][];
        final ITokenSink counter =
                new ITokenSink() {
                    private int[] histogram(final int position) {
                        final int tile = main ? tileOf(position, width, tileBits, tilesWide) : 0;
                        int[] histogram = tileHistograms[tile];
                        if (histogram == null) {
                            histogram = new int[layout.size];
                            tileHistograms[tile] = histogram;
                        }
                        return histogram;
                    }

                    @Override
                    public void literal(final int position, final int argb) {
                        final int[] histogram = this.histogram(position);
                        histogram[(argb >>> GREEN_SHIFT) & CHANNEL_MASK]++;
                        histogram[layout.red + ((argb >>> RED_SHIFT) & CHANNEL_MASK)]++;
                        histogram[layout.blue + (argb & CHANNEL_MASK)]++;
                        histogram[layout.alpha + (argb >>> ALPHA_SHIFT)]++;
                    }

                    @Override
                    public void cache(final int position, final int index) {
                        this.histogram(position)[CACHE_SYMBOL_BASE + index]++;
                    }

                    @Override
                    public void copy(final int position, final int length, final int distanceCode) {
                        final int[] histogram = this.histogram(position);
                        histogram[LENGTH_SYMBOL_BASE + prefix(length)]++;
                        histogram[layout.distance + prefix(distanceCode)]++;
                    }
                };
        tokenize(pixels, width, main, cacheBits, counter);

        final int[] tileGroup = new int[tileCount];
        final List<int[]> groups =
                main
                        ? cluster(tileHistograms, layout, tileGroup)
                        : singleGroup(tileHistograms, layout);
        if (main) {
            if (groups.size() > 1) {
                out.write(1, 1);
                out.write(tileBits - 2, TILE_SIZE_FIELD_BITS);
                final int[] entropyImage = new int[tileCount];
                for (int tile = 0; tile < tileCount; tile++) {
                    entropyImage[tile] = OPAQUE_BLACK | tileGroup[tile] << GREEN_SHIFT;
                }
                writeImage(out, entropyImage, tilesWide, tileCount / tilesWide, false);
            } else {
                out.write(0, 1);
            }
        }

        final PrefixCode[][] codes = new PrefixCode[groups.size()][PART_COUNT];
        for (int group = 0; group < groups.size(); group++) {
            final int[] histogram = groups.get(group);
            for (int part = 0; part < PART_COUNT; part++) {
                codes[group][part] =
                        PrefixCode.build(layout.part(histogram, part), MAX_CODE_LENGTH);
                codes[group][part].writeLengths(out);
            }
        }
        final IOException[] failure = new IOException[1];
        final ITokenSink writer =
                new ITokenSink() {
                    private PrefixCode[] codes(final int position) {
                        return codes[
                                main && groups.size() > 1
                                        ? tileGroup[tileOf(position, width, tileBits, tilesWide)]
                                        : 0];
                    }

                    @Override
                    public void literal(final int position, final int argb) {
                        final PrefixCode[] group = this.codes(position);
                        try {
                            group[PART_GREEN].writeSymbol(
                                    out, (argb >>> GREEN_SHIFT) & CHANNEL_MASK);
                            group[PART_RED].writeSymbol(out, (argb >>> RED_SHIFT) & CHANNEL_MASK);
                            group[PART_BLUE].writeSymbol(out, argb & CHANNEL_MASK);
                            group[PART_ALPHA].writeSymbol(out, argb >>> ALPHA_SHIFT);
                        } catch (IOException error) {
                            failure[0] = error;
                        }
                    }

                    @Override
                    public void cache(final int position, final int index) {
                        try {
                            this.codes(position)[PART_GREEN].writeSymbol(
                                    out, CACHE_SYMBOL_BASE + index);
                        } catch (IOException error) {
                            failure[0] = error;
                        }
                    }

                    @Override
                    public void copy(final int position, final int length, final int distanceCode) {
                        final PrefixCode[] group = this.codes(position);
                        try {
                            group[PART_GREEN].writeSymbol(out, LENGTH_SYMBOL_BASE + prefix(length));
                            writeExtraBits(out, length);
                            group[PART_DISTANCE].writeSymbol(out, prefix(distanceCode));
                            writeExtraBits(out, distanceCode);
                        } catch (IOException error) {
                            failure[0] = error;
                        }
                    }
                };
        tokenize(pixels, width, main, cacheBits, writer);
        if (failure[0] != null) {
            throw failure[0];
        }
    }

    private static int tileOf(
            final int position, final int width, final int tileBits, final int tilesWide) {
        final int y = position / width;
        final int x = position - y * width;
        return (y >> tileBits) * tilesWide + (x >> tileBits);
    }

    private static int tileBits(final int width, final int height) {
        int bits = MIN_TILE_BITS;
        while (bits < MAX_TILE_BITS
                && (long) Math.ceilDiv(width, 1 << bits) * Math.ceilDiv(height, 1 << bits)
                        > MAX_TILES) {
            bits++;
        }
        return bits;
    }

    private record Layout(int green, int red, int blue, int alpha, int distance, int size) {
        Layout(final int greenSize) {
            this(
                    0,
                    greenSize,
                    greenSize + BLUE_OFFSET,
                    greenSize + ALPHA_OFFSET,
                    greenSize + DISTANCE_OFFSET,
                    greenSize + DISTANCE_OFFSET + NUM_DISTANCE_CODES);
        }

        int start(final int part) {
            return switch (part) {
                case PART_GREEN -> this.green;
                case PART_RED -> this.red;
                case PART_BLUE -> this.blue;
                case PART_ALPHA -> this.alpha;
                default -> this.distance;
            };
        }

        int end(final int part) {
            return part == PART_DISTANCE ? this.size : this.start(part + 1);
        }

        int[] part(final int[] histogram, final int part) {
            return Arrays.copyOfRange(histogram, this.start(part), this.end(part));
        }
    }

    private static List<int[]> singleGroup(final int[][] tileHistograms, final Layout layout) {
        return List.of(tileHistograms[0] != null ? tileHistograms[0] : new int[layout.size]);
    }

    private static final double SYMBOL_HEADER_BITS = 4.0;
    private static final double PART_HEADER_BITS = 40.0;
    private static final double GROUP_HEADER_BITS = PART_COUNT * PART_HEADER_BITS;
    private static final int MAX_GROUPS = 256;

    private static List<int[]> cluster(
            final int[][] tileHistograms, final Layout layout, final int[] tileGroup) {
        final List<int[]> groups = new ArrayList<>();
        final List<double[]> stats = new ArrayList<>();
        final int[] nonZero = new int[layout.size];
        for (int tile = 0; tile < tileHistograms.length; tile++) {
            final int[] histogram = tileHistograms[tile];
            if (histogram == null) {
                tileGroup[tile] = 0;
                continue;
            }
            int used = 0;
            for (int symbol = 0; symbol < layout.size; symbol++) {
                if (histogram[symbol] != 0) {
                    nonZero[used++] = symbol;
                }
            }
            final double alone = GROUP_HEADER_BITS + costOf(histogram, nonZero, used, layout);
            int best = -1;
            double bestDelta = alone;
            for (int group = 0; group < groups.size(); group++) {
                final double delta =
                        mergeDelta(
                                groups.get(group),
                                stats.get(group),
                                histogram,
                                nonZero,
                                used,
                                layout);
                if (delta < bestDelta || (groups.size() >= MAX_GROUPS && best < 0)) {
                    bestDelta = delta;
                    best = group;
                }
            }
            if (best < 0) {
                groups.add(new int[layout.size]);
                stats.add(new double[STATS_LENGTH]);
                best = groups.size() - 1;
            }
            add(groups.get(best), stats.get(best), histogram, nonZero, used, layout);
            tileGroup[tile] = best;
        }
        if (groups.isEmpty()) {
            groups.add(new int[layout.size]);
        }
        return groups;
    }

    private static double costOf(
            final int[] histogram, final int[] nonZero, final int used, final Layout layout) {
        final double[] partTotal = new double[PART_COUNT];
        final double[] partSum = new double[PART_COUNT];
        final int[] partUsed = new int[PART_COUNT];
        for (int index = 0; index < used; index++) {
            final int symbol = nonZero[index];
            final int part = partOf(symbol, layout);
            partTotal[part] += histogram[symbol];
            partSum[part] += xlog2x(histogram[symbol]);
            partUsed[part]++;
        }
        double cost = 0;
        for (int part = 0; part < PART_COUNT; part++) {
            cost += xlog2x(partTotal[part]) - partSum[part] + partUsed[part] * SYMBOL_HEADER_BITS;
        }
        return cost;
    }

    private static double mergeDelta(
            final int[] group,
            final double[] stats,
            final int[] histogram,
            final int[] nonZero,
            final int used,
            final Layout layout) {
        final double[] total = new double[PART_COUNT];
        final double[] sum = new double[PART_COUNT];
        final double[] newUsed = new double[PART_COUNT];
        for (int part = 0; part < PART_COUNT; part++) {
            total[part] = stats[part * STATS_PER_PART + STAT_TOTAL];
            sum[part] = stats[part * STATS_PER_PART + STAT_SUM];
        }
        double before = 0;
        for (int part = 0; part < PART_COUNT; part++) {
            before += xlog2x(total[part]) - sum[part];
        }
        for (int index = 0; index < used; index++) {
            final int symbol = nonZero[index];
            final int part = partOf(symbol, layout);
            final int existing = group[symbol];
            final int added = histogram[symbol];
            total[part] += added;
            sum[part] += xlog2x(existing + added) - xlog2x(existing);
            if (existing == 0) {
                newUsed[part]++;
            }
        }
        double after = 0;
        for (int part = 0; part < PART_COUNT; part++) {
            after += xlog2x(total[part]) - sum[part] + newUsed[part] * SYMBOL_HEADER_BITS;
        }
        return after - before;
    }

    private static void add(
            final int[] group,
            final double[] stats,
            final int[] histogram,
            final int[] nonZero,
            final int used,
            final Layout layout) {
        for (int index = 0; index < used; index++) {
            final int symbol = nonZero[index];
            final int part = partOf(symbol, layout);
            final int existing = group[symbol];
            final int added = histogram[symbol];
            stats[part * STATS_PER_PART + STAT_TOTAL] += added;
            stats[part * STATS_PER_PART + STAT_SUM] += xlog2x(existing + added) - xlog2x(existing);
            if (existing == 0) {
                stats[part * STATS_PER_PART + STAT_USED]++;
            }
            group[symbol] = existing + added;
        }
    }

    private static int partOf(final int symbol, final Layout layout) {
        if (symbol < layout.red) {
            return PART_GREEN;
        } else if (symbol < layout.blue) {
            return PART_RED;
        } else if (symbol < layout.alpha) {
            return PART_BLUE;
        } else if (symbol < layout.distance) {
            return PART_ALPHA;
        }
        return PART_DISTANCE;
    }

    private static final double[] XLOG2X = new double[XLOG2X_TABLE_SIZE];

    static {
        for (int value = 1; value < XLOG2X.length; value++) {
            XLOG2X[value] = value * (Math.log(value) / Math.log(2));
        }
    }

    private static double xlog2x(final double value) {
        if (value < XLOG2X.length && value == (int) value) {
            return XLOG2X[(int) value];
        }
        return value <= 0 ? 0 : value * (Math.log(value) / Math.log(2));
    }

    private interface ITokenSink {
        void literal(int position, int argb);

        void cache(int position, int index);

        void copy(int position, int length, int distanceCode);
    }

    private static void tokenize(
            final int[] pixels,
            final int width,
            final boolean lz77,
            final int cacheBits,
            final ITokenSink sink) {
        final int size = pixels.length;
        final int[] cache = cacheBits > 0 ? new int[1 << cacheBits] : null;
        final int cacheShift = Integer.SIZE - cacheBits;
        final int[] head = lz77 ? new int[1 << HASH_BITS] : null;
        final int[] chain =
                lz77
                        ? new int
                                [Math.min(
                                        WINDOW, Integer.highestOneBit(Math.max(1, size - 1)) << 1)]
                        : null;
        final int chainMask = lz77 ? chain.length - 1 : 0;
        if (lz77) {
            Arrays.fill(head, -1);
        }

        int position = 0;
        while (position < size) {
            int bestLength = 0;
            int bestDistance = 0;
            if (lz77 && position + MIN_MATCH <= size) {
                final int maxLength = Math.min(MAX_MATCH, size - position);
                if (position >= 1) {
                    bestLength = matchLength(pixels, position, position - 1, maxLength);
                    bestDistance = 1;
                }
                if (width > 1 && position >= width) {
                    final int length = matchLength(pixels, position, position - width, maxLength);
                    if (length > bestLength) {
                        bestLength = length;
                        bestDistance = width;
                    }
                }
                final int hash = hash(pixels, position);
                int candidate = head[hash];
                for (int steps = 0;
                        candidate >= 0 && steps < MAX_CHAIN && bestLength < maxLength;
                        steps++) {
                    final int distance = position - candidate;
                    if (distance > MAX_DISTANCE || distance > chain.length - 1) {
                        break;
                    }
                    final int length = matchLength(pixels, position, candidate, maxLength);
                    if (length > bestLength) {
                        bestLength = length;
                        bestDistance = distance;
                    }
                    final int next = chain[candidate & chainMask];
                    if (next >= candidate) {
                        break;
                    }
                    candidate = next;
                }
            }

            final int advance;
            if (bestLength >= MIN_MATCH) {
                sink.copy(position, bestLength, distanceCode(bestDistance, width));
                advance = bestLength;
            } else {
                final int pixel = pixels[position];
                if (cache != null
                        && cache[(CACHE_HASH_MULTIPLIER * pixel) >>> cacheShift] == pixel) {
                    sink.cache(position, (CACHE_HASH_MULTIPLIER * pixel) >>> cacheShift);
                } else {
                    sink.literal(position, pixel);
                }
                advance = 1;
            }
            for (int index = position; index < position + advance; index++) {
                if (cache != null) {
                    final int pixel = pixels[index];
                    cache[(CACHE_HASH_MULTIPLIER * pixel) >>> cacheShift] = pixel;
                }
                if (lz77 && index + MIN_MATCH <= size) {
                    final int hash = hash(pixels, index);
                    chain[index & chainMask] = head[hash];
                    head[hash] = index;
                }
            }
            position += advance;
        }
    }

    private static int hash(final int[] pixels, final int index) {
        final long key =
                (pixels[index] * HASH_MULTIPLIER_FIRST)
                        ^ (pixels[index + 1] * HASH_MULTIPLIER_SECOND)
                        ^ (pixels[index + 2] * HASH_MULTIPLIER_THIRD);
        return (int)
                        ((key ^ (key >>> HASH_MIX_SHIFT)) * HASH_MULTIPLIER_FINAL
                                >>> (Long.SIZE - HASH_BITS))
                & ((1 << HASH_BITS) - 1);
    }

    private static int matchLength(
            final int[] pixels, final int position, final int candidate, final int maxLength) {
        int length = 0;
        while (length < maxLength && pixels[position + length] == pixels[candidate + length]) {
            length++;
        }
        return length;
    }

    private static int distanceCode(final int distance, final int width) {
        final int yOffset = distance / width;
        final int xOffset = distance - yOffset * width;
        if (xOffset <= PLANE_RADIUS && yOffset < PLANE_RADIUS) {
            final int code = PLANE_CODES[yOffset * PLANE_WIDTH + xOffset + PLANE_RADIUS];
            if (code != 0) {
                return code;
            }
        }
        final int rightX = xOffset - width;
        if (rightX >= -PLANE_RADIUS && yOffset + 1 < PLANE_RADIUS) {
            final int code = PLANE_CODES[(yOffset + 1) * PLANE_WIDTH + rightX + PLANE_RADIUS];
            if (code != 0) {
                return code;
            }
        }
        return distance + DISTANCE_MAP_CODES;
    }

    /** RFC 9649 LZ77 prefix code of a value in [1, 2^20]. */
    static int prefix(final int value) {
        final int x = value - 1;
        if (x < PREFIX_DIRECT_LIMIT) {
            return x;
        }
        final int highest = Integer.SIZE - 1 - Integer.numberOfLeadingZeros(x);
        final int second = (x >>> (highest - 1)) & 1;
        return 2 * highest + second;
    }

    private static void writeExtraBits(final BitWriter out, final int value) throws IOException {
        final int x = value - 1;
        if (x < PREFIX_DIRECT_LIMIT) {
            return;
        }
        final int highest = Integer.SIZE - 1 - Integer.numberOfLeadingZeros(x);
        final int extraBits = highest - 1;
        out.write(x & ((1 << extraBits) - 1), extraBits);
    }
}
