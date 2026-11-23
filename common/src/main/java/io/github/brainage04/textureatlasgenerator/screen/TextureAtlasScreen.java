package io.github.brainage04.textureatlasgenerator.screen;

import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasCatalog;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasExporter;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasKind;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasPreview;
import io.github.brainage04.textureatlasgenerator.atlas.GlintExporter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.locale.Language;
import net.minecraft.util.FormattedCharSequence;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class TextureAtlasScreen extends Screen implements AtlasExporter.Listener {
    private static final int CONTROL_HEIGHT = 20;
    private static final int CONTROL_GAP = 6;
    private static final int SECTION_GAP = 8;
    private static final int LINE_HEIGHT = 10;
    private static final int TITLE_Y = 14;
    private static final int CONTROLS_Y = 32;
    private static final int SECOND_ROW_Y = CONTROLS_Y + CONTROL_HEIGHT + CONTROL_GAP;
    private static final int PREVIEW_TOP = SECOND_ROW_Y + CONTROL_HEIGHT + SECTION_GAP;
    private static final int PREVIEW_CELL = 36;
    private static final int PREVIEW_ITEM_SIZE = 32;
    private static final int COLUMN_MARGIN = 12;
    private static final int MAX_COLUMN_WIDTH = 520;
    private static final int EXPORT_WIDTH = 111;
    private static final int GLINT_WIDTH = 100;
    private static final int SIZE_BOX_WIDTH = 50;
    private static final int STEP_BUTTON_WIDTH = 20;
    private static final int FOOTER_BOTTOM_MARGIN = 10;
    private static final int FOOTER_LINES = 3;

    private final Screen parent;

    private AtlasKind selectedKind = AtlasKind.VANILLA;
    private int pixelSize = AtlasExporter.DEFAULT_PIXEL_SIZE;
    private List<AtlasCatalog.Entry> catalog = List.of();
    private AtlasKind catalogKind;
    private int[] filtered = new int[0];
    private AtlasPreview preview;
    private int scrollRow;
    private AtlasExporter.Progress progress;
    private Component status = Component.literal("Choose an atlas and export size.");
    private boolean statusIsError;
    private boolean exportOnOpen;
    private int glintExportOnOpen;
    private boolean controlsExporting;

    private CycleButton<AtlasKind> atlasButton;
    private Button decreaseSizeButton;
    private Button increaseSizeButton;
    private EditBox sizeBox;
    private Button exportButton;
    private Button glintButton;
    private EditBox searchBox;

    public TextureAtlasScreen(Screen parent) {
        super(Component.literal(TextureAtlasGenerator.MOD_NAME));
        this.parent = parent;
    }

    public void setSelection(AtlasKind kind, int requestedPixelSize) {
        selectedKind = kind;
        pixelSize = Math.clamp(
                requestedPixelSize,
                AtlasExporter.MIN_PIXEL_SIZE,
                AtlasExporter.MAX_PIXEL_SIZE
        );
    }

    public void startExportOnOpen() {
        exportOnOpen = true;
    }

    public void startGlintExportOnOpen(int requestedPixelSize) {
        setPixelSize(requestedPixelSize);
        glintExportOnOpen = pixelSize;
    }

    private void configurePreview() {
        if (preview != null && !catalog.isEmpty()) {
            preview.configure(selectedKind, catalog, pixelSize);
        }
    }

    @Override
    protected void init() {
        String search = searchBox == null ? "" : searchBox.getValue();
        if (preview == null) {
            preview = new AtlasPreview(Minecraft.getInstance());
        }
        int left = columnLeft();
        int columnWidth = columnWidth();
        int right = left + columnWidth;

        int trailingWidth =
                EXPORT_WIDTH + STEP_BUTTON_WIDTH * 2 + SIZE_BOX_WIDTH + CONTROL_GAP * 4;
        int typeWidth = Math.max(96, columnWidth - trailingWidth);

        atlasButton = addRenderableWidget(CycleButton.builder(
                        kind -> Component.literal(kind.displayName()),
                        selectedKind
                )
                .withValues(List.of(AtlasKind.values()))
                .create(
                        left,
                        CONTROLS_Y,
                        typeWidth,
                        CONTROL_HEIGHT,
                        Component.literal("Atlas"),
                        (button, kind) -> {
                            selectedKind = kind;
                            reloadCatalog();
                            updateControls();
                        }
                ));

        int sizeX = left + typeWidth + CONTROL_GAP;
        decreaseSizeButton = addRenderableWidget(Button.builder(
                Component.literal("−"),
                button -> setPixelSize(Math.max(1, pixelSize / 2))
        ).bounds(sizeX, CONTROLS_Y, STEP_BUTTON_WIDTH, CONTROL_HEIGHT).build());
        sizeBox = addRenderableWidget(new EditBox(
                font,
                sizeX + STEP_BUTTON_WIDTH + CONTROL_GAP,
                CONTROLS_Y,
                SIZE_BOX_WIDTH,
                CONTROL_HEIGHT,
                Component.literal("Pixel size")
        ));
        sizeBox.setMaxLength(4);
        sizeBox.setValue(Integer.toString(pixelSize));
        sizeBox.setResponder(this::onSizeTyped);
        increaseSizeButton = addRenderableWidget(Button.builder(
                Component.literal("+"),
                button -> setPixelSize(pixelSize * 2)
        ).bounds(
                sizeBox.getX() + SIZE_BOX_WIDTH + CONTROL_GAP,
                CONTROLS_Y,
                STEP_BUTTON_WIDTH,
                CONTROL_HEIGHT).build());
        exportButton = addRenderableWidget(Button.builder(
                Component.literal("Export atlas"),
                button -> export()
        ).bounds(right - EXPORT_WIDTH, CONTROLS_Y, EXPORT_WIDTH, CONTROL_HEIGHT).build());

        searchBox = addRenderableWidget(new EditBox(
                font,
                left,
                SECOND_ROW_Y,
                columnWidth - GLINT_WIDTH - CONTROL_GAP,
                CONTROL_HEIGHT,
                Component.literal("Search atlas items")
        ));
        searchBox.setHint(Component.literal("Search by item name or identifier"));
        searchBox.setValue(search);
        searchBox.setResponder(ignored -> applySearch());
        glintButton = addRenderableWidget(Button.builder(
                Component.literal("Export glint"),
                button -> exportGlint()
        ).bounds(right - GLINT_WIDTH, SECOND_ROW_Y, GLINT_WIDTH, CONTROL_HEIGHT)
                .tooltip(Tooltip.create(Component.literal("Exports one cell of the 82.5 s enchantment glint loop, at the pixel size above, "
                        + "as an animated WebP to draw over icons.")))
                .build());

        // init() runs again whenever resources reload; keep the catalog and search across it.
        if (catalogKind != selectedKind) {
            reloadCatalog();
        } else {
            applySearch();
            configurePreview();
        }
        updateControls();
        if (exportOnOpen) {
            exportOnOpen = false;
            export();
        } else if (glintExportOnOpen > 0) {
            glintExportOnOpen = 0;
            exportGlint();
        }
    }

    private int columnWidth() {
        return Math.min(MAX_COLUMN_WIDTH, width - COLUMN_MARGIN * 2);
    }

    private int columnLeft() {
        return (width - columnWidth()) / 2;
    }

    private void reloadCatalog() {
        try {
            catalog = AtlasCatalog.create(selectedKind);
            catalogKind = selectedKind;
            applySearch();
            status = Component.literal(selectedKind.displayName() + ": " + catalog.size()
                    + " items. The preview shows them as the export will draw them.");
            statusIsError = false;
            configurePreview();
        } catch (Throwable error) {
            catalog = List.of();
            catalogKind = null;
            filtered = new int[0];
            reportFailure(error);
        }
    }

    private void applySearch() {
        String query = searchBox == null ? "" : searchBox.getValue().strip().toLowerCase(Locale.ROOT);
        List<Integer> matches = new ArrayList<>();
        for (int index = 0; index < catalog.size(); index++) {
            if (query.isEmpty() || catalog.get(index).searchText().contains(query)) {
                matches.add(index);
            }
        }
        filtered = matches.stream().mapToInt(Integer::intValue).toArray();
        scrollRow = 0;
    }

    private void setPixelSize(int requested) {
        pixelSize = Math.clamp(requested, AtlasExporter.MIN_PIXEL_SIZE, AtlasExporter.MAX_PIXEL_SIZE);
        if (sizeBox != null && !sizeBox.getValue().equals(Integer.toString(pixelSize))) {
            sizeBox.setValue(Integer.toString(pixelSize));
        }
        configurePreview();
        updateControls();
    }

    private void onSizeTyped(String value) {
        if (value.matches("\\d{1,4}")) {
            int typed = Integer.parseInt(value);
            if (typed >= AtlasExporter.MIN_PIXEL_SIZE && typed <= AtlasExporter.MAX_PIXEL_SIZE) {
                pixelSize = typed;
                configurePreview();
            }
        }
        updateControls();
    }

    private boolean sizeIsValid() {
        return sizeBox == null || sizeBox.getValue().equals(Integer.toString(pixelSize));
    }

    private void export() {
        if (!sizeIsValid()) {
            status = Component.literal("Pixel size must be between " + AtlasExporter.MIN_PIXEL_SIZE
                    + " and " + AtlasExporter.MAX_PIXEL_SIZE + ".");
            statusIsError = true;
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (!AtlasExporter.start(client, selectedKind, pixelSize, this)) {
            status = Component.literal("Another atlas export is already running.");
            statusIsError = true;
        }
        updateControls();
    }

    private void exportGlint() {
        if (!sizeIsValid()) {
            status = Component.literal("Pixel size must be between " + AtlasExporter.MIN_PIXEL_SIZE
                    + " and " + AtlasExporter.MAX_PIXEL_SIZE + ".");
            statusIsError = true;
            return;
        }
        if (!GlintExporter.start(Minecraft.getInstance(), pixelSize, this)) {
            status = Component.literal("Another atlas export is already running.");
            statusIsError = true;
        }
        updateControls();
    }

    private void updateControls() {
        boolean exporting = AtlasExporter.isExporting();
        controlsExporting = exporting;
        if (atlasButton != null) {
            atlasButton.active = !exporting;
            decreaseSizeButton.active = !exporting && pixelSize > AtlasExporter.MIN_PIXEL_SIZE;
            increaseSizeButton.active = !exporting && pixelSize < AtlasExporter.MAX_PIXEL_SIZE;
            sizeBox.setEditable(!exporting);
            exportButton.active = !exporting && !catalog.isEmpty() && sizeIsValid();
            glintButton.active = !exporting && sizeIsValid();
            searchBox.setEditable(!exporting);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (controlsExporting != AtlasExporter.isExporting()) {
            updateControls();
        }
        preview.tick();
    }

    @Override
    public void removed() {
        super.removed();
        if (preview != null) {
            preview.close();
            preview = null;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        extractTransparentBackground(graphics);
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        graphics.centeredText(font, title, width / 2, TITLE_Y, 0xFFFFFFFF);
        graphics.text(font, "px", sizeBox.getX() + sizeBox.getWidth() - 4 - font.width("px"), sizeBox.getY() + 6, 0xFFA0A0A0);

        renderPreview(graphics, mouseX, mouseY);
        renderFooter(graphics);
    }

    private void renderPreview(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int left = columnLeft();
        int right = left + columnWidth();
        int top = PREVIEW_TOP;
        int bottom = previewBottom();
        int columns = Math.max(1, (right - left) / PREVIEW_CELL);
        int visibleRows = Math.max(1, (bottom - top) / PREVIEW_CELL);
        int totalRows = Math.ceilDiv(filtered.length, columns);
        scrollRow = Math.clamp(scrollRow, 0, Math.max(0, totalRows - visibleRows));

        // The grid is centred in the panel, so the unused width is split evenly instead of piling up on the right.
        int gridLeft = left + ((right - left) - columns * PREVIEW_CELL) / 2;
        graphics.fill(left, top, right, bottom, 0x90000000);
        graphics.enableScissor(left, top, right, bottom);
        int firstIndex = scrollRow * columns;
        int visibleItems = visibleRows * columns;
        int lastIndex = Math.min(filtered.length, firstIndex + visibleItems);
        preview.show(Arrays.copyOfRange(filtered, Math.min(firstIndex, lastIndex), lastIndex),
                PREVIEW_ITEM_SIZE * Minecraft.getInstance().getWindow().getGuiScale());
        for (int index = firstIndex; index < lastIndex; index++) {
            int localIndex = index - firstIndex;
            int row = localIndex / columns;
            int column = localIndex % columns;
            int x = gridLeft + column * PREVIEW_CELL + (PREVIEW_CELL - PREVIEW_ITEM_SIZE) / 2;
            int y = top + row * PREVIEW_CELL + (PREVIEW_CELL - PREVIEW_ITEM_SIZE) / 2;
            AtlasCatalog.Entry entry = catalog.get(filtered[index]);
            preview.draw(graphics, filtered[index], x, y, PREVIEW_ITEM_SIZE);

            if (mouseX >= x && mouseX < x + PREVIEW_ITEM_SIZE
                    && mouseY >= y && mouseY < y + PREVIEW_ITEM_SIZE) {
                graphics.fill(x - 1, y - 1, x + PREVIEW_ITEM_SIZE + 1, y + PREVIEW_ITEM_SIZE + 1, 0x60FFFFFF);
                graphics.setTooltipForNextFrame(font, Component.literal(entry.label()), mouseX, mouseY);
            }
        }
        graphics.disableScissor();
    }

    private int previewBottom() {
        return Math.max(PREVIEW_TOP, footerTop() - SECTION_GAP);
    }

    private int footerTop() {
        return height - FOOTER_BOTTOM_MARGIN - FOOTER_LINES * LINE_HEIGHT;
    }

    /** The count and the status share one left edge and one line height, so the block reads as one column. */
    private void renderFooter(GuiGraphicsExtractor graphics) {
        int left = columnLeft();
        int right = left + columnWidth();
        String count = filtered.length == catalog.size()
                ? catalog.size() + " items"
                : filtered.length + " of " + catalog.size() + " items";
        String previewStatus = preview.status();
        graphics.text(font, previewStatus == null ? count : count + " – " + previewStatus,
                left, footerTop(), 0xFFA0A0A0);

        int color = statusIsError ? 0xFFFF7070 : 0xFFB0B0B0;
        List<FormattedCharSequence> lines = font.split(status, columnWidth());
        if (lines.size() > 2) {
            lines = List.of(lines.getFirst(), Language.getInstance().getVisualOrder(
                    Component.literal("… (full message in chat)")));
        }
        for (int line = 0; line < lines.size(); line++) {
            graphics.text(font, lines.get(line), left, footerTop() + (line + 1) * LINE_HEIGHT, color);
        }

        if (progress != null) {
            int barWidth = Math.min(240, width / 3);
            int barLeft = right - barWidth;
            int barY = footerTop() + FOOTER_LINES * LINE_HEIGHT - 3;
            graphics.fill(barLeft, barY, right, barY + 6, 0xFF303030);
            int completedWidth = barWidth * progress.percentage() / 100;
            graphics.fill(barLeft, barY, barLeft + completedWidth, barY + 6, 0xFF4CAF50);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)) {
            return true;
        }
        if (mouseY >= PREVIEW_TOP && mouseY < previewBottom() && verticalAmount != 0.0) {
            scrollRow = Math.max(0, scrollRow - (int) Math.signum(verticalAmount));
            return true;
        }
        return false;
    }

    @Override
    public void onProgress(AtlasExporter.Progress currentProgress) {
        progress = currentProgress;
        status = Component.literal(
                currentProgress.message() + " " + currentProgress.completed() + '/' + currentProgress.total()
        );
        statusIsError = false;
        updateControls();
    }

    @Override
    public void onSuccess(AtlasExporter.Result result) {
        progress = null;
        status = Component.literal("Saved " + result.summary() + " to " + result.images().getFirst().getFileName()
                + (result.images().size() > 1 ? " and " + (result.images().size() - 1) + " more pages." : "."));
        statusIsError = false;
        updateControls();
        announceSuccess(result);
    }

    @Override
    public void onFailure(Throwable error) {
        progress = null;
        reportFailure(error);
        updateControls();
        announceFailure(error);
    }

    private void reportFailure(Throwable error) {
        status = Component.literal("Export failed: " + describe(error));
        statusIsError = true;
        TextureAtlasGenerator.LOGGER.error("Atlas generation failed", error);
    }

    public static String describe(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    public static void announceSuccess(AtlasExporter.Result result) {
        List<Component> links = new ArrayList<>();
        if (result.images().size() == 1) {
            links.add(openFileLink(result.images().getFirst()));
        } else {
            links.add(openFileLink(result.images().getFirst()));
            links.add(openLink(result.directory(), "the other " + (result.images().size() - 1) + " pages"));
        }
        result.mappings().forEach(path -> links.add(openFileLink(path)));
        MutableComponent message = Component.literal("[Texture Atlas Generator] Saved " + result.summary() + ": ");
        for (int index = 0; index < links.size(); index++) {
            if (index > 0) {
                message.append(Component.literal(index == links.size() - 1 ? " and " : ", "));
            }
            message.append(links.get(index));
        }
        Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(message);
    }

    public static void announceFailure(Throwable error) {
        Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(
                Component.literal("[Texture Atlas Generator] Export failed: " + describe(error))
                        .withStyle(style -> style.withColor(0xFF7070)));
    }

    private static Component openFileLink(Path path) {
        return openLink(path, path.getFileName().toString());
    }

    private static Component openLink(Path path, String text) {
        return Component.literal(text).withStyle(style -> style
                .withUnderlined(true)
                .withClickEvent(new ClickEvent.OpenFile(path))
        );
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(parent);
    }
}
