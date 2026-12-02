package io.github.brainage04.textureatlasgenerator.screen;

import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasCatalog;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasExporter;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasPreview;
import io.github.brainage04.textureatlasgenerator.atlas.EnumAtlasKind;
import io.github.brainage04.textureatlasgenerator.atlas.GlintExporter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

public final class TextureAtlasScreen extends Screen implements AtlasExporter.IListener {
    private static final int CONTROL_HEIGHT = 20;
    private static final int PREVIEW_CELL = 36;
    private static final int PREVIEW_ITEM_SIZE = 32;
    private static final int PREVIEW_TOP = 90;
    private static final int SIDE_MARGIN = 12;
    private static final int CONTROLS_MAX_WIDTH = 520;
    private static final int ATLAS_MIN_WIDTH = 96;
    private static final int SIZE_CONTROLS_WIDTH = 215;
    private static final int CONTROLS_TOP = 34;
    private static final int CONTROL_GAP = 6;
    private static final int SIZE_BUTTON_WIDTH = 20;
    private static final int SIZE_INPUT_OFFSET = 22;
    private static final int SIZE_INPUT_WIDTH = 50;
    private static final int SIZE_MAX_DIGITS = 4;
    private static final int INCREASE_BUTTON_OFFSET = 74;
    private static final int EXPORT_BUTTON_OFFSET = 98;
    private static final int EXPORT_BUTTON_WIDTH = 111;
    private static final int CONTROL_ROW_SPACING = 26;
    private static final int GLINT_BUTTON_WIDTH = 100;
    private static final int TITLE_TOP = 14;
    private static final int SIZE_UNIT_RIGHT_INSET = 14;
    private static final int SIZE_UNIT_TOP_INSET = 6;
    private static final int PREVIEW_COUNT_TOP_OFFSET = 6;
    private static final int PREVIEW_BOTTOM_INSET = 54;
    private static final int PREVIEW_BACKGROUND_PADDING = 2;
    private static final int PROGRESS_MAX_WIDTH = 240;
    private static final int PROGRESS_WIDTH_DIVISOR = 3;
    private static final int PROGRESS_HALF_HEIGHT = 3;
    private static final int STATUS_BOTTOM_INSET = 10;
    private static final int STATUS_TEXT_BOTTOM_INSET = 36;
    private static final int STATUS_LINE_HEIGHT = 10;
    private static final int PERCENTAGE_SCALE = 100;
    private static final int TITLE_COLOR = 0xFFFFFFFF;
    private static final int MUTED_TEXT_COLOR = 0xFFA0A0A0;
    private static final int PREVIEW_BACKGROUND_COLOR = 0x90000000;
    private static final int HOVER_COLOR = 0x60FFFFFF;
    private static final int PROGRESS_BACKGROUND_COLOR = 0xFF303030;
    private static final int PROGRESS_FILL_COLOR = 0xFF4CAF50;
    private static final int ERROR_TEXT_COLOR = 0xFFFF7070;
    private static final int STATUS_TEXT_COLOR = 0xFFB0B0B0;
    private static final int CHAT_ERROR_COLOR = 0xFF7070;

    private final Screen parent;

    private EnumAtlasKind selectedKind = EnumAtlasKind.VANILLA;
    private int pixelSize = AtlasExporter.DEFAULT_PIXEL_SIZE;
    private List<AtlasCatalog.Entry> catalog = List.of();
    private EnumAtlasKind catalogKind;
    private int[] filtered = new int[0];
    private AtlasPreview preview;
    private int scrollRow;
    private AtlasExporter.Progress progress;
    private Component status = Component.literal("Choose an atlas and export size.");
    private boolean statusIsError;
    private boolean exportOnOpen;
    private int glintExportOnOpen;
    private boolean controlsExporting;

    private CycleButton<EnumAtlasKind> atlasButton;
    private Button decreaseSizeButton;
    private Button increaseSizeButton;
    private EditBox sizeBox;
    private Button exportButton;
    private Button glintButton;
    private EditBox searchBox;

    public TextureAtlasScreen(final Screen parent) {
        super(Component.literal(TextureAtlasGenerator.MOD_NAME));
        this.parent = parent;
    }

    public void setSelection(final EnumAtlasKind kind, final int requestedPixelSize) {
        this.selectedKind = kind;
        this.pixelSize =
                Math.clamp(
                        requestedPixelSize,
                        AtlasExporter.MIN_PIXEL_SIZE,
                        AtlasExporter.MAX_PIXEL_SIZE);
    }

    public void startExportOnOpen() {
        this.exportOnOpen = true;
    }

