package io.github.brainage04.textureatlasgenerator;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.brainage04.minecraftmodconventions.ClientGameTestMouse;
import io.github.brainage04.minecraftmodconventions.GalleryView;
import io.github.brainage04.minecraftmodconventions.NaturalGallery;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasExporter;
import io.github.brainage04.textureatlasgenerator.screen.TextureAtlasScreen;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.CameraType;
import net.minecraft.world.Difficulty;

/** Takes the three store pictures of TextureAtlasGenerator. */
@SuppressWarnings("UnstableApiUsage") // Fabric marks its client GameTest API experimental
public final class TextureAtlasGallery implements FabricClientGameTest {
    private static final GalleryView VALLEY =
            new GalleryView(116.5D, 104.0D, -60.5D, 90.0F, 5.0F);
    private static final int PREVIEW_TICKS = 60;
    private static final int EXPORT_TIMEOUT_TICKS = 2400;

    @Override
    public void runTest(final ClientGameTestContext context) {
        NaturalGallery.run(context, Difficulty.PEACEFUL, _ -> VALLEY, this::takePictures);
    }

    private void takePictures(final NaturalGallery gallery) {
        final ClientGameTestContext context = gallery.context();
        final boolean browser = gallery.wants("01-every-item");
        final boolean search = gallery.wants("02-search");
        final boolean atlas = gallery.wants("03-exported-atlas");
        gallery.look(VALLEY, CameraType.FIRST_PERSON);
        gallery.settle();
        gallery.clearHud();
        gallery.hideHud(true);
        context.getInput().pressKey(InputConstants.KEY_G);
        context.waitForScreen(TextureAtlasScreen.class);
        if (browser) {
            context.waitTicks(PREVIEW_TICKS);
            gallery.capture("01-every-item");
        }
        if (search) {
            ClientGameTestMouse.click(
                    context,
                    TextureAtlasShowcase.centre(context, "Search atlas items"),
                    InputConstants.MOUSE_BUTTON_LEFT);
            context.getInput().typeChars("diamond");
            ClientGameTestMouse.glideTo(context, TextureAtlasShowcase.firstItem(context));
            context.waitTicks(PREVIEW_TICKS);
            gallery.capture("02-search");
        }
        if (atlas) {
            context.runOnClient(
                    client ->
                            ((TextureAtlasScreen) client.gui.screen())
                                    .setSelection(
                                            TextureAtlasShowcase.KIND,
                                            TextureAtlasShowcase.PIXEL_SIZE));
            ClientGameTestMouse.click(
                    context,
                    TextureAtlasShowcase.centre(context, "Export atlas"),
                    InputConstants.MOUSE_BUTTON_LEFT);
            context.waitFor(client -> AtlasExporter.isExporting());
            context.waitFor(client -> !AtlasExporter.isExporting(), EXPORT_TIMEOUT_TICKS);
            final Path exported = TextureAtlasShowcase.exportedAtlas(context);
            context.setScreen(() -> new AtlasPictureScreen(exported));
            context.waitTicks(2);
            gallery.capture("03-exported-atlas");
        }
        context.setScreen(() -> null);
        gallery.hideHud(false);
    }
}
