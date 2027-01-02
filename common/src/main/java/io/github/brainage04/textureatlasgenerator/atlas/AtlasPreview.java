package io.github.brainage04.textureatlasgenerator.atlas;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class AtlasPreview implements AutoCloseable {
    private static final Identifier TEXTURE =
            Identifier.fromNamespaceAndPath(TextureAtlasGenerator.MOD_ID, "atlas_preview");

    private final Minecraft client;
    private final AtlasItemRenderer renderer;

    private EnumAtlasKind kind;
    private List<AtlasCatalog.Entry> entries = List.of();
    private int pixelSize = 1;
    private int generation;
    private List<ItemStack> stacks;
    private PlayerHeadSkins skins;
    private String problem;
    private boolean closed;

    private int[] wanted = new int[0];
    private int shownPixels = 1;

    private boolean rendering;
    private boolean failed;
    private TextureResources texture;
    private int textureSide;
    private int renderedGeneration = -1;
    private int renderedPixels;
    private int slotColumns = 1;
    private final Map<Integer, Integer> slots = new HashMap<>();

    public AtlasPreview(final Minecraft client) {
        this.client = client;
        this.renderer = new AtlasItemRenderer(client);
    }

    public void configure(
            final EnumAtlasKind newKind,
            final List<AtlasCatalog.Entry> newEntries,
            final int newPixelSize) {
        final boolean itemsChanged = newKind != this.kind || newEntries != this.entries;
        this.pixelSize = newPixelSize;
        this.failed = false;
        if (!itemsChanged) {
            return;
        }
        this.kind = newKind;
        this.entries = newEntries;
        this.generation++;
        this.slots.clear();
        this.problem = null;
        this.stacks = this.entries.stream().map(AtlasCatalog.Entry::stack).toList();
        this.skins =
                this.kind.usesPlayerHeads() ? new PlayerHeadSkins(this.client, this.entries) : null;
    }

    public void show(final int[] indices, final int displayPixels) {
        this.wanted = indices;
        this.shownPixels = Math.max(1, displayPixels);
    }

    public String status() {
        return this.problem;
    }

    public void tick() {
        if (this.closed
                || this.rendering
                || this.failed
                || this.stacks == null
                || AtlasExporter.isExporting()) {
            return;
        }
        final int cellPixels = this.cellPixels();
        final boolean current =
                this.renderedGeneration == this.generation && this.renderedPixels == cellPixels;
        if (current && Arrays.stream(this.wanted).allMatch(this.slots::containsKey)) {
            return;
        }
        this.render(this.wanted.clone(), cellPixels);
    }

    private int cellPixels() {
        return Math.min(this.pixelSize, this.shownPixels);
    }

    public boolean draw(
            final GuiGraphicsExtractor graphics,
            final int index,
            final int x,
            final int y,
            final int size) {
        final Integer slot =
                this.renderedGeneration == this.generation ? this.slots.get(index) : null;
        if (slot == null || this.texture == null) {
            return false;
        }
        final float scale = 1.0F / this.textureSide;
        final int left = slot % this.slotColumns * this.renderedPixels;
        final int top = slot / this.slotColumns * this.renderedPixels;
        graphics.blit(
                TEXTURE,
                x,
                y,
                x + size,
                y + size,
                left * scale,
                (left + this.renderedPixels) * scale,
                top * scale,
                (top + this.renderedPixels) * scale);
        return true;
    }

    private void render(final int[] indices, final int cellPixels) {
        if (indices.length == 0) {
            return;
        }
        this.rendering = true;
        final int requested = this.generation;
        final int renderSize = AtlasItemRenderer.renderSize(cellPixels);
        final int columns = AtlasLayout.columnsFor(indices.length);
        final int side = columns * cellPixels;
        final byte[] pixels =
                new byte[Math.multiplyExact(Math.multiplyExact(side, side), Integer.BYTES)];
        final int tileColumns = Math.max(1, AtlasExporter.MAX_TILE_SIZE / renderSize);
        this.renderTile(
                indices, 0, tileColumns, renderSize, cellPixels, columns, pixels, requested);
    }

    private void renderTile(
            final int[] indices,
            final int first,
            final int tileColumns,
            final int renderSize,
            final int cellPixels,
            final int columns,
            final byte[] pixels,
            final int requested) {
        if (this.closed || requested != this.generation) {
            this.rendering = false;
            return;
        }
        if (first >= indices.length) {
            this.upload(indices, cellPixels, columns, pixels);
            this.rendering = false;
            return;
        }
        final int count = Math.min(indices.length - first, tileColumns * tileColumns);
        final int tileWidth = Math.min(count, tileColumns);
        final int tileRows = Math.ceilDiv(count, tileWidth);
        final List<ItemStack> tileStacks = new ArrayList<>(tileWidth * tileRows);
        final List<AtlasCatalog.Entry> tileEntries = new ArrayList<>(count);
        for (int cell = 0; cell < tileWidth * tileRows; cell++) {
            if (cell < count) {
                tileStacks.add(this.stacks.get(indices[first + cell]));
                tileEntries.add(this.entries.get(indices[first + cell]));
            } else {
                tileStacks.add(null);
            }
        }
        final Runnable draw =
                () ->
                        this.renderer.renderPage(
                                tileStacks,
                                tileWidth,
                                tileRows,
                                renderSize,
                                (rgba, width, height, error) -> {
                                    if (error != null) {
                                        this.fail(error, requested);
                                        return;
                                    }
                                    final int tileRowBytes = tileWidth * cellPixels * Integer.BYTES;
                                    final byte[] tile =
                                            new byte[tileRowBytes * tileRows * cellPixels];
                                    AtlasItemRenderer.downsample(
                                            rgba,
                                            width,
                                            height,
                                            renderSize / cellPixels,
                                            tile,
                                            tileRowBytes,
                                            0);
                                    final int rowBytes = columns * cellPixels * Integer.BYTES;
                                    for (int cell = 0; cell < count; cell++) {
                                        final int sourceX =
                                                cell % tileWidth * cellPixels * Integer.BYTES;
                                        final int sourceY = cell / tileWidth * cellPixels;
                                        final int slot = first + cell;
                                        final int targetX =
                                                slot % columns * cellPixels * Integer.BYTES;
                                        final int targetY = slot / columns * cellPixels;
                                        for (int y = 0; y < cellPixels; y++) {
                                            System.arraycopy(
                                                    tile,
                                                    (sourceY + y) * tileRowBytes + sourceX,
                                                    pixels,
                                                    (targetY + y) * rowBytes + targetX,
                                                    cellPixels * Integer.BYTES);
                                        }
                                    }
                                    this.client.schedule(
                                            () ->
                                                    this.renderTile(
                                                            indices,
                                                            first + count,
                                                            tileColumns,
                                                            renderSize,
                                                            cellPixels,
                                                            columns,
                                                            pixels,
                                                            requested));
                                });
        if (this.skins != null) {
            this.skins.whenReady(tileEntries, draw, error -> this.fail(error, requested));
        } else {
            draw.run();
        }
    }

    private void fail(final Throwable error, final int requested) {
        this.rendering = false;
        if (this.closed || requested != this.generation) {
            return;
        }
        this.failed = true;
        this.problem = "Preview failed: " + message(error);
        TextureAtlasGenerator.LOGGER.error("Rendering the atlas preview failed", error);
    }

    private void upload(
            final int[] indices, final int cellPixels, final int columns, final byte[] rgba) {
        final int side = columns * cellPixels;
        try (NativeImage image = new NativeImage(side, side, false)) {
            for (int y = 0, at = 0; y < side; y++) {
                for (int x = 0; x < side; x++, at += Integer.BYTES) {
                    image.setPixel(
                            x,
                            y,
                            (rgba[at + AtlasImage.ALPHA_OFFSET] & AtlasImage.BYTE_MASK)
                                            << AtlasImage.ALPHA_SHIFT
                                    | (rgba[at] & AtlasImage.BYTE_MASK) << AtlasImage.RED_SHIFT
                                    | (rgba[at + 1] & AtlasImage.BYTE_MASK)
                                            << AtlasImage.GREEN_SHIFT
                                    | (rgba[at + 2] & AtlasImage.BYTE_MASK));
                }
            }
            if (this.texture != null && this.textureSide == side) {
                image.writeToGpuTexture(
                        RenderSystem.getDevice().createCommandEncoder(), this.texture.texture());
            } else {
                if (this.texture != null) {
                    this.client.getTextureManager().release(TEXTURE);
                    this.texture.close();
                }
                this.texture =
                        TextureResources.from2dImage(() -> "TextureAtlasGenerator preview", image);
                this.client
                        .getTextureManager()
                        .registerProvider(TEXTURE, new ExternalTextureProvider(this.texture));
                this.textureSide = side;
            }
        }
        this.slots.clear();
        for (int slot = 0; slot < indices.length; slot++) {
            this.slots.put(indices[slot], slot);
        }
        this.slotColumns = columns;
        this.renderedPixels = cellPixels;
        this.renderedGeneration = this.generation;
    }

    private static String message(final Throwable error) {
        final Throwable cause =
                error instanceof java.util.concurrent.CompletionException
                                && error.getCause() != null
                        ? error.getCause()
                        : error;
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    @Override
    public void close() {
        this.closed = true;
        if (this.texture != null) {
            this.client.getTextureManager().release(TEXTURE);
            this.texture.close();
            this.texture = null;
        }
    }
}
