package io.github.brainage04.textureatlasgenerator;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.brainage04.minecraftmodconventions.ClientGameTestRecorder;
import io.github.brainage04.minecraftmodconventions.ClientGameTestServers;
import io.github.brainage04.minecraftmodconventions.UiChecks;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasCatalog;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasExporter;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasLayout;
import io.github.brainage04.textureatlasgenerator.atlas.EnumAtlasKind;
import io.github.brainage04.textureatlasgenerator.atlas.GlintExporter;
import io.github.brainage04.textureatlasgenerator.atlas.SkyBlockData;
import io.github.brainage04.textureatlasgenerator.screen.TextureAtlasScreen;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

@SuppressWarnings("UnstableApiUsage")
public final class TextureAtlasGeneratorClientGameTest implements FabricClientGameTest {
    private static final int PIXEL_SIZE = 8;
    private static final List<String> EXTENSIONS = List.of(".webp", ".json", ".txt", ".css");
    private static final List<String> GLINT_EXTENSIONS = List.of(".webp", ".json", ".css");

    /** Item components are only bound once a world has loaded, and the catalog needs them. */
    private static void titleScreenAsksForAWorld(final ClientGameTestContext context) {
        context.setScreen(() -> new TextureAtlasScreen(null));
        final String status =
                context.computeOnClient(
                        client -> ((TextureAtlasScreen) client.gui.screen()).status().getString());
        if (!status.contains("Join a world")) {
            throw new AssertionError("Before any world the screen says: " + status);
        }
        context.setScreen(TitleScreen::new);
    }

    @Override
    public void runTest(final ClientGameTestContext context) {
        titleScreenAsksForAWorld(context);
        final Properties serverProperties = ClientGameTestServers.flatServerProperties();
        ClientGameTestServers.withDedicatedServer(
                context,
                serverProperties,
                "Texture Atlas Generator GameTest",
                server -> {
                    try {
                        cleanupOutputs(context);
                        this.runConnectedTest(context);
                    } finally {
                        cleanupOutputs(context);
                    }
                });
    }

