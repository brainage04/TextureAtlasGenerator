package io.github.brainage04.textureatlasgenerator.atlas;

import java.util.ArrayList;
import java.util.List;

public record AtlasLayout(int pixelSize, List<Page> pages) {
    /**
     * Largest page side. A 43008 px atlas decodes to 7.4 GB, which image viewers refuse (Gwenview
     * stops near 2 GB) and WebP cannot hold (16383 px). 8192 px pages decode to 256 MiB, Qt's
     * default image limit, so they open in Qt-based viewers and stay practical in browsers.
     */
    public static final int MAX_PAGE_SIDE = 8192;

    public record Page(int firstEntry, int entryCount, int columns) {
        public int side(final int pixelSize) {
            return this.columns * pixelSize;
        }
    }

    public record Cell(int page, int column, int row) {}

    public static AtlasLayout of(final int entryCount, final int pixelSize) {
        final int maxColumns = Math.max(1, MAX_PAGE_SIDE / pixelSize);
        final int perPage = maxColumns * maxColumns;
        final List<Page> pages = new ArrayList<>();
        for (int first = 0; first < entryCount || pages.isEmpty(); first += perPage) {
            final int count = Math.min(perPage, entryCount - first);
            pages.add(new Page(first, count, columnsFor(count)));
        }
        return new AtlasLayout(pixelSize, List.copyOf(pages));
    }

    public static int columnsFor(final int items) {
        int columns = (int) Math.ceil(Math.sqrt(items));
        while ((long) columns * columns < items) {
            columns++;
        }
        return Math.max(1, columns);
    }

    public int entryCount() {
        final Page last = this.pages.getLast();
        return last.firstEntry() + last.entryCount();
    }

    public Cell cell(final int index) {
        final int perPage = this.pages.getFirst().entryCount();
        final int page = perPage == 0 ? 0 : index / perPage;
        final Page sheet = this.pages.get(page);
        final int local = index - sheet.firstEntry();
        return new Cell(page, local % sheet.columns(), local / sheet.columns());
    }

    public String imageFileName(final String base, final int page, final String extension) {
        return this.pages.size() == 1
                ? base + '.' + extension
                : base + '_' + (page + 1) + '.' + extension;
    }
}
