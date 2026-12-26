package io.github.brainage04.textureatlasgenerator;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.brainage04.minecraftmodconventions.ClientGameTestCommands;
import io.github.brainage04.minecraftmodconventions.ClientGameTestMouse;
import io.github.brainage04.minecraftmodconventions.ClientGameTestRecorder;
import io.github.brainage04.minecraftmodconventions.ClientGameTestStages;
import io.github.brainage04.minecraftmodconventions.ClientGameTestTyping;
import io.github.brainage04.minecraftmodconventions.ClientGameTestWaits;
import io.github.brainage04.minecraftmodconventions.FilmMeasurements;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasExporter;
import io.github.brainage04.textureatlasgenerator.atlas.EnumAtlasKind;
import io.github.brainage04.textureatlasgenerator.screen.TextureAtlasScreen;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.world.phys.Vec2;

/** The showcase film: from the key press to the exported picture. */
@SuppressWarnings("UnstableApiUsage")
public final class TextureAtlasShowcase {
    private static final int PIXEL_SIZE = 64;
    private static final int SIZE_CLICKS =
            Integer.numberOfTrailingZeros(AtlasExporter.DEFAULT_PIXEL_SIZE / PIXEL_SIZE);
    private static final int RENDER_DISTANCE = 12;
    private static final int GUI_SCALE = 2;
    private static final int SCROLLS = 10;
    private static final int SCROLL_TICKS = 3;
    private static final int SETTLED_TICKS = 40;
    private static final int MENU_OPEN_TICKS = 3;
    private static final int LOOK_TICKS = 25;
    private static final int LOAD_TIMEOUT_TICKS = 1200;
    private static final int EXPORT_TIMEOUT_TICKS = 2400;

    private static final float FIRST_ITEM_INSET = 18.0F;
    private static final float FIRST_ITEM_Y = 108.0F;

    /** The first item of the preview, which starts at the left edge of the controls. */
    private static Vec2 firstItem(final ClientGameTestContext context) {
        return context.computeOnClient(
                client ->
                        client.gui.screen().children().stream()
                                .filter(AbstractWidget.class::isInstance)
                                .map(AbstractWidget.class::cast)
                                .filter(
                                        widget ->
                                                widget.getMessage()
                                                        .getString()
                                                        .equals("Search atlas items"))
                                .map(
                                        widget ->
                                                new Vec2(
                                                        widget.getX() + FIRST_ITEM_INSET,
                                                        FIRST_ITEM_Y))
                                .findFirst()
                                .orElseThrow());
    }

    private TextureAtlasShowcase() {}

    public static Properties serverProperties(final Properties properties) {
        properties.setProperty("view-distance", Integer.toString(RENDER_DISTANCE));
        return properties;
    }