    private void runConnectedTest(final ClientGameTestContext context) {
        UiChecks.forMod(TextureAtlasGenerator.MOD_ID)
                .screen("Texture Atlas Generator", () -> new TextureAtlasScreen(null))
                .failOnFindings()
                .run(context);
        context.runOnClient(
                client -> {
                    if (!TextureAtlasGenerator.isInitialized()) {
                        throw new AssertionError(
                                "Expected the client initializer to run before the client GameTest");
                    }
                });
        ClientGameTestServers.assertClientWorldAndPlayerAvailable(context);
        context.getInput().pressKey(InputConstants.KEY_G);
        context.waitForScreen(TextureAtlasScreen.class);
        verifySizeControls(context);
        verifyReopenedPreview(context);
        context.runOnClient(client -> client.gui.setScreen(null));
        context.waitTicks(20);

        ClientGameTestRecorder.startRecording(context);
        ClientGameTestRecorder.showStep(
                context,
                "texture_atlas.command_opens_screen",
                "Texture Atlas Generator",
                "/atlas typed into chat opens the generator screen");
        runChatCommand(context, "/atlas");
        context.waitForScreen(TextureAtlasScreen.class);
        context.waitTicks(50);
        context.takeScreenshot("texture-atlas-generator-screen");

        if (SkyBlockData.all().size() != 2545 || SkyBlockData.bazaar().size() != 351) {
            throw new AssertionError("Legacy SkyBlock data counts changed");
        }

        final List<AtlasCatalog.Entry> vanillaCatalog = AtlasCatalog.create(EnumAtlasKind.VANILLA);
        final int potionVariants = BuiltInRegistries.POTION.size() + 1;
        for (String id : List.of("potion", "splash_potion", "lingering_potion", "tipped_arrow")) {
            final long count =
                    vanillaCatalog.stream()
                            .filter(
                                    entry ->
                                            entry.name().equals("minecraft:" + id)
                                                    || entry.name()
                                                            .startsWith("minecraft:" + id + "["))
                            .count();
            if (count != potionVariants) {
                throw new AssertionError(
                        "Expected " + potionVariants + " variants for " + id + ", found " + count);
            }
        }
        final JsonObject vanilla = export(context, EnumAtlasKind.VANILLA, 1200);
        if (vanilla.get("items").getAsJsonArray().size() != vanillaCatalog.size()) {
            throw new AssertionError("Vanilla mapping does not list every catalog entry");
        }

        final AtlasLayout paged =
                AtlasLayout.of(vanillaCatalog.size(), AtlasExporter.MAX_PIXEL_SIZE);
        if (paged.pages().size() < 2
                || paged.entryCount() != vanillaCatalog.size()
                || paged.pages().stream()
                        .anyMatch(
                                page ->
                                        page.side(AtlasExporter.MAX_PIXEL_SIZE)
                                                > AtlasLayout.MAX_PAGE_SIDE)) {
            throw new AssertionError("Unexpected 1024 px vanilla layout " + paged);
        }
        final List<Path> vanillaOutputs =
                outputs(
                        context,
                        AtlasExporter.fileBase(EnumAtlasKind.VANILLA, PIXEL_SIZE),
                        EXTENSIONS);
        final List<byte[]> firstExport = readOutputs(vanillaOutputs);
        export(context, EnumAtlasKind.VANILLA, 1200);
        final List<byte[]> repeatedExport = readOutputs(vanillaOutputs);
        for (int index = 0; index < firstExport.size(); index++) {
            if (!java.util.Arrays.equals(firstExport.get(index), repeatedExport.get(index))) {
                throw new AssertionError("Repeated export changed " + vanillaOutputs.get(index));
            }
        }

        exportGlint(context);
        verifyFailedExportCleansMappings(context, true);
        verifyFailedExportCleansMappings(context, false);

        if (AtlasCatalog.create(EnumAtlasKind.SKYBLOCK_BAZAAR).size() != 351) {
            throw new AssertionError(
                    "Expected all 351 legacy Bazaar entries in the deterministic catalog");
        }
        ClientGameTestRecorder.showStep(
                context,
                "texture_atlas.hypixel_skyblock_bazaar_items.catalog",
                "Hypixel SkyBlock Bazaar catalog",
                "The 351-item Bazaar catalog is available for preview; its remote player-head export is intentionally not recorded");
        openScreen(context, EnumAtlasKind.SKYBLOCK_BAZAAR);
        context.waitForScreen(TextureAtlasScreen.class);
        context.waitTicks(50);
        context.takeScreenshot("texture-atlas-hypixel-skyblock-bazaar-items-catalog");
    }

    private static void verifySizeControls(final ClientGameTestContext context) {
        context.runOnClient(
                client -> {
                    final TextureAtlasScreen screen = (TextureAtlasScreen) client.gui.screen();
                    final EditBox size =
                            screen.children().stream()
                                    .filter(EditBox.class::isInstance)
                                    .map(EditBox.class::cast)
                                    .filter(
                                            box ->
                                                    box.getMessage()
                                                            .getString()
                                                            .equals("Pixel size"))
                                    .findFirst()
                                    .orElseThrow();
                    final Button export =
                            screen.children().stream()
                                    .filter(Button.class::isInstance)
                                    .map(Button.class::cast)
                                    .filter(
                                            button ->
                                                    button.getMessage()
                                                            .getString()
                                                            .equals("Export atlas"))
                                    .findFirst()
                                    .orElseThrow();
                    for (String invalid : List.of("", "0", "1025", "-1", "abc")) {
                        size.setValue(invalid);
                        if (export.active) {
                            throw new AssertionError("Export enabled for invalid size " + invalid);
                        }
                    }
                    size.setValue("13");
                    if (!export.active) {
                        throw new AssertionError(
                                "Export disabled for a valid non-power-of-two size");
                    }
                });
    }

