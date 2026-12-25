package io.github.brainage04.textureatlasgenerator;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.brainage04.minecraftmodconventions.ClientGameTestMouse;
import io.github.brainage04.minecraftmodconventions.GalleryView;
import io.github.brainage04.minecraftmodconventions.NaturalGallery;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasExporter;
import io.github.brainage04.textureatlasgenerator.atlas.EnumAtlasKind;
import io.github.brainage04.textureatlasgenerator.screen.TextureAtlasScreen;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.CameraType;
import net.minecraft.world.Difficulty;

/** Takes two store pictures of each atlas: all of its items, and a search. */
@SuppressWarnings("UnstableApiUsage") // Fabric marks its client GameTest API experimental
public final class TextureAtlasGallery implements FabricClientGameTest {
    private static final GalleryView VALLEY = new GalleryView(116.5D, 104.0D, -60.5D, 90.0F, 5.0F);
    private static final int PREVIEW_TICKS = 60;
    private static final int SKIN_TIMEOUT_TICKS = 2400;

    private record Atlas(EnumAtlasKind kind, String browser, String search, String query) {}

    private static final List<Atlas> ATLASES =
            List.of(
                    new Atlas(EnumAtlasKind.VANILLA, "01-every-item", "02-search", "diamond"),
                    new Atlas(
                            EnumAtlasKind.SKYBLOCK_ALL,
                            "03-every-skyblock-item",
                            "04-skyblock-search",
                            "dragon"),
                    new Atlas(
                            EnumAtlasKind.SKYBLOCK_BAZAAR,
                            "05-every-bazaar-item",
                            "06-bazaar-search",
                            "perfect"));

    @Override
    public void runTest(final ClientGameTestContext context) {
        NaturalGallery.run(
                context, Difficulty.PEACEFUL, _ -> VALLEY, TextureAtlasGallery::takePictures);
    }

    private static void takePictures(final NaturalGallery gallery) {
        final ClientGameTestContext context = gallery.context();
        gallery.look(VALLEY, CameraType.FIRST_PERSON);
        gallery.settle();
        gallery.clearHud();
        gallery.hideHud(true);
        for (final Atlas atlas : ATLASES) {
            if (gallery.wants(atlas.browser()) || gallery.wants(atlas.search())) {
                takeAtlas(gallery, atlas);
            }
        }
        context.setScreen(() -> null);
        gallery.hideHud(false);
    }

    private static void takeAtlas(final NaturalGallery gallery, final Atlas atlas) {
        final ClientGameTestContext context = gallery.context();
        context.setScreen(
                () -> {
                    final TextureAtlasScreen screen = new TextureAtlasScreen(null);
                    screen.setSelection(atlas.kind(), AtlasExporter.DEFAULT_PIXEL_SIZE);
                    return screen;
                });
        if (gallery.wants(atlas.browser())) {
            awaitPreview(context);
            gallery.capture(atlas.browser());
        }
        if (gallery.wants(atlas.search())) {
            ClientGameTestMouse.click(
                    context,
                    TextureAtlasShowcase.centre(context, "Search atlas items"),
                    InputConstants.MOUSE_BUTTON_LEFT);
            context.getInput().typeChars(atlas.query());
            ClientGameTestMouse.glideTo(context, TextureAtlasShowcase.firstItem(context));
            awaitPreview(context);
            gallery.capture(atlas.search());
        }
    }

    /** The skins of the player heads are downloaded first. */
    private static void awaitPreview(final ClientGameTestContext context) {
        context.waitTicks(PREVIEW_TICKS);
        context.waitFor(
                client -> ((TextureAtlasScreen) client.gui.screen()).isPreviewReady(),
                SKIN_TIMEOUT_TICKS);
        context.waitTick();
    }
}
