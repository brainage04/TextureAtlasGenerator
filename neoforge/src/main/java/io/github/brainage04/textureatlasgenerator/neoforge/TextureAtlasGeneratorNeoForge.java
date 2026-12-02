package io.github.brainage04.textureatlasgenerator.neoforge;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import io.github.brainage04.textureatlasgenerator.screen.AtlasCommands;
import io.github.brainage04.textureatlasgenerator.screen.TextureAtlasScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = TextureAtlasGenerator.MOD_ID, dist = Dist.CLIENT)
public final class TextureAtlasGeneratorNeoForge {
    private static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(
                    Identifier.fromNamespaceAndPath(TextureAtlasGenerator.MOD_ID, "general"));
    private static final KeyMapping OPEN_ATLAS_SCREEN =
            new KeyMapping(
                    "key.textureatlasgenerator.open_screen",
                    InputConstants.Type.KEYBOARD,
                    InputConstants.KEY_G,
                    CATEGORY);

    public TextureAtlasGeneratorNeoForge(final IEventBus modBus, final ModContainer container) {
        container.registerExtensionPoint(
                IConfigScreenFactory.class,
                (modContainer, parent) -> new TextureAtlasScreen(parent));
        modBus.addListener(this::registerKeyMappings);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
        TextureAtlasGenerator.initialize();
    }

    private void registerKeyMappings(final RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(OPEN_ATLAS_SCREEN);
    }

    private void onClientTick(final ClientTickEvent.Post event) {
        final Minecraft client = Minecraft.getInstance();
        while (OPEN_ATLAS_SCREEN.consumeClick()) {
            client.gui.setScreen(new TextureAtlasScreen(client.gui.screen()));
        }
    }

    private void registerCommands(final RegisterClientCommandsEvent event) {
        event.getDispatcher().register(AtlasCommands.<CommandSourceStack>create());
    }
}
