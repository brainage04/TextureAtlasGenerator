package io.github.brainage04.textureatlasgenerator.atlas;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import java.nio.ByteBuffer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.WindowRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.world.item.ItemStack;

final class AtlasItemRenderer {

    private final Minecraft client;

    AtlasItemRenderer(final Minecraft client) {
        this.client = client;
    }

    /**
     * The cell size to draw on the GPU for {@code pixelSize}, a multiple of it. Below {@link
     * GuiRenderer#DEFAULT_ITEM_SIZE} the GUI renderer would point-sample a single texel per output
     * pixel, so thin items vanish. They are drawn at a multiple of that size instead and
     * area-averaged down with {@link #downsample}.
     */
    static int renderSize(final int pixelSize) {
        if (pixelSize >= GuiRenderer.DEFAULT_ITEM_SIZE) {
            return pixelSize;
        }
        int a = GuiRenderer.DEFAULT_ITEM_SIZE;
        int b = pixelSize;
        while (b != 0) {
            final int t = a % b;
            a = b;
            b = t;
        }
        return GuiRenderer.DEFAULT_ITEM_SIZE / a * pixelSize;
    }

    static void downsample(
            final ByteBuffer pixels,
            final int width,
            final int height,
            final int factor,
            final byte[] destination,
            final int destinationRowBytes,
            final int destinationOffset) {
        final int pageRowBytes = width * Integer.BYTES;
        if (factor == 1) {
            for (int y = 0; y < height; y++) {
                pixels.get(
                        (height - 1 - y) * pageRowBytes,
                        destination,
                        destinationOffset + y * destinationRowBytes,
                        pageRowBytes);
            }
            return;
        }
        final int samples = factor * factor;
        for (int outY = 0; outY < height / factor; outY++) {
            for (int outX = 0; outX < width / factor; outX++) {
                long red = 0;
                long green = 0;
                long blue = 0;
                long alpha = 0;
                for (int dy = 0; dy < factor; dy++) {
                    final int rowStart =
                            (height - 1 - (outY * factor + dy)) * pageRowBytes
                                    + outX * factor * Integer.BYTES;
                    for (int dx = 0; dx < factor; dx++) {
                        final int at = rowStart + dx * Integer.BYTES;
                        final int a =
                                pixels.get(at + AtlasImage.ALPHA_OFFSET) & AtlasImage.BYTE_MASK;
                        red += (long) (pixels.get(at) & AtlasImage.BYTE_MASK) * a;
                        green += (long) (pixels.get(at + 1) & AtlasImage.BYTE_MASK) * a;
                        blue += (long) (pixels.get(at + 2) & AtlasImage.BYTE_MASK) * a;
                        alpha += a;
                    }
                }
                final int target =
                        destinationOffset + outY * destinationRowBytes + outX * Integer.BYTES;
                if (alpha == 0) {
                    destination[target] = 0;
                    destination[target + 1] = 0;
                    destination[target + 2] = 0;
                    destination[target + AtlasImage.ALPHA_OFFSET] = 0;
                } else {
                    destination[target] = (byte) ((red + alpha / 2) / alpha);
                    destination[target + 1] = (byte) ((green + alpha / 2) / alpha);
                    destination[target + 2] = (byte) ((blue + alpha / 2) / alpha);
                    destination[target + AtlasImage.ALPHA_OFFSET] =
                            (byte) ((alpha + samples / 2) / samples);
                }
            }
        }
    }

    /** The buffer is only valid during the call. */
    interface IPageConsumer {
        /**
         * @param rgba tightly packed RGBA8 pixels, bottom row first
         * @param error the failure, in which case {@code rgba} is {@code null}
         */
        void accept(ByteBuffer rgba, int width, int height, Throwable error);
    }

    void renderPage(
            final List<ItemStack> stacks,
            final int columns,
            final int rows,
            final int pixelSize,
            final IPageConsumer consumer) {
        final int width = columns * pixelSize;
        final int height = rows * pixelSize;
        MainTarget target = null;
        try {
            target = new MainTarget(width, height);
            clear(target);
            this.renderItems(target, stacks, columns, pixelSize);
            this.capture(target, consumer);
        } catch (Throwable error) {
            if (target != null) {
                target.destroyBuffers();
            }
            consumer.accept(null, width, height, error);
        }
    }

