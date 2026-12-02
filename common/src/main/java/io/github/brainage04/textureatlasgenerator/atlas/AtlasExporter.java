package io.github.brainage04.textureatlasgenerator.atlas;

import com.google.gson.JsonObject;
import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

/**
 * Renders in horizontal bands and splits a large atlas into square pages of at most {@link
 * AtlasLayout#MAX_PAGE_SIDE}, writing a streamed PNG when the heap cannot hold a WebP page, so
 * neither an image nor a GPU render target has to be huge.
 */
public final class AtlasExporter {
    public static final int MIN_PIXEL_SIZE = 1;
    public static final int MAX_PIXEL_SIZE = 1024;
    public static final int DEFAULT_PIXEL_SIZE = 256;

    private static final int MAX_TILE_SIZE = 4096;
    private static final int MAX_BAND_HEIGHT = 2048;
    private static final int SKIN_PROGRESS_INTERVAL = 16;
    private static final int PERCENTAGE_SCALE = 100;
    private static final AtomicBoolean EXPORTING = new AtomicBoolean();

    private final Minecraft client;
    private final EnumAtlasKind kind;
    private final int pixelSize;
    private final IListener listener;
    private final AtlasItemRenderer renderer;
    private final List<AtlasCatalog.Entry> entries;
    private final AtlasLayout layout;
    private final int renderSize;
    private final PlayerHeadSkins skins;
    private final Path outputDirectory;
    private final String fileBase;
    private final AtlasImage.Choice format;
    private final List<ItemStack> stacks;
    private final List<Path> temporaryImages = new ArrayList<>();

    private int pageIndex;
    private AtlasLayout.Page page;
    private int side;
    private int bandRows;
    private int bandCount;
    private int tileColumns;
    private byte[] band;
    private AtlasImage image;
    private int bandIndex;
    private int tileColumn;
    private boolean finished;

    private AtlasExporter(
            final Minecraft client,
            final EnumAtlasKind kind,
            final int pixelSize,
            final IListener listener) {
        this.client = client;
        this.kind = kind;
        this.pixelSize = pixelSize;
        this.listener = listener;
        this.renderer = new AtlasItemRenderer(client);
        this.entries = AtlasCatalog.create(kind);
        this.layout = AtlasLayout.of(this.entries.size(), pixelSize);
        this.renderSize = AtlasItemRenderer.renderSize(pixelSize);
        this.skins = kind.usesPlayerHeads() ? new PlayerHeadSkins(client, this.entries) : null;
        this.outputDirectory = client.gameDirectory.toPath().resolve("texture-atlases");
        this.fileBase = fileBase(kind, pixelSize);
        this.format = AtlasImage.choose(this.layout.pages().getFirst().side(pixelSize));
        this.stacks = this.entries.stream().map(AtlasCatalog.Entry::stack).toList();
    }

    public static String fileBase(final EnumAtlasKind kind, final int pixelSize) {
        return kind.fileStem() + '_' + pixelSize + 'x' + pixelSize;
    }

    public static boolean start(
            final Minecraft client,
            final EnumAtlasKind kind,
            final int pixelSize,
            final IListener listener) {
        if (pixelSize < MIN_PIXEL_SIZE || pixelSize > MAX_PIXEL_SIZE) {
            throw new IllegalArgumentException(
                    "Pixel size must be between " + MIN_PIXEL_SIZE + " and " + MAX_PIXEL_SIZE);
        }
        if (!EXPORTING.compareAndSet(false, true)) {
            return false;
        }

        final AtlasExporter exporter;
        try {
            exporter = new AtlasExporter(client, kind, pixelSize, listener);
        } catch (Throwable error) {
            EXPORTING.set(false);
            listener.onFailure(error);
            return true;
        }
        exporter.run(exporter::begin);
        return true;
    }

    public static boolean isExporting() {
        return EXPORTING.get();
    }

    static boolean claim() {
        return EXPORTING.compareAndSet(false, true);
    }

    static void release() {
        EXPORTING.set(false);
    }

