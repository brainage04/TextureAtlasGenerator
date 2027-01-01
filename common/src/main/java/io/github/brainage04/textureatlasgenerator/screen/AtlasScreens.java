package io.github.brainage04.textureatlasgenerator.screen;

import io.github.brainage04.textureatlasgenerator.atlas.EnumAtlasKind;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

public final class AtlasScreens {
    private AtlasScreens() {}

    public static int open(
            final Minecraft client, @Nullable final EnumAtlasKind kind, final int pixelSize) {
        return openLater(
                client,
                screen -> {
                    if (kind != null) {
                        screen.setSelection(kind, pixelSize);
                        screen.startExportOnOpen();
                    }
                });
    }

    public static int openGlint(final Minecraft client, final int pixelSize) {
        return openLater(client, screen -> screen.startGlintExportOnOpen(pixelSize));
    }

    /**
     * Client commands run inside {@code ChatScreen}'s Enter handler, which closes the current
     * screen after the command returns. A screen set synchronously is therefore closed again at
     * once, so opening is queued until the next client task pass.
     */
    private static int openLater(final Minecraft client, final Consumer<TextureAtlasScreen> setup) {
        client.schedule(
                () -> {
                    final TextureAtlasScreen screen = new TextureAtlasScreen(client.gui.screen());
                    setup.accept(screen);
                    client.gui.setScreen(screen);
                });
        return 1;
    }
}
