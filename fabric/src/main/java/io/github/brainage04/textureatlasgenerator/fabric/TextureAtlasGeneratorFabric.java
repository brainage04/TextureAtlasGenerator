package io.github.brainage04.textureatlasgenerator.fabric;

import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import io.github.brainage04.textureatlasgenerator.screen.AtlasCommands;
import io.github.brainage04.textureatlasgenerator.screen.AtlasKey;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

public final class TextureAtlasGeneratorFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientCommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess) ->
                        dispatcher.register(AtlasCommands.<FabricClientCommandSource>create()));
        KeyMapping.Category.register(AtlasKey.CATEGORY.id());
        KeyMappingHelper.registerKeyMapping(AtlasKey.OPEN_SCREEN);
        ClientTickEvents.END_CLIENT_TICK.register(AtlasKey::tick);
        TextureAtlasGenerator.initialize();
    }
}