    private void renderItems(
            final RenderTarget target,
            final List<ItemStack> stacks,
            final int columns,
            final int pixelSize) {
        final GuiRenderState renderState = new GuiRenderState();
        final GuiRenderer renderer =
                new GuiRenderer(
                        renderState, this.client.gameRenderer.featureRenderDispatcher(), List.of());
        final int renderScale = Math.max(1, Math.ceilDiv(pixelSize, GuiRenderer.DEFAULT_ITEM_SIZE));
        // The extractor's initial scissor comes from these methods, not WindowRenderState.
        final GuiGraphicsExtractor graphics =
                new GuiGraphicsExtractor(AtlasItemRenderer.this.client, renderState, 0, 0) {
                    @Override
                    public int guiWidth() {
                        return Math.ceilDiv(target.width, renderScale);
                    }

                    @Override
                    public int guiHeight() {
                        return Math.ceilDiv(target.height, renderScale);
                    }
                };
        final float itemScale = pixelSize / ((float) GuiRenderer.DEFAULT_ITEM_SIZE * renderScale);
        graphics.pose().pushMatrix();
        graphics.pose().scale(itemScale, itemScale);
        for (int index = 0; index < stacks.size(); index++) {
            final ItemStack stack = stacks.get(index);
            if (stack != null) {
                graphics.fakeItem(
                        stack,
                        index % columns * GuiRenderer.DEFAULT_ITEM_SIZE,
                        index / columns * GuiRenderer.DEFAULT_ITEM_SIZE);
            }
        }
        graphics.pose().popMatrix();

        final WindowRenderState window =
                this.client.gameRenderer.gameRenderState().windowRenderState;
        final RenderTarget previousTarget = this.client.gameRenderer.mainRenderTarget;
        final int previousWidth = window.width;
        final int previousHeight = window.height;
        final int previousGuiScale = window.guiScale;
        try (AtlasRenderContext context = new AtlasRenderContext(this.client)) {
            this.client.gameRenderer.mainRenderTarget = target;
            window.width = target.width;
            window.height = target.height;
            window.guiScale = renderScale;
            context.apply(target.width, target.height);
            renderer.render();
        } finally {
            this.client.gameRenderer.mainRenderTarget = previousTarget;
            window.width = previousWidth;
            window.height = previousHeight;
            window.guiScale = previousGuiScale;
            renderer.close();
        }
    }

    private static void clear(final RenderTarget target) {
        final CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.clearColorAndDepthTextures(
                target.getColorTexture(),
                GuiRenderer.CLEAR_COLOR,
                target.getDepthTexture(),
                RenderSystem.DEFAULT_DEPTH_CLEAR_VALUE);
    }

    private void capture(final RenderTarget target, final IPageConsumer consumer) {
        final GpuBuffer buffer =
                RenderSystem.getDevice()
                        .createBuffer(
                                () -> "Texture Atlas Generator readback",
                                GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ,
                                (long) target.width * target.height * Integer.BYTES);

        try {
            RenderSystem.getDevice()
                    .createCommandEncoder()
                    .copyTextureToBuffer(
                            target.getColorTexture(),
                            buffer,
                            0,
                            () -> finishCapture(target, buffer, consumer),
                            0);
        } catch (Throwable error) {
            buffer.close();
            target.destroyBuffers();
            consumer.accept(null, target.width, target.height, error);
        }
    }

    private static void finishCapture(
            final RenderTarget target, final GpuBuffer buffer, final IPageConsumer consumer) {
        final int width = target.width;
        final int height = target.height;
        boolean delivered = false;
        Throwable failure = null;
        try (GpuBufferSlice.MappedView mapped = buffer.map(true, false)) {
            delivered = true;
            consumer.accept(mapped.data(), width, height, null);
        } catch (Throwable error) {
            failure = error;
        } finally {
            buffer.close();
            target.destroyBuffers();
        }
        if (failure != null && !delivered) {
            consumer.accept(null, width, height, failure);
        }
    }
}