    private void begin() throws IOException {
        if (this.entries.isEmpty()) {
            throw new IllegalStateException("The selected atlas has no items");
        }
        this.prepareSkins();
    }

    private void prepareSkins() throws IOException {
        if (this.skins == null) {
            this.openPage(0);
            return;
        }
        this.progress(
                EnumStage.DOWNLOADING_SKINS,
                0,
                this.entries.size(),
                "Downloading player-head textures…");
        this.skins
                .preload(
                        completed -> {
                            if (completed == 1 || completed % SKIN_PROGRESS_INTERVAL == 0) {
                                this.progress(
                                        EnumStage.DOWNLOADING_SKINS,
                                        completed,
                                        this.entries.size(),
                                        "Downloading player-head textures…");
                            }
                        })
                .whenComplete(
                        (ignored, error) ->
                                this.client.schedule(
                                        () ->
                                                this.run(
                                                        () -> {
                                                            if (error != null) {
                                                                throw error
                                                                                instanceof
                                                                                RuntimeException
                                                                                        runtime
                                                                        ? runtime
                                                                        : new IllegalStateException(
                                                                                error);
                                                            }
                                                            this.openPage(0);
                                                        })));
    }

    private void deleteStaleImages(final List<String> current) throws IOException {
        final Pattern ours =
                Pattern.compile(
                        Pattern.quote(this.fileBase)
                                + "(_\\d+)?\\.("
                                + Arrays.stream(AtlasImage.EnumFormat.values())
                                        .map(AtlasImage.EnumFormat::extension)
                                        .reduce((a, b) -> a + '|' + b)
                                        .orElseThrow()
                                + ")");
        try (Stream<Path> files = Files.list(this.outputDirectory)) {
            for (Path file : files.toList()) {
                final String name = file.getFileName().toString();
                if (ours.matcher(name).matches() && !current.contains(name)) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    private void openPage(final int index) throws IOException {
        this.pageIndex = index;
        this.page = this.layout.pages().get(index);
        this.side = this.page.side(this.pixelSize);
        this.bandRows =
                Math.min(this.page.columns(), Math.max(1, MAX_BAND_HEIGHT / this.renderSize));
        this.bandCount = Math.ceilDiv(this.page.columns(), this.bandRows);
        this.tileColumns =
                Math.min(this.page.columns(), Math.max(1, MAX_TILE_SIZE / this.renderSize));
        this.bandIndex = 0;
        this.tileColumn = 0;
        Files.createDirectories(this.outputDirectory);
        final String name =
                this.layout.imageFileName(this.fileBase, index, this.format.format().extension());
        final Path temporary = this.outputDirectory.resolve(name + ".tmp");
        this.temporaryImages.add(temporary);
        this.image = AtlasImage.open(this.format.format(), temporary, this.side, this.side);
        this.band =
                new byte
                        [Math.multiplyExact(
                                Math.multiplyExact(this.bandRows * this.pixelSize, this.side),
                                Integer.BYTES)];
        this.renderNextTile();
    }

    private void renderNextTile() {
        final int columns = this.page.columns();
        final int firstRow = this.bandIndex * this.bandRows;
        final int tileRows = Math.min(this.bandRows, columns - firstRow);
        final int tileWidth = Math.min(this.tileColumns, columns - this.tileColumn);
        final List<ItemStack> tileStacks = new ArrayList<>(tileRows * tileWidth);
        final List<AtlasCatalog.Entry> tileEntries = new ArrayList<>(tileRows * tileWidth);
        for (int row = 0; row < tileRows; row++) {
            for (int column = 0; column < tileWidth; column++) {
                final int local = (firstRow + row) * columns + this.tileColumn + column;
                if (local < this.page.entryCount()) {
                    tileStacks.add(this.stacks.get(this.page.firstEntry() + local));
                    tileEntries.add(this.entries.get(this.page.firstEntry() + local));
                } else {
                    tileStacks.add(null);
                }
            }
        }
        final int xOffset = this.tileColumn * this.pixelSize * Integer.BYTES;
        if (tileEntries.isEmpty()) {
            for (int y = 0; y < tileRows * this.pixelSize; y++) {
                Arrays.fill(
                        this.band,
                        y * this.side * Integer.BYTES + xOffset,
                        y * this.side * Integer.BYTES
                                + xOffset
                                + tileWidth * this.pixelSize * Integer.BYTES,
                        (byte) 0);
            }
            this.advance();
            return;
        }

        final long done =
                this.page.firstEntry()
                        + Math.min(this.page.entryCount(), (long) firstRow * columns);
        this.progress(
                EnumStage.RENDERING,
                done,
                this.entries.size(),
                this.layout.pages().size() == 1
                        ? "Rendering item models…"
                        : "Rendering page "
                                + (this.pageIndex + 1)
                                + " of "
                                + this.layout.pages().size()
                                + "…");
        final Runnable render =
                () ->
                        this.renderer.renderPage(
                                tileStacks,
                                tileWidth,
                                tileRows,
                                this.renderSize,
                                (pixels, width, height, error) ->
                                        this.run(
                                                () -> {
                                                    if (error != null) {
                                                        throw error
                                                                        instanceof
                                                                        RuntimeException runtime
                                                                ? runtime
                                                                : new IllegalStateException(error);
                                                    }
                                                    AtlasItemRenderer.downsample(
                                                            pixels,
                                                            width,
                                                            height,
                                                            this.renderSize / this.pixelSize,
                                                            this.band,
                                                            this.side * Integer.BYTES,
                                                            xOffset);
                                                    this.advance();
                                                }));
        if (this.skins != null) {
            this.skins.whenReady(tileEntries, render, this::fail);
        } else {
            render.run();
        }
    }

    private void advance() {
        this.tileColumn += this.tileColumns;
        if (this.tileColumn < this.page.columns()) {
            this.renderNextTile();
            return;
        }
        this.tileColumn = 0;
        final int bandHeight =
                Math.min(this.bandRows, this.page.columns() - this.bandIndex * this.bandRows)
                        * this.pixelSize;
        final boolean lastBand = this.bandIndex + 1 == this.bandCount;
        final AtlasImage current = this.image;
        final byte[] rows = this.band;
        Util.ioPool()
                .execute(
                        () -> {
                            try {
                                current.writeRows(rows, 0, bandHeight);
                                if (lastBand) {
                                    current.finish();
                                }
                                this.client.schedule(() -> this.run(this::nextBand));
                            } catch (Throwable error) {
                                this.client.schedule(() -> this.fail(error));
                            }
                        });
    }

    private void nextBand() throws IOException {
        this.bandIndex++;
        if (this.bandIndex < this.bandCount) {
            this.renderNextTile();
            return;
        }
        this.image = null;
        this.band = null;
        if (this.pageIndex + 1 < this.layout.pages().size()) {
            this.openPage(this.pageIndex + 1);
        } else {
            this.writeOutputs();
        }
    }

    private void writeOutputs() {
        final String extension = this.format.format().extension();
        this.progress(
                EnumStage.WRITING, this.entries.size(), this.entries.size(), "Writing mappings…");
        final JsonObject extra = new JsonObject();
        if (this.format.fallbackReason() != null) {
            extra.addProperty("formatNote", "PNG because " + this.format.fallbackReason());
        }
        final List<String> imageNames = new ArrayList<>();
        for (int index = 0; index < this.layout.pages().size(); index++) {
            imageNames.add(this.layout.imageFileName(this.fileBase, index, extension));
        }
        final AtlasMappings mappings =
                new AtlasMappings(this.kind, this.entries, this.layout, imageNames, extra);
        Util.ioPool()
                .execute(
                        () -> {
                            final List<Path> temporaryMappings =
                                    List.of(
                                            this.outputDirectory.resolve(
                                                    this.fileBase + ".json.tmp"),
                                            this.outputDirectory.resolve(
                                                    this.fileBase + ".txt.tmp"),
                                            this.outputDirectory.resolve(
                                                    this.fileBase + ".css.tmp"));
                            try {
                                final Path json =
                                        this.outputDirectory.resolve(this.fileBase + ".json");
                                final Path text =
                                        this.outputDirectory.resolve(this.fileBase + ".txt");
                                final Path css =
                                        this.outputDirectory.resolve(this.fileBase + ".css");
                                writeTemporary(temporaryMappings.get(0), mappings.json());
                                writeTemporary(temporaryMappings.get(1), mappings.text());
                                writeTemporary(temporaryMappings.get(2), mappings.css());
                                final List<Path> images = new ArrayList<>();
                                for (int index = 0; index < imageNames.size(); index++) {
                                    final Path imagePath =
                                            this.outputDirectory.resolve(imageNames.get(index));
                                    replace(this.temporaryImages.get(index), imagePath);
                                    images.add(imagePath);
                                }
                                replace(temporaryMappings.get(0), json);
                                replace(temporaryMappings.get(1), text);
                                replace(temporaryMappings.get(2), css);
                                this.deleteStaleImages(imageNames);
                                final int pageSide =
                                        this.layout.pages().getFirst().side(this.pixelSize);
                                final String summary =
                                        this.entries.size()
                                                + " items ("
                                                + (images.size() == 1
                                                        ? pageSide + "x" + pageSide + " px"
                                                        : images.size()
                                                                + " pages of up to "
                                                                + pageSide
                                                                + "x"
                                                                + pageSide
                                                                + " px")
                                                + (this.format.fallbackReason() == null
                                                        ? ""
                                                        : ", PNG because "
                                                                + this.format.fallbackReason())
                                                + ")";
                                final Result result =
                                        new Result(
                                                summary,
                                                List.copyOf(images),
                                                List.of(json, text, css),
                                                this.outputDirectory);
                                this.client.schedule(() -> this.finish(result, null));
                            } catch (Throwable error) {
                                temporaryMappings.forEach(AtlasExporter::deleteQuietly);
                                this.client.schedule(() -> this.fail(error));
                            }
                        });
    }

    static void writeTemporary(final Path temporary, final String contents) throws IOException {
        Files.writeString(temporary, contents, StandardCharsets.UTF_8);
    }

    static void replace(final Path source, final Path destination) throws IOException {
        try {
            Files.move(
                    source,
                    destination,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void run(final IStep step) {
        if (this.finished) {
            return;
        }
        try {
            step.run();
        } catch (Throwable error) {
            this.fail(error);
        }
    }

    private void fail(final Throwable error) {
        if (this.image != null) {
            this.image.abort();
        }
        this.temporaryImages.forEach(AtlasExporter::deleteQuietly);
        this.finish(null, error);
    }

    private void finish(final Result result, final Throwable error) {
        if (this.finished) {
            return;
        }
        this.finished = true;
        this.band = null;
        EXPORTING.set(false);
        if (error != null) {
            this.listener.onFailure(error);
        } else {
            this.listener.onSuccess(result);
        }
    }

    private void progress(
            final EnumStage stage, final long completed, final long total, final String message) {
        this.listener.onProgress(new Progress(stage, completed, total, message));
    }

    static void deleteQuietly(final Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException error) {
            TextureAtlasGenerator.LOGGER.warn("Could not delete {}", path, error);
        }
    }

    @FunctionalInterface
    interface IStep {
        void run() throws Exception;
    }

    public enum EnumStage {
        DOWNLOADING_SKINS,
        RENDERING,
        WRITING
    }

    public record Progress(EnumStage stage, long completed, long total, String message) {
        public int percentage() {
            return this.total == 0
                    ? 0
                    : (int)
                            Math.clamp(
                                    this.completed * PERCENTAGE_SCALE / this.total,
                                    0,
                                    PERCENTAGE_SCALE);
        }
    }

    public record Result(String summary, List<Path> images, List<Path> mappings, Path directory) {}

    public interface IListener {
        void onProgress(Progress progress);

        void onSuccess(Result result);

        void onFailure(Throwable error);
    }
}