    public void startGlintExportOnOpen(final int requestedPixelSize) {
        this.setPixelSize(requestedPixelSize);
        this.glintExportOnOpen = this.pixelSize;
    }

    private void configurePreview() {
        if (this.preview != null && !this.catalog.isEmpty()) {
            this.preview.configure(this.selectedKind, this.catalog, this.pixelSize);
        }
    }

    @Override
    protected void init() {
        final String search = this.searchBox == null ? "" : this.searchBox.getValue();
        if (this.preview == null) {
            this.preview = new AtlasPreview(Minecraft.getInstance());
        }
        final int left = Math.max(SIDE_MARGIN, this.width / 2 - CONTROLS_MAX_WIDTH / 2);
        final int controlsWidth = Math.min(CONTROLS_MAX_WIDTH, this.width - SIDE_MARGIN * 2);
        final int typeWidth = Math.max(ATLAS_MIN_WIDTH, controlsWidth - SIZE_CONTROLS_WIDTH);
        final int controlsY = CONTROLS_TOP;

        this.atlasButton =
                this.addRenderableWidget(
                        CycleButton.builder(
                                        kind -> Component.literal(kind.displayName()),
                                        this.selectedKind)
                                .withValues(List.of(EnumAtlasKind.values()))
                                .create(
                                        left,
                                        controlsY,
                                        typeWidth,
                                        CONTROL_HEIGHT,
                                        Component.literal("Atlas"),
                                        (button, kind) -> {
                                            this.selectedKind = kind;
                                            this.reloadCatalog();
                                            this.updateControls();
                                        }));

        final int sizeX = left + typeWidth + CONTROL_GAP;
        this.decreaseSizeButton =
                this.addRenderableWidget(
                        Button.builder(
                                        Component.literal("−"),
                                        button ->
                                                this.setPixelSize(Math.max(1, this.pixelSize / 2)))
                                .bounds(sizeX, controlsY, SIZE_BUTTON_WIDTH, CONTROL_HEIGHT)
                                .build());
        this.sizeBox =
                this.addRenderableWidget(
                        new EditBox(
                                this.font,
                                sizeX + SIZE_INPUT_OFFSET,
                                controlsY,
                                SIZE_INPUT_WIDTH,
                                CONTROL_HEIGHT,
                                Component.literal("Pixel size")));
        this.sizeBox.setMaxLength(SIZE_MAX_DIGITS);
        this.sizeBox.setValue(Integer.toString(this.pixelSize));
        this.sizeBox.setResponder(this::onSizeTyped);
        this.increaseSizeButton =
                this.addRenderableWidget(
                        Button.builder(
                                        Component.literal("+"),
                                        button -> this.setPixelSize(this.pixelSize * 2))
                                .bounds(
                                        sizeX + INCREASE_BUTTON_OFFSET,
                                        controlsY,
                                        SIZE_BUTTON_WIDTH,
                                        CONTROL_HEIGHT)
                                .build());
        this.exportButton =
                this.addRenderableWidget(
                        Button.builder(Component.literal("Export atlas"), button -> this.export())
                                .bounds(
                                        sizeX + EXPORT_BUTTON_OFFSET,
                                        controlsY,
                                        EXPORT_BUTTON_WIDTH,
                                        CONTROL_HEIGHT)
                                .build());

        final int secondRowY = controlsY + CONTROL_ROW_SPACING;
        final int glintWidth = GLINT_BUTTON_WIDTH;
        this.searchBox =
                this.addRenderableWidget(
                        new EditBox(
                                this.font,
                                left,
                                secondRowY,
                                controlsWidth - glintWidth - CONTROL_GAP,
                                CONTROL_HEIGHT,
                                Component.literal("Search atlas items")));
        this.searchBox.setHint(Component.literal("Search by item name or identifier"));
        this.searchBox.setValue(search);
        this.searchBox.setResponder(ignored -> this.applySearch());
        this.glintButton =
                this.addRenderableWidget(
                        Button.builder(
                                        Component.literal("Export glint"),
                                        button -> this.exportGlint())
                                .bounds(
                                        left + controlsWidth - glintWidth,
                                        secondRowY,
                                        glintWidth,
                                        CONTROL_HEIGHT)
                                .tooltip(
                                        Tooltip.create(
                                                Component.literal(
                                                        "Exports one cell of the 82.5 s enchantment glint loop, at the pixel size above, "
                                                                + "as an animated WebP to draw over icons.")))
                                .build());

        // init() runs again whenever resources reload; keep the catalog and search across it.
        if (this.catalogKind != this.selectedKind) {
            this.reloadCatalog();
        } else {
            this.applySearch();
            this.configurePreview();
        }
        this.updateControls();
        if (this.exportOnOpen) {
            this.exportOnOpen = false;
            this.export();
        } else if (this.glintExportOnOpen > 0) {
            this.glintExportOnOpen = 0;
            this.exportGlint();
        }
    }