    private static void verifyReopenedPreview(final ClientGameTestContext context) {
        final Identifier preview =
                Identifier.fromNamespaceAndPath(TextureAtlasGenerator.MOD_ID, "atlas_preview");
        context.waitFor(
                client -> client.getTextureManager().getTexture(preview) instanceof DynamicTexture,
                200);
        context.runOnClient(
                client -> {
                    final TextureAtlasScreen screen = (TextureAtlasScreen) client.gui.screen();
                    final EditBox search =
                            screen.children().stream()
                                    .filter(EditBox.class::isInstance)
                                    .map(EditBox.class::cast)
                                    .filter(
                                            box ->
                                                    box.getMessage()
                                                            .getString()
                                                            .equals("Search atlas items"))
                                    .findFirst()
                                    .orElseThrow();
                    search.setValue("diamond");
                    client.gui.setScreen(new Screen(Component.literal("Child screen")) {});
                    client.gui.setScreen(screen);
                    final EditBox restored =
                            screen.children().stream()
                                    .filter(EditBox.class::isInstance)
                                    .map(EditBox.class::cast)
                                    .filter(
                                            box ->
                                                    box.getMessage()
                                                            .getString()
                                                            .equals("Search atlas items"))
                                    .findFirst()
                                    .orElseThrow();
                    if (!restored.getValue().equals("diamond")) {
                        throw new AssertionError(
                                "Search was lost when the generator was reinitialized");
                    }
                });
        context.waitFor(
                client -> client.getTextureManager().getTexture(preview) instanceof DynamicTexture,
                200);
    }

