package io.github.brainage04.textureatlasgenerator.image;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class PrefixCode {
    private static final int[] CODE_LENGTH_ORDER = {
        17, 18, 0, 1, 2, 3, 4, 5, 16, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15
    };
    private static final int CODE_LENGTH_ALPHABET_SIZE = 19;
    private static final int MAX_CODE_LENGTH_CODE_LENGTH = 7;
    private static final int MIN_CODE_LENGTH_CODES = 4;
    private static final int CODE_LENGTH_COUNT_BITS = 4;
    private static final int CODE_LENGTH_CODE_LENGTH_BITS = 3;
    private static final int SIMPLE_CODE_WIDE_SYMBOL_BITS = Byte.SIZE;
    private static final int SIMPLE_CODE_WIDE_SYMBOL_LIMIT = 1 << SIMPLE_CODE_WIDE_SYMBOL_BITS;
    private static final int INITIAL_PREVIOUS_LENGTH = 8;
    private static final int REPEAT_PREVIOUS = 16;
    private static final int REPEAT_ZERO_SHORT = 17;
    private static final int REPEAT_ZERO_LONG = 18;
    private static final int REPEAT_PREVIOUS_MIN = 3;
    private static final int REPEAT_PREVIOUS_MAX = 6;
    private static final int REPEAT_PREVIOUS_BITS = 2;
    private static final int REPEAT_ZERO_SHORT_MIN = 3;
    private static final int REPEAT_ZERO_SHORT_BITS = 3;
    private static final int REPEAT_ZERO_LONG_MIN = 11;
    private static final int REPEAT_ZERO_LONG_MAX = 138;
    private static final int REPEAT_ZERO_LONG_BITS = 7;

    private final int[] lengths;

    /** Bit-reversed canonical codes, ready to be written least-significant bit first. */
    private final int[] codes;

    /** A single used symbol costs zero bits. */
    private final boolean singleSymbol;

    private PrefixCode(final int[] lengths, final boolean singleSymbol) {
        this.lengths = lengths;
        this.singleSymbol = singleSymbol;
        this.codes = canonicalCodes(lengths);
    }

    static PrefixCode build(final int[] histogram, final int maxLength) {
        int used = 0;
        for (int count : histogram) {
            if (count > 0) {
                used++;
            }
        }
        final int[] lengths = new int[histogram.length];
        if (used <= 1) {
            for (int symbol = 0; symbol < histogram.length; symbol++) {
                if (histogram[symbol] > 0) {
                    lengths[symbol] = 1;
                }
            }
            if (used == 0) {
                lengths[0] = 1;
            }
            return new PrefixCode(lengths, true);
        }
        packageMerge(histogram, maxLength, lengths);
        return new PrefixCode(lengths, false);
    }

    void writeSymbol(final BitWriter out, final int symbol) throws IOException {
        if (!this.singleSymbol) {
            out.write(this.codes[symbol], this.lengths[symbol]);
        }
    }

    int length(final int symbol) {
        return this.singleSymbol ? 0 : this.lengths[symbol];
    }

    void writeLengths(final BitWriter out) throws IOException {
        final int[] used = this.usedSymbols();
        if (used.length <= 2 && used[used.length - 1] < SIMPLE_CODE_WIDE_SYMBOL_LIMIT) {
            out.write(1, 1);
            out.write(used.length - 1, 1);
            if (used[0] < 2) {
                out.write(0, 1);
                out.write(used[0], 1);
            } else {
                out.write(1, 1);
                out.write(used[0], SIMPLE_CODE_WIDE_SYMBOL_BITS);
            }
            if (used.length == 2) {
                out.write(used[1], SIMPLE_CODE_WIDE_SYMBOL_BITS);
            }
            return;
        }

        out.write(0, 1);
        final List<int[]> tokens = runLengthTokens(this.lengths);
        final int[] tokenHistogram = new int[CODE_LENGTH_ALPHABET_SIZE];
        for (int[] token : tokens) {
            tokenHistogram[token[0]]++;
        }
        final PrefixCode lengthCode = build(tokenHistogram, MAX_CODE_LENGTH_CODE_LENGTH);
        int count = CODE_LENGTH_ORDER.length;
        while (count > MIN_CODE_LENGTH_CODES
                && lengthCode.lengths[CODE_LENGTH_ORDER[count - 1]] == 0) {
            count--;
        }
        out.write(count - MIN_CODE_LENGTH_CODES, CODE_LENGTH_COUNT_BITS);
        for (int index = 0; index < count; index++) {
            out.write(lengthCode.lengths[CODE_LENGTH_ORDER[index]], CODE_LENGTH_CODE_LENGTH_BITS);
        }
        out.write(0, 1); // max_symbol is the alphabet size
        for (int[] token : tokens) {
            lengthCode.writeSymbol(out, token[0]);
            switch (token[0]) {
                case REPEAT_PREVIOUS ->
                        out.write(token[1] - REPEAT_PREVIOUS_MIN, REPEAT_PREVIOUS_BITS);
                case REPEAT_ZERO_SHORT ->
                        out.write(token[1] - REPEAT_ZERO_SHORT_MIN, REPEAT_ZERO_SHORT_BITS);
                case REPEAT_ZERO_LONG ->
                        out.write(token[1] - REPEAT_ZERO_LONG_MIN, REPEAT_ZERO_LONG_BITS);
                default -> {}
            }
        }
    }

    private int[] usedSymbols() {
        return java.util.stream.IntStream.range(0, this.lengths.length)
                .filter(symbol -> this.lengths[symbol] > 0)
                .toArray();
    }

    /** Encodes code lengths with the repeat codes 16 (previous non-zero), 17 and 18 (zeros). */
    private static List<int[]> runLengthTokens(final int[] lengths) {
        final List<int[]> tokens = new ArrayList<>();
        int previous = INITIAL_PREVIOUS_LENGTH;
        int index = 0;
        while (index < lengths.length) {
            final int value = lengths[index];
            int run = 1;
            while (index + run < lengths.length && lengths[index + run] == value) {
                run++;
            }
            index += run;
            if (value == 0) {
                while (run >= REPEAT_ZERO_LONG_MIN) {
                    final int take = Math.min(run, REPEAT_ZERO_LONG_MAX);
                    tokens.add(new int[] {REPEAT_ZERO_LONG, take});
                    run -= take;
                }
                if (run >= REPEAT_ZERO_SHORT_MIN) {
                    tokens.add(new int[] {REPEAT_ZERO_SHORT, run});
                    run = 0;
                }
                for (; run > 0; run--) {
                    tokens.add(new int[] {0, 0});
                }
                continue;
            }
            if (value != previous) {
                tokens.add(new int[] {value, 0});
                previous = value;
                run--;
            }
            while (run >= REPEAT_PREVIOUS_MIN) {
                final int take = Math.min(run, REPEAT_PREVIOUS_MAX);
                tokens.add(new int[] {REPEAT_PREVIOUS, take});
                run -= take;
            }
            for (; run > 0; run--) {
                tokens.add(new int[] {value, 0});
            }
        }
        return tokens;
    }

    private static int[] canonicalCodes(final int[] lengths) {
        int maxLength = 0;
        for (int length : lengths) {
            maxLength = Math.max(maxLength, length);
        }
        final int[] countPerLength = new int[maxLength + 1];
        for (int length : lengths) {
            if (length > 0) {
                countPerLength[length]++;
            }
        }
        final int[] nextCode = new int[maxLength + 2];
        int code = 0;
        for (int length = 1; length <= maxLength; length++) {
            code = (code + countPerLength[length - 1]) << 1;
            nextCode[length] = code;
        }
        final int[] codes = new int[lengths.length];
        for (int symbol = 0; symbol < lengths.length; symbol++) {
            final int length = lengths[symbol];
            if (length > 0) {
                codes[symbol] = Integer.reverse(nextCode[length]++) >>> (Integer.SIZE - length);
            }
        }
        return codes;
    }

    private static void packageMerge(
            final int[] histogram, final int maxLength, final int[] lengths) {
        int used = 0;
        for (int count : histogram) {
            if (count > 0) {
                used++;
            }
        }
        final long[] leafWeights = new long[used];
        final int[] leafSymbols = new int[used];
        final Integer[] order = new Integer[histogram.length];
        for (int symbol = 0; symbol < histogram.length; symbol++) {
            order[symbol] = symbol;
        }
        Arrays.sort(
                order,
                (a, b) ->
                        histogram[a] != histogram[b]
                                ? Integer.compare(histogram[a], histogram[b])
                                : Integer.compare(a, b));
        int leaf = 0;
        for (int symbol : order) {
            if (histogram[symbol] > 0) {
                leafWeights[leaf] = histogram[symbol];
                leafSymbols[leaf] = symbol;
                leaf++;
            }
        }

        final List<long[]> levelWeights = new ArrayList<>();
        final List<int[][]> levelChildren = new ArrayList<>();
        final long[] weights = leafWeights.clone();
        final int[][] children = new int[weights.length][];
        levelWeights.add(weights);
        levelChildren.add(children);
        for (int level = 1; level < maxLength; level++) {
            final long[] previous = levelWeights.get(level - 1);
            final int packages = previous.length / 2;
            final long[] merged = new long[used + packages];
            final int[][] mergedChildren = new int[used + packages][];
            int leafIndex = 0;
            int packageIndex = 0;
            for (int out = 0; out < merged.length; out++) {
                final long packageWeight =
                        packageIndex < packages
                                ? previous[2 * packageIndex] + previous[2 * packageIndex + 1]
                                : Long.MAX_VALUE;
                if (leafIndex < used && leafWeights[leafIndex] <= packageWeight) {
                    merged[out] = leafWeights[leafIndex];
                    mergedChildren[out] = new int[] {-1, leafIndex};
                    leafIndex++;
                } else {
                    merged[out] = packageWeight;
                    mergedChildren[out] = new int[] {2 * packageIndex, 2 * packageIndex + 1};
                    packageIndex++;
                }
            }
            levelWeights.add(merged);
            levelChildren.add(mergedChildren);
        }
        for (int index = 0; index < weights.length; index++) {
            children[index] = new int[] {-1, index};
        }

        final int top = maxLength - 1;
        final int selected = 2 * used - 2;
        final int[] leafDepth = new int[used];
        for (int index = 0; index < selected; index++) {
            count(levelChildren, top, index, leafDepth);
        }
        for (int index = 0; index < used; index++) {
            lengths[leafSymbols[index]] = leafDepth[index];
        }
    }

    private static void count(
            final List<int[][]> levelChildren,
            final int level,
            final int node,
            final int[] leafDepth) {
        final int[] child = levelChildren.get(level)[node];
        if (child[0] == -1) {
            leafDepth[child[1]]++;
            return;
        }
        count(levelChildren, level - 1, child[0], leafDepth);
        count(levelChildren, level - 1, child[1], leafDepth);
    }
}
