package io.github.brainage04.textureatlasgenerator;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.brainage04.minecraftmodconventions.ClientGameTestServers;
import io.github.brainage04.textureatlasgenerator.screen.TextureAtlasScreen;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.components.AbstractWidget;

/**
 * Checks that the config screen's controls sit on one column: one gap between neighbours, both right-hand buttons
 * on the column's right edge, and both rows the same height. When {@value #DIRECTORY_ENV} names a directory, it
 * also writes the widget geometry and a screenshot there, relative to the client's game directory, so a guide-line
 * overlay can be drawn from the layout the game computed rather than from guessed pixels.
 */
@SuppressWarnings("UnstableApiUsage")
public final class GridlinesClientGameTest implements FabricClientGameTest {
    public static final String DIRECTORY_ENV = "TEXTUREATLAS_GRIDLINES_DIR";

    private static final int CONTROL_GAP = 6;

    @Override
    public void runTest(ClientGameTestContext context) {
        String directory = System.getenv(DIRECTORY_ENV);
        String name = directory == null ? "" : directory.strip();
        Path output = name.isEmpty()
                ? null
                : context.computeOnClient(client -> client.gameDirectory.toPath().resolve(name));
        Properties serverProperties = ClientGameTestServers.flatServerProperties();
        ClientGameTestServers.withDedicatedServer(
                context,
                serverProperties,
                "Texture Atlas Generator gridlines GameTest",
                server -> {
                    ClientGameTestServers.assertClientWorldAndPlayerAvailable(context);
                    context.runOnClient(client -> client.gui.setScreen(new TextureAtlasScreen(null)));
                    context.waitForScreen(TextureAtlasScreen.class);
                    context.waitTicks(40);
                    assertControlsShareOneColumn(context);
                    if (output == null) {
                        return;
                    }
                    try {
                        Files.createDirectories(output);
                        Files.writeString(
                                output.resolve("geometry.json"),
                                geometry(context),
                                StandardCharsets.UTF_8);
                    } catch (IOException exception) {
                        throw new AssertionError("Could not write the gridlines geometry", exception);
                    }
                    context.takeScreenshot(
                            TestScreenshotOptions.of("texture-atlas-config-screen")
                                    .disableCounterPrefix()
                                    .withDestinationDir(output));
                });
    }

    /**
     * The screen's own layout rules, read off the widgets the game placed: the first row's five controls are
     * separated by one gap, the two right-hand buttons start and end on the same edges, and the second row
     * starts on the first row's left edge.
     */
    private static void assertControlsShareOneColumn(ClientGameTestContext context) {
        context.runOnClient(
                client -> {
                    List<AbstractWidget> widgets = new ArrayList<>();
                    for (var listener : client.gui.screen().children()) {
                        if (listener instanceof AbstractWidget widget) {
                            widgets.add(widget);
                        }
                    }
                    if (widgets.size() != 7) {
                        throw new AssertionError("Expected 7 controls, found " + widgets.size());
                    }
                    List<AbstractWidget> firstRow = widgets.subList(0, 5);
                    for (int index = 1; index < firstRow.size(); index++) {
                        AbstractWidget previous = firstRow.get(index - 1);
                        AbstractWidget current = firstRow.get(index);
                        int gap = current.getX() - (previous.getX() + previous.getWidth());
                        if (gap != CONTROL_GAP) {
                            throw new AssertionError(
                                    "Gap before '" + current.getMessage().getString() + "' is " + gap
                                            + " px, expected " + CONTROL_GAP);
                        }
                    }
                    AbstractWidget exportAtlas = firstRow.get(4);
                    AbstractWidget exportGlint = widgets.get(6);
                    int atlasRight = exportAtlas.getX() + exportAtlas.getWidth();
                    int glintRight = exportGlint.getX() + exportGlint.getWidth();
                    if (atlasRight != glintRight) {
                        throw new AssertionError(
                                "Right-hand buttons end at " + atlasRight + " and " + glintRight + " px");
                    }
                    if (exportAtlas.getX() != exportGlint.getX()) {
                        throw new AssertionError("Right-hand buttons start at " + exportAtlas.getX()
                                + " and " + exportGlint.getX() + " px");
                    }
                    AbstractWidget search = widgets.get(5);
                    if (search.getX() != firstRow.getFirst().getX()) {
                        throw new AssertionError(
                                "Second row starts at " + search.getX() + " px, first row at "
                                        + firstRow.getFirst().getX());
                    }
                });
    }

    private static String geometry(ClientGameTestContext context) {
        return context.computeOnClient(
                client -> {
                    JsonObject root = new JsonObject();
                    root.addProperty("guiWidth", client.gui.screen().width);
                    root.addProperty("guiHeight", client.gui.screen().height);
                    root.addProperty("guiScale", client.getWindow().getGuiScale());
                    root.addProperty("windowWidth", client.getWindow().getWidth());
                    root.addProperty("windowHeight", client.getWindow().getHeight());
                    JsonArray widgets = new JsonArray();
                    for (var listener : client.gui.screen().children()) {
                        if (!(listener instanceof AbstractWidget widget)) {
                            continue;
                        }
                        JsonObject entry = new JsonObject();
                        entry.addProperty("type", widget.getClass().getSimpleName());
                        entry.addProperty("x", widget.getX());
                        entry.addProperty("y", widget.getY());
                        entry.addProperty("width", widget.getWidth());
                        entry.addProperty("height", widget.getHeight());
                        entry.addProperty("message", widget.getMessage().getString());
                        widgets.add(entry);
                    }
                    root.add("widgets", widgets);
                    return new GsonBuilder().setPrettyPrinting().create().toJson(root);
                });
    }
}