    private static void verifyFailedExportCleansMappings(
            final ClientGameTestContext context, final boolean glint) {
        final Path directory = outputs(context, "unused", List.of(".json")).getFirst().getParent();
        final String base =
                glint
                        ? GlintExporter.FILE_STEM + "_1x1"
                        : AtlasExporter.fileBase(EnumAtlasKind.VANILLA, 1);
        final Path blockedCss = directory.resolve(base + ".css.tmp");
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            Files.createDirectory(blockedCss);
            context.runOnClient(
                    client -> {
                        final AtlasExporter.IListener listener =
                                new AtlasExporter.IListener() {
                                    @Override
                                    public void onProgress(final AtlasExporter.Progress progress) {}

                                    @Override
                                    public void onSuccess(final AtlasExporter.Result result) {
                                        failure.set(
                                                new AssertionError(
                                                        "Export unexpectedly succeeded: " + base));
                                    }

                                    @Override
                                    public void onFailure(final Throwable error) {
                                        failure.set(error);
                                    }
                                };
                        final boolean started =
                                glint
                                        ? GlintExporter.start(client, 1, listener)
                                        : AtlasExporter.start(
                                                client, EnumAtlasKind.VANILLA, 1, listener);
                        if (!started) {
                            throw new AssertionError("Previous export still holds the export slot");
                        }
                    });
            context.waitFor(client -> failure.get() != null && !AtlasExporter.isExporting(), 1200);
            if (!(failure.get() instanceof java.io.IOException)) {
                throw new AssertionError("Expected an I/O failure", failure.get());
            }
            for (String suffix :
                    List.of(
                            ".json.tmp",
                            ".txt.tmp",
                            ".css.tmp",
                            ".webp.tmp",
                            ".tmp.webp",
                            ".webp",
                            ".json",
                            ".txt",
                            ".css")) {
                if (Files.exists(directory.resolve(base + suffix))) {
                    throw new AssertionError("Failed export left " + base + suffix);
                }
            }
        } catch (java.io.IOException error) {
            throw new AssertionError("Unable to prepare failed export", error);
        } finally {
            try {
                Files.deleteIfExists(blockedCss);
            } catch (java.io.IOException error) {
                throw new AssertionError("Unable to clean failed-export fixture", error);
            }
        }
    }

    private static List<byte[]> readOutputs(final List<Path> paths) {
        try {
            final List<byte[]> result = new ArrayList<>();
            for (Path path : paths) {
                result.add(Files.readAllBytes(path));
            }
            return result;
        } catch (Exception error) {
            throw new AssertionError("Unable to read exported files", error);
        }
    }

    private static void runChatCommand(final ClientGameTestContext context, final String command) {
        context.setScreen(() -> new ChatScreen(command, false));
        context.waitTicks(2);
        context.getInput().pressKey(InputConstants.KEY_RETURN);
    }

    private static JsonObject export(
            final ClientGameTestContext context, final EnumAtlasKind kind, final int timeoutTicks) {
        final String command = "/atlas " + kind.commandName() + " " + PIXEL_SIZE;
        ClientGameTestRecorder.showStep(
                context,
                "texture_atlas." + kind.fileStem() + ".exporting",
                kind.displayName() + " export",
                command + " renders the atlas and shows its progress");
        final List<Path> outputs =
                outputs(context, AtlasExporter.fileBase(kind, PIXEL_SIZE), EXTENSIONS);
        final Path stalePage =
                outputs.getFirst()
                        .resolveSibling(AtlasExporter.fileBase(kind, PIXEL_SIZE) + "_2.webp");
        try {
            for (Path output : outputs) {
                Files.deleteIfExists(output);
            }
            Files.createDirectories(stalePage.getParent());
            Files.writeString(stalePage, "");
        } catch (Exception error) {
            throw new AssertionError("Unable to remove previous export", error);
        }

        runChatCommand(context, command);
        context.waitForScreen(TextureAtlasScreen.class);
        // In one client task: between two, a small export can end.
        context.waitFor(
                client -> {
                    if (!AtlasExporter.isExporting()) {
                        return false;
                    }
                    if (AtlasExporter.start(client, kind, PIXEL_SIZE, new IgnoringListener())) {
                        throw new AssertionError("A second export started beside the first");
                    }
                    return true;
                },
                100);
        context.takeScreenshot("texture-atlas-" + kind.fileStem() + "-exporting");
        context.waitFor(
                client ->
                        !AtlasExporter.isExporting()
                                && outputs.stream().allMatch(Files::isRegularFile),
                timeoutTicks);
        if (Files.exists(stalePage)) {
            throw new AssertionError("A page of an earlier, larger export was left behind");
        }

        ClientGameTestRecorder.showStep(
                context,
                "texture_atlas." + kind.fileStem() + ".saved",
                kind.displayName() + " atlas saved",
                "The WebP and its JSON, text and CSS mappings have been written");
        context.waitTicks(20);
        context.takeScreenshot("texture-atlas-" + kind.fileStem() + "-saved");
        return validate(kind, outputs);
    }

    private static List<Path> outputs(
            final ClientGameTestContext context,
            final String fileBase,
            final List<String> extensions) {
        final AtomicReference<Path> outputDirectory = new AtomicReference<>();
        context.runOnClient(
                client ->
                        outputDirectory.set(
                                client.gameDirectory.toPath().resolve("texture-atlases")));
        final List<Path> outputs = new ArrayList<>();
        for (String extension : extensions) {
            outputs.add(outputDirectory.get().resolve(fileBase + extension));
        }
        return outputs;
    }

    private static JsonObject validate(final EnumAtlasKind kind, final List<Path> outputs) {
        try {
            final JsonObject mapping =
                    JsonParser.parseString(Files.readString(outputs.get(1), StandardCharsets.UTF_8))
                            .getAsJsonObject();
            final JsonArray items = mapping.get("items").getAsJsonArray();
            final int itemCount = AtlasCatalog.create(kind).size();
            final int columns = AtlasLayout.columnsFor(itemCount);
            final JsonArray pages = mapping.getAsJsonArray("pages");
            if (pages.size() != 1
                    || !pages.get(0)
                            .getAsJsonObject()
                            .get("image")
                            .getAsString()
                            .equals(outputs.get(0).getFileName().toString())) {
                throw new AssertionError(
                        kind
                                + " mapping should describe one page, "
                                + outputs.get(0).getFileName()
                                + ": "
                                + pages);
            }
            if (items.size() != itemCount || mapping.get("pixelSize").getAsInt() != PIXEL_SIZE) {
                throw new AssertionError(
                        kind
                                + " mapping has "
                                + items.size()
                                + " items at "
                                + mapping.get("pixelSize")
                                + " px; expected "
                                + itemCount
                                + " at "
                                + PIXEL_SIZE);
            }

            final WebPInfo image = WebPInfo.read(outputs.get(0));
            if (image.width() != columns * PIXEL_SIZE
                    || image.height() != columns * PIXEL_SIZE
                    || image.animated()) {
                throw new AssertionError(
                        "Unexpected "
                                + kind
                                + " image "
                                + image
                                + "; expected a square still "
                                + columns * PIXEL_SIZE
                                + " px wide");
            }

            final List<String> lines = Files.readAllLines(outputs.get(2), StandardCharsets.UTF_8);
            final String css = Files.readString(outputs.get(3), StandardCharsets.UTF_8);
            final Set<String> classes = new HashSet<>();
            for (int index = 0; index < items.size(); index++) {
                final JsonObject item = items.get(index).getAsJsonObject();
                final String expectedLine =
                        item.get("displayName").getAsString()
                                + " ("
                                + item.get("name").getAsString()
                                + "): ["
                                + index % columns
                                + ", "
                                + index / columns
                                + "]";
                if (!lines.get(index).equals(expectedLine)) {
                    throw new AssertionError(
                            kind
                                    + " text line "
                                    + index
                                    + " is '"
                                    + lines.get(index)
                                    + "', expected '"
                                    + expectedLine
                                    + "'");
                }
                final String cssClass = item.get("cssClass").getAsString();
                if (!cssClass.matches("[A-Za-z_][A-Za-z0-9_-]*")
                        || !classes.add(cssClass)
                        || !css.contains("." + cssClass + " { --tag-position: ")) {
                    throw new AssertionError(
                            kind
                                    + " CSS class for "
                                    + item.get("name")
                                    + " is missing, invalid or duplicated: "
                                    + cssClass);
                }
            }
            return mapping;
        } catch (Exception error) {
            throw new AssertionError("Unable to validate the " + kind + " atlas outputs", error);
        }
    }

    private static void exportGlint(final ClientGameTestContext context) {
        final String command = "/atlas glint " + PIXEL_SIZE;
        ClientGameTestRecorder.showStep(
                context,
                "texture_atlas.glint.exporting",
                "Enchantment glint loop",
                command + " renders the glint loop as an animated WebP");
        final List<Path> outputs =
                outputs(
                        context,
                        GlintExporter.FILE_STEM + '_' + PIXEL_SIZE + 'x' + PIXEL_SIZE,
                        GLINT_EXTENSIONS);
        runChatCommand(context, command);
        context.waitForScreen(TextureAtlasScreen.class);
        context.waitFor(
                client ->
                        !AtlasExporter.isExporting()
                                && outputs.stream().allMatch(Files::isRegularFile),
                1200);
        try {
            final WebPInfo image = WebPInfo.read(outputs.get(0));
            if (image.width() != PIXEL_SIZE
                    || image.height() != PIXEL_SIZE
                    || !image.animated()
                    || image.frames() != GlintExporter.FRAMES
                    || image.frameMillis()
                            != (long) GlintExporter.FRAMES * GlintExporter.FRAME_MILLIS) {
                throw new AssertionError("Unexpected glint animation " + image);
            }
            final JsonObject description =
                    JsonParser.parseString(Files.readString(outputs.get(1), StandardCharsets.UTF_8))
                            .getAsJsonObject();
            if (description.get("loopSeconds").getAsDouble() != 82.5) {
                throw new AssertionError("The glint loop is not 82.5 s: " + description);
            }
        } catch (Exception error) {
            throw new AssertionError("Unable to validate the glint outputs", error);
        }
    }

    private record WebPInfo(int width, int height, boolean animated, int frames, long frameMillis) {
        static WebPInfo read(final Path path) throws Exception {
            final ByteBuffer data =
                    ByteBuffer.wrap(Files.readAllBytes(path)).order(ByteOrder.LITTLE_ENDIAN);
            if (data.getInt(0) != 0x46464952
                    || data.getInt(8) != 0x50424557
                    || data.getInt(4) + 8 != data.capacity()) {
                throw new AssertionError(path + " is not a complete WebP file");
            }
            int width = 0;
            int height = 0;
            boolean animated = false;
            int frames = 0;
            long frameMillis = 0;
            for (int at = 12; at + 8 <= data.capacity(); ) {
                final String type =
                        new String(
                                new byte[] {
                                    data.get(at),
                                    data.get(at + 1),
                                    data.get(at + 2),
                                    data.get(at + 3)
                                },
                                StandardCharsets.US_ASCII);
                final int size = data.getInt(at + 4);
                final int payload = at + 8;
                switch (type) {
                    case "VP8X" -> {
                        animated = (data.get(payload) & 0x02) != 0;
                        width = uint24(data, payload + 4) + 1;
                        height = uint24(data, payload + 7) + 1;
                    }
                    case "VP8L" -> {
                        if (data.get(payload) != 0x2F) {
                            throw new AssertionError(path + " has a bad VP8L signature");
                        }
                        final int bits = data.getInt(payload + 1);
                        width = (bits & 0x3FFF) + 1;
                        height = ((bits >>> 14) & 0x3FFF) + 1;
                    }
                    case "ANMF" -> {
                        frames++;
                        frameMillis += uint24(data, payload + 12);
                    }
                    default -> {}
                }
                at = payload + size + (size & 1);
            }
            return new WebPInfo(width, height, animated, frames, frameMillis);
        }

        private static int uint24(final ByteBuffer data, final int at) {
            return (data.get(at) & 0xFF)
                    | (data.get(at + 1) & 0xFF) << 8
                    | (data.get(at + 2) & 0xFF) << 16;
        }
    }

    private static void openScreen(final ClientGameTestContext context, final EnumAtlasKind kind) {
        context.waitTicks(1);
        context.runOnClient(
                client -> {
                    final TextureAtlasScreen screen = new TextureAtlasScreen(client.gui.screen());
                    screen.setSelection(kind, PIXEL_SIZE);
                    client.gui.setScreen(screen);
                });
    }

    private static void cleanupOutputs(final ClientGameTestContext context) {
        context.runOnClient(
                client -> {
                    final Path outputDirectory =
                            client.gameDirectory.toPath().resolve("texture-atlases");
                    final List<String> fileBases = new ArrayList<>();
                    for (EnumAtlasKind kind : EnumAtlasKind.values()) {
                        fileBases.add(AtlasExporter.fileBase(kind, PIXEL_SIZE));
                    }
                    fileBases.add(GlintExporter.FILE_STEM + '_' + PIXEL_SIZE + 'x' + PIXEL_SIZE);
                    try {
                        for (String fileBase : fileBases) {
                            for (String extension :
                                    List.of(".webp", ".png", ".json", ".txt", ".css")) {
                                Files.deleteIfExists(outputDirectory.resolve(fileBase + extension));
                                Files.deleteIfExists(
                                        outputDirectory.resolve(fileBase + extension + ".tmp"));
                                Files.deleteIfExists(
                                        outputDirectory.resolve(fileBase + ".tmp" + extension));
                            }
                        }
                    } catch (Exception error) {
                        throw new AssertionError("Unable to clean atlas GameTest output", error);
                    }
                });
    }

    private static final class IgnoringListener implements AtlasExporter.IListener {
        @Override
        public void onProgress(final AtlasExporter.Progress progress) {}

        @Override
        public void onSuccess(final AtlasExporter.Result result) {}

        @Override
        public void onFailure(final Throwable error) {}
    }
}
