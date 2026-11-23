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
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.components.AbstractWidget;

/**
 * Writes the config screen's widget geometry and a screenshot into the directory named by {@value #DIRECTORY_ENV},
 * relative to the client's game directory, so a guide-line overlay can be drawn from the layout the game computed
 * rather than from guessed pixels. It does nothing unless that variable is set.
 */
@SuppressWarnings("UnstableApiUsage")
public final class GridlinesClientGameTest implements FabricClientGameTest {
    public static final String DIRECTORY_ENV = "TEXTUREATLAS_GRIDLINES_DIR";

    @Override
    public void runTest(ClientGameTestContext context) {
        String directory = System.getenv(DIRECTORY_ENV);
        if (directory == null || directory.isBlank()) {
            return;
        }
        String name = directory.strip();
        Path output = context.computeOnClient(client -> client.gameDirectory.toPath().resolve(name));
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