    public static void film(final ClientGameTestContext context) {
        ClientGameTestStages.allowSettingForTake(
                context, "renderDistance", "the ground must reach the edge of the picture");
        ClientGameTestStages.allowSettingForTake(
                context, "guiScale", "The mod's screen fits between the film's panels");
        context.runOnClient(
                client -> {
                    client.options.guiScale().set(GUI_SCALE);
                    client.resizeGui();
                    client.options.renderDistance().set(RENDER_DISTANCE);
                    // The server sends chunks only out to the distance the client last told it.
                    client.options.broadcastOptions();
                });
        context.waitTicks(LOOK_TICKS);
        ClientGameTestWaits.waitForWholeView(context, SETTLED_TICKS, LOAD_TIMEOUT_TICKS);
        ClientGameTestCommands.clearChat(context);

        startStage(
                context,
                "texture_atlas.open",
                "Press G",
                "Every item in the game, ready to export");
        context.getInput().pressKey(InputConstants.KEY_G);
        context.waitForScreen(TextureAtlasScreen.class);
        // Or the hand's first movement would fall before the menu's first picture.
        ClientGameTestStages.hold(context, MENU_OPEN_TICKS);
        ClientGameTestMouse.glideTo(context, firstItem(context).add(new Vec2(180.0F, 40.0F)));
        for (int scroll = 0; scroll < SCROLLS; scroll++) {
            context.getInput().scroll(-1.0D);
            context.waitTicks(SCROLL_TICKS);
        }
        ClientGameTestMouse.glideTo(context, firstItem(context).add(new Vec2(60.0F, 40.0F)));
        ClientGameTestStages.endStage(context, "texture_atlas.open");

        startStage(context, "texture_atlas.search", "Search", "Finds items by name");
        ClientGameTestMouse.click(
                context, centre(context, "Search atlas items"), InputConstants.MOUSE_BUTTON_LEFT);
        ClientGameTestStages.hold(
                () -> {
                    ClientGameTestTyping.type(context, "diamond");
                    ClientGameTestMouse.glideTo(context, firstItem(context));
                });
        ClientGameTestStages.endStage(context, "texture_atlas.search");

        final String size = PIXEL_SIZE + " x " + PIXEL_SIZE;
        ClientGameTestStages.markStage("texture_atlas.export");
        FilmMeasurements.showNamedStep(
                context,
                "texture_atlas.export",
                "Choose a size and export",
                "Every item, " + size + " pixels each",
                "",
                size,
                "The size that the scene picks");
        for (int click = 0; click < SIZE_CLICKS; click++) {
            ClientGameTestMouse.click(
                    context, centre(context, "−"), InputConstants.MOUSE_BUTTON_LEFT);
        }
        ClientGameTestMouse.click(
                context, centre(context, "Export atlas"), InputConstants.MOUSE_BUTTON_LEFT);
        context.waitFor(client -> AtlasExporter.isExporting(), LOAD_TIMEOUT_TICKS);
        ClientGameTestStages.hold(
                () ->
                        context.waitFor(
                                client -> !AtlasExporter.isExporting(), EXPORT_TIMEOUT_TICKS));
        ClientGameTestMouse.glideTo(context, firstItem(context));
        ClientGameTestStages.endStage(context, "texture_atlas.export");

        startStage(
                context,
                "texture_atlas.saved",
                "Saved",
                "The picture, and lists of where each item is in it");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitFor(client -> client.gui.screen() == null);
        ClientGameTestStages.endStage(context, "texture_atlas.saved");

        final Path atlas =
                context.computeOnClient(
                        client ->
                                client.gameDirectory
                                        .toPath()
                                        .resolve("texture-atlases")
                                        .resolve(
                                                AtlasExporter.fileBase(
                                                                EnumAtlasKind.VANILLA, PIXEL_SIZE)
                                                        + ".webp"));
        context.setScreen(() -> new AtlasPictureScreen(atlas));
        startStage(context, "texture_atlas.picture", "The exported picture", "A lossless WebP");
        final Vec2 middle =
                context.computeOnClient(
                        client ->
                                new Vec2(
                                        client.getWindow().getGuiScaledWidth() / 2.0F,
                                        client.getWindow().getGuiScaledHeight() / 2.0F));
        ClientGameTestMouse.glideTo(context, middle.add(new Vec2(-80.0F, 40.0F)));
        ClientGameTestStages.hold(
                context, AtlasPictureScreen.WHOLE_TICKS + AtlasPictureScreen.ZOOM_TICKS);
        ClientGameTestMouse.glideTo(context, middle);
        ClientGameTestStages.endStage(context, "texture_atlas.picture");
        context.setScreen(() -> null);
    }

    private static Vec2 centre(final ClientGameTestContext context, final String label) {
        return context.computeOnClient(
                client -> {
                    for (GuiEventListener child : client.gui.screen().children()) {
                        if (child instanceof AbstractWidget widget
                                && widget.getMessage().getString().equals(label)) {
                            return new Vec2(
                                    widget.getX() + widget.getWidth() / 2.0F,
                                    widget.getY() + widget.getHeight() / 2.0F);
                        }
                    }
                    throw new AssertionError("The screen has no " + label);
                });
    }

    private static void startStage(
            final ClientGameTestContext context,
            final String id,
            final String title,
            final String subtitle) {
        ClientGameTestStages.markStage(id);
        ClientGameTestRecorder.showStep(context, id, title, subtitle);
    }
}