    private void reloadCatalog() {
        try {
            this.catalog = AtlasCatalog.create(this.selectedKind);
            this.catalogKind = this.selectedKind;
            this.applySearch();
            this.status =
                    Component.literal(
                            this.selectedKind.displayName()
                                    + ": "
                                    + this.catalog.size()
                                    + " items. The preview shows them as the export will draw them.");
            this.statusIsError = false;
            this.configurePreview();
        } catch (Throwable error) {
            this.catalog = List.of();
            this.catalogKind = null;
            this.filtered = new int[0];
            this.reportFailure(error);
        }
    }

    private void applySearch() {
        final String query =
                this.searchBox == null
                        ? ""
                        : this.searchBox.getValue().strip().toLowerCase(Locale.ROOT);
        final List<Integer> matches = new ArrayList<>();
        for (int index = 0; index < this.catalog.size(); index++) {
            if (query.isEmpty() || this.catalog.get(index).searchText().contains(query)) {
                matches.add(index);
            }
        }
        this.filtered = matches.stream().mapToInt(Integer::intValue).toArray();
        this.scrollRow = 0;
    }

    private void setPixelSize(final int requested) {
        this.pixelSize =
                Math.clamp(requested, AtlasExporter.MIN_PIXEL_SIZE, AtlasExporter.MAX_PIXEL_SIZE);
        if (this.sizeBox != null
                && !this.sizeBox.getValue().equals(Integer.toString(this.pixelSize))) {
            this.sizeBox.setValue(Integer.toString(this.pixelSize));
        }
        this.configurePreview();
        this.updateControls();
    }

    private void onSizeTyped(final String value) {
        if (value.matches("\\d{1," + SIZE_MAX_DIGITS + "}")) {
            final int typed = Integer.parseInt(value);
            if (typed >= AtlasExporter.MIN_PIXEL_SIZE && typed <= AtlasExporter.MAX_PIXEL_SIZE) {
                this.pixelSize = typed;
                this.configurePreview();
            }
        }
        this.updateControls();
    }

    private boolean sizeIsValid() {
        return this.sizeBox == null
                || this.sizeBox.getValue().equals(Integer.toString(this.pixelSize));
    }

    private void export() {
        if (!this.sizeIsValid()) {
            this.status =
                    Component.literal(
                            "Pixel size must be between "
                                    + AtlasExporter.MIN_PIXEL_SIZE
                                    + " and "
                                    + AtlasExporter.MAX_PIXEL_SIZE
                                    + ".");
            this.statusIsError = true;
            return;
        }
        final Minecraft client = Minecraft.getInstance();
        if (!AtlasExporter.start(client, this.selectedKind, this.pixelSize, this)) {
            this.status = Component.literal("Another atlas export is already running.");
            this.statusIsError = true;
        }
        this.updateControls();
    }

    private void exportGlint() {
        if (!this.sizeIsValid()) {
            this.status =
                    Component.literal(
                            "Pixel size must be between "
                                    + AtlasExporter.MIN_PIXEL_SIZE
                                    + " and "
                                    + AtlasExporter.MAX_PIXEL_SIZE
                                    + ".");
            this.statusIsError = true;
            return;
        }
        if (!GlintExporter.start(Minecraft.getInstance(), this.pixelSize, this)) {
            this.status = Component.literal("Another atlas export is already running.");
            this.statusIsError = true;
        }
        this.updateControls();
    }

    private void updateControls() {
        final boolean exporting = AtlasExporter.isExporting();
        this.controlsExporting = exporting;
        if (this.atlasButton != null) {
            this.atlasButton.active = !exporting;
            this.decreaseSizeButton.active =
                    !exporting && this.pixelSize > AtlasExporter.MIN_PIXEL_SIZE;
            this.increaseSizeButton.active =
                    !exporting && this.pixelSize < AtlasExporter.MAX_PIXEL_SIZE;
            this.sizeBox.setEditable(!exporting);
            this.exportButton.active = !exporting && !this.catalog.isEmpty() && this.sizeIsValid();
            this.glintButton.active = !exporting && this.sizeIsValid();
            this.searchBox.setEditable(!exporting);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.controlsExporting != AtlasExporter.isExporting()) {
            this.updateControls();
        }
        this.preview.tick();
    }

