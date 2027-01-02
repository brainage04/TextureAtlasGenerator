package io.github.brainage04.textureatlasgenerator.forge;

import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import io.github.brainage04.textureatlasgenerator.screen.AtlasCommands;
import io.github.brainage04.textureatlasgenerator.screen.AtlasKey;
import io.github.brainage04.textureatlasgenerator.screen.TextureAtlasScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(TextureAtlasGenerator.MOD_ID)
public final class TextureAtlasGeneratorForge {
    public TextureAtlasGeneratorForge(final FMLJavaModLoadingContext context) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ConfigScreenHandler.ConfigScreenFactory.register(context, TextureAtlasScreen::new);
            RegisterKeyMappingsEvent.BUS.addListener(event -> event.register(AtlasKey.OPEN_SCREEN));
            RegisterClientCommandsEvent.BUS.addListener(
                    event ->
                            event.getDispatcher()
                                    .register(AtlasCommands.<CommandSourceStack>create()));
            TickEvent.ClientTickEvent.Post.BUS.addListener(
                    event -> AtlasKey.tick(Minecraft.getInstance()));
            TextureAtlasGenerator.initialize();
        }
    }
}
