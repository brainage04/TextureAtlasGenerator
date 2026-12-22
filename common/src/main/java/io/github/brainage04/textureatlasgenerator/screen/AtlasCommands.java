package io.github.brainage04.textureatlasgenerator.screen;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import io.github.brainage04.textureatlasgenerator.atlas.AtlasExporter;
import io.github.brainage04.textureatlasgenerator.atlas.EnumAtlasKind;
import io.github.brainage04.textureatlasgenerator.atlas.GlintExporter;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.Minecraft;

public final class AtlasCommands {
    private AtlasCommands() {}

    public static <S> LiteralArgumentBuilder<S> create() {
        final LiteralArgumentBuilder<S> atlas =
                LiteralArgumentBuilder.<S>literal("atlas")
                        .executes(context -> AtlasScreens.open(client(), null, 0))
                        .then(
                                pixels(
                                        size ->
                                                AtlasScreens.open(
                                                        client(), EnumAtlasKind.VANILLA, size)));
        for (EnumAtlasKind kind : EnumAtlasKind.values()) {
            atlas.then(
                    export(
                            kind.commandName(),
                            AtlasExporter.DEFAULT_PIXEL_SIZE,
                            size -> AtlasScreens.open(client(), kind, size)));
        }
        return atlas.then(
                export(
                        "glint",
                        GlintExporter.DEFAULT_PIXEL_SIZE,
                        size -> AtlasScreens.openGlint(client(), size)));
    }

    private static <S> LiteralArgumentBuilder<S> export(
            final String name, final int defaultSize, final IntUnaryOperator open) {
        return LiteralArgumentBuilder.<S>literal(name)
                .executes(context -> open.applyAsInt(defaultSize))
                .then(pixels(open));
    }

    private static <S> RequiredArgumentBuilder<S, Integer> pixels(final IntUnaryOperator open) {
        return RequiredArgumentBuilder.<S, Integer>argument(
                        "pixels",
                        IntegerArgumentType.integer(
                                AtlasExporter.MIN_PIXEL_SIZE, AtlasExporter.MAX_PIXEL_SIZE))
                .executes(
                        context ->
                                open.applyAsInt(IntegerArgumentType.getInteger(context, "pixels")));
    }

    private static Minecraft client() {
        return Minecraft.getInstance();
    }
}