    @Override
    public void removed() {
        super.removed();
        if (this.preview != null) {
            this.preview.close();
            this.preview = null;
        }
    }

    @Override
    public void extractRenderState(
            final GuiGraphicsExtractor graphics,
            final int mouseX,
            final int mouseY,
            final float delta) {
        this.extractTransparentBackground(graphics);
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        graphics.centeredText(this.font, this.title, this.width / 2, TITLE_TOP, TITLE_COLOR);
        graphics.text(
                this.font,
                "px",
                this.sizeBox.getX() + this.sizeBox.getWidth() - SIZE_UNIT_RIGHT_INSET,
                this.sizeBox.getY() + SIZE_UNIT_TOP_INSET,
                MUTED_TEXT_COLOR);

        this.renderPreview(graphics, mouseX, mouseY);
        this.renderStatus(graphics);
    }

    private void renderPreview(
            final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
        final int left = SIDE_MARGIN;
        final int right = this.width - SIDE_MARGIN;
        final int top = PREVIEW_TOP;
        final int bottom = Math.max(top, this.height - PREVIEW_BOTTOM_INSET);
        final int previewWidth = right - left;
        final int columns = Math.max(1, previewWidth / PREVIEW_CELL);
        final int visibleRows = Math.max(1, (bottom - top) / PREVIEW_CELL);
        final int totalRows = Math.ceilDiv(this.filtered.length, columns);
        this.scrollRow = Math.clamp(this.scrollRow, 0, Math.max(0, totalRows - visibleRows));

        graphics.fill(
                left - PREVIEW_BACKGROUND_PADDING,
                top - PREVIEW_BACKGROUND_PADDING,
                right + PREVIEW_BACKGROUND_PADDING,
                bottom + PREVIEW_BACKGROUND_PADDING,
                PREVIEW_BACKGROUND_COLOR);
        graphics.enableScissor(left, top, right, bottom);
        final int firstIndex = this.scrollRow * columns;
        final int visibleItems = visibleRows * columns;
        final int lastIndex = Math.min(this.filtered.length, firstIndex + visibleItems);
        this.preview.show(
                Arrays.copyOfRange(this.filtered, Math.min(firstIndex, lastIndex), lastIndex),
                PREVIEW_ITEM_SIZE * Minecraft.getInstance().getWindow().getGuiScale());
        for (int index = firstIndex; index < lastIndex; index++) {
            final int localIndex = index - firstIndex;
            final int row = localIndex / columns;
            final int column = localIndex % columns;
            final int x = left + column * PREVIEW_CELL + (PREVIEW_CELL - PREVIEW_ITEM_SIZE) / 2;
            final int y = top + row * PREVIEW_CELL + (PREVIEW_CELL - PREVIEW_ITEM_SIZE) / 2;
            final AtlasCatalog.Entry entry = this.catalog.get(this.filtered[index]);
            this.preview.draw(graphics, this.filtered[index], x, y, PREVIEW_ITEM_SIZE);

            if (mouseX >= x
                    && mouseX < x + PREVIEW_ITEM_SIZE
                    && mouseY >= y
                    && mouseY < y + PREVIEW_ITEM_SIZE) {
                graphics.fill(
                        x - 1,
                        y - 1,
                        x + PREVIEW_ITEM_SIZE + 1,
                        y + PREVIEW_ITEM_SIZE + 1,
                        HOVER_COLOR);
                graphics.setTooltipForNextFrame(
                        this.font, Component.literal(entry.label()), mouseX, mouseY);
            }
        }
        graphics.disableScissor();

        final String count =
                this.filtered.length == this.catalog.size()
                        ? this.catalog.size() + " items"
                        : this.filtered.length + " of " + this.catalog.size() + " items";
        final String previewStatus = this.preview.status();
        graphics.text(
                this.font,
                previewStatus == null ? count : count + " – " + previewStatus,
                left,
                bottom + PREVIEW_COUNT_TOP_OFFSET,
                MUTED_TEXT_COLOR);
    }

