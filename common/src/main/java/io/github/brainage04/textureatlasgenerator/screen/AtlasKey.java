package io.github.brainage04.textureatlasgenerator.screen;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** The key that opens the atlas screen. Each loader registers the category and the key. */
public final class AtlasKey {
    public static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(
                    Identifier.fromNamespaceAndPath(TextureAtlasGenerator.MOD_ID, "general"));
    public static final KeyMapping OPEN_SCREEN =
            new KeyMapping(
                    "key.textureatlasgenerator.open_screen",
                    InputConstants.Type.KEYBOARD,
                    InputConstants.KEY_F7,
                    CATEGORY);

    private AtlasKey() {}

    public static void tick(final Minecraft client) {
        while (OPEN_SCREEN.consumeClick()) {
            client.gui.setScreen(new TextureAtlasScreen(client.gui.screen()));
        }
    }
}
