package io.github.brainage04.textureatlasgenerator.neoforge;

import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import io.github.brainage04.textureatlasgenerator.screen.AtlasCommands;
import io.github.brainage04.textureatlasgenerator.screen.AtlasKey;
import io.github.brainage04.textureatlasgenerator.screen.TextureAtlasScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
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
    public TextureAtlasGeneratorNeoForge(final IEventBus modBus, final ModContainer container) {
        container.registerExtensionPoint(
                IConfigScreenFactory.class,
                (modContainer, parent) -> new TextureAtlasScreen(parent));
        modBus.addListener(
                RegisterKeyMappingsEvent.class,
                event -> {
                    event.registerCategory(AtlasKey.CATEGORY);
                    event.register(AtlasKey.OPEN_SCREEN);
                });
        NeoForge.EVENT_BUS.addListener(
                RegisterClientCommandsEvent.class,
                event ->
                        event.getDispatcher().register(AtlasCommands.<CommandSourceStack>create()));
        NeoForge.EVENT_BUS.addListener(
                ClientTickEvent.Post.class, event -> AtlasKey.tick(Minecraft.getInstance()));
        TextureAtlasGenerator.initialize();
    }
}