    private void renderStatus(final GuiGraphicsExtractor graphics) {
        final int bottom = this.height - STATUS_BOTTOM_INSET;
        if (this.progress != null) {
            final int barWidth = Math.min(PROGRESS_MAX_WIDTH, this.width / PROGRESS_WIDTH_DIVISOR);
            final int barLeft = this.width - barWidth - SIDE_MARGIN;
            graphics.fill(
                    barLeft,
                    bottom - PROGRESS_HALF_HEIGHT,
                    this.width - SIDE_MARGIN,
                    bottom + PROGRESS_HALF_HEIGHT,
                    PROGRESS_BACKGROUND_COLOR);
            final int completedWidth = barWidth * this.progress.percentage() / PERCENTAGE_SCALE;
            graphics.fill(
                    barLeft,
                    bottom - PROGRESS_HALF_HEIGHT,
                    barLeft + completedWidth,
                    bottom + PROGRESS_HALF_HEIGHT,
                    PROGRESS_FILL_COLOR);
        }
        final int color = this.statusIsError ? ERROR_TEXT_COLOR : STATUS_TEXT_COLOR;
        List<FormattedCharSequence> lines =
                this.font.split(this.status, this.width - SIDE_MARGIN * 2);
        if (lines.size() > 2) {
            lines =
                    List.of(
                            lines.getFirst(),
                            Language.getInstance()
                                    .getVisualOrder(Component.literal("… (full message in chat)")));
        }
        for (int line = 0; line < lines.size(); line++) {
            graphics.centeredText(
                    this.font,
                    lines.get(line),
                    this.width / 2,
                    this.height - STATUS_TEXT_BOTTOM_INSET + line * STATUS_LINE_HEIGHT,
                    color);
        }
    }

    @Override
    public boolean mouseScrolled(
            final double mouseX,
            final double mouseY,
            final double horizontalAmount,
            final double verticalAmount) {
        if (super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)) {
            return true;
        }
        if (mouseY >= PREVIEW_TOP
                && mouseY < this.height - PREVIEW_BOTTOM_INSET
                && verticalAmount != 0.0) {
            this.scrollRow = Math.max(0, this.scrollRow - (int) Math.signum(verticalAmount));
            return true;
        }
        return false;
    }

    @Override
    public void onProgress(final AtlasExporter.Progress currentProgress) {
        this.progress = currentProgress;
        this.status =
                Component.literal(
                        currentProgress.message()
                                + " "
                                + currentProgress.completed()
                                + '/'
                                + currentProgress.total());
        this.statusIsError = false;
        this.updateControls();
    }

    @Override
    public void onSuccess(final AtlasExporter.Result result) {
        this.progress = null;
        this.status =
                Component.literal(
                        "Saved "
                                + result.summary()
                                + " to "
                                + result.images().getFirst().getFileName()
                                + (result.images().size() > 1
                                        ? " and " + (result.images().size() - 1) + " more pages."
                                        : "."));
        this.statusIsError = false;
        this.updateControls();
        announceSuccess(result);
    }

    @Override
    public void onFailure(final Throwable error) {
        this.progress = null;
        this.reportFailure(error);
        this.updateControls();
        announceFailure(error);
    }

    private void reportFailure(final Throwable error) {
        this.status = Component.literal("Export failed: " + describe(error));
        this.statusIsError = true;
        TextureAtlasGenerator.LOGGER.error("Atlas generation failed", error);
    }

    public static String describe(final Throwable error) {
        final String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    public static void announceSuccess(final AtlasExporter.Result result) {
        final List<Component> links = new ArrayList<>();
        if (result.images().size() == 1) {
            links.add(openFileLink(result.images().getFirst()));
        } else {
            links.add(openFileLink(result.images().getFirst()));
            links.add(
                    openLink(
                            result.directory(),
                            "the other " + (result.images().size() - 1) + " pages"));
        }
        result.mappings().forEach(path -> links.add(openFileLink(path)));
        final MutableComponent message =
                Component.literal("[Texture Atlas Generator] Saved " + result.summary() + ": ");
        for (int index = 0; index < links.size(); index++) {
            if (index > 0) {
                message.append(Component.literal(index == links.size() - 1 ? " and " : ", "));
            }
            message.append(links.get(index));
        }
        Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(message);
    }

    public static void announceFailure(final Throwable error) {
        Minecraft.getInstance()
                .gui
                .hud
                .getChat()
                .addClientSystemMessage(
                        Component.literal(
                                        "[Texture Atlas Generator] Export failed: "
                                                + describe(error))
                                .withStyle(style -> style.withColor(CHAT_ERROR_COLOR)));
    }

    private static Component openFileLink(final Path path) {
        return openLink(path, path.getFileName().toString());
    }

    private static Component openLink(final Path path, final String text) {
        return Component.literal(text)
                .withStyle(
                        style ->
                                style.withUnderlined(true)
                                        .withClickEvent(new ClickEvent.OpenFile(path)));
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(this.parent);
    }
}
