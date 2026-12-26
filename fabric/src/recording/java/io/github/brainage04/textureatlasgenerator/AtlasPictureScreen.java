package io.github.brainage04.textureatlasgenerator;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Shows an exported atlas in the film, first whole and then closer up. */
final class AtlasPictureScreen extends Screen {
    static final int WHOLE_TICKS = 30;
    static final int ZOOM_TICKS = 50;

    private static final Identifier TEXTURE =
            Identifier.fromNamespaceAndPath(TextureAtlasGenerator.MOD_ID, "film_exported_atlas");
    private static final int BACKGROUND = 0xFF202428;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int TITLE_LEFT = 12;
    private static final int TITLE_BOTTOM = 20;
    private static final int TITLE_PADDING = 4;
    private static final float WHOLE = 0.94F;
    private static final float ZOOM = 4.0F;

    private final NativeImage image;
    private int ticks;

    AtlasPictureScreen(final Path atlas) {
        super(Component.literal(atlas.getFileName().toString()));
        this.image = decode(atlas);
    }

    /**
     * The game reads PNG only, so ffmpeg, which every recording needs anyway, converts the WebP.
     */
    private static NativeImage decode(final Path atlas) {
        try {
            final Path png = Files.createTempFile("atlas-film", ".png");
            try {
                final Process ffmpeg =
                        new ProcessBuilder(
                                        List.of(
                                                "ffmpeg",
                                                "-v",
                                                "error",
                                                "-y",
                                                "-i",
                                                atlas.toString(),
                                                png.toString()))
                                .inheritIO()
                                .start();
                if (ffmpeg.waitFor() != 0) {
                    throw new AssertionError("ffmpeg could not read " + atlas);
                }
                return NativeImage.read(Files.readAllBytes(png));
            } finally {
                Files.delete(png);
            }
        } catch (IOException error) {
            throw new AssertionError("Unable to show " + atlas, error);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }

    @Override
    protected void init() {
        this.minecraft.getTextureManager().register(TEXTURE, new SmoothTexture(this.image));
    }

    @Override
    public void tick() {
        this.ticks++;
    }

    @Override
    public void removed() {
        this.minecraft.getTextureManager().release(TEXTURE);
    }

    @Override
    public void extractRenderState(
            final GuiGraphicsExtractor graphics,
            final int mouseX,
            final int mouseY,
            final float delta) {
        graphics.fill(0, 0, this.width, this.height, BACKGROUND);
        final float time =
                this.ticks + this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        final float zoomed = Math.clamp((time - WHOLE_TICKS) / ZOOM_TICKS, 0.0F, 1.0F);
        final float eased = zoomed * zoomed * (3.0F - 2.0F * zoomed);
        final float size = this.height * WHOLE * (float) Math.pow(ZOOM, eased);
        final int side = this.image.getWidth();
        graphics.pose().pushMatrix();
        graphics.pose().translate((this.width - size) / 2.0F, (this.height - size) / 2.0F);
        graphics.pose().scale(size / side, size / side);
        graphics.blit(TEXTURE, 0, 0, side, side, 0.0F, 1.0F, 0.0F, 1.0F);
        graphics.pose().popMatrix();
        final int top = this.height - TITLE_BOTTOM;
        final int right = TITLE_LEFT + this.font.width(this.title) + TITLE_PADDING;
        graphics.fill(
                TITLE_LEFT - TITLE_PADDING,
                top - TITLE_PADDING,
                right,
                top + this.font.lineHeight + TITLE_PADDING,
                BACKGROUND);
        graphics.text(this.font, this.title, TITLE_LEFT, top, WHITE);
    }

    private static final class SmoothTexture extends DynamicTexture {
        private SmoothTexture(final NativeImage image) {
            super(() -> "Exported atlas in the film", image);
            this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }
}
